package kh.bhaddict.payments

import kh.bhaddict.common.ApiFailure
import kh.bhaddict.orders.Currency
import kh.gov.nbc.bakong_khqr.BakongKHQR
import kh.gov.nbc.bakong_khqr.model.IndividualInfo
import kh.gov.nbc.bakong_khqr.model.KHQRCurrency
import kh.gov.nbc.bakong_khqr.model.MerchantInfo
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Component
import tools.jackson.databind.JsonNode
import java.time.Instant
import java.util.Locale

@Component
class BakongPaymentProvider(
    private val settings: BakongSettings, private val http: BakongHttp, private val credentials: BakongCredentials
) : PaymentProvider {
    override val maxBatchSize: Int get() = if (settings.bulkLookupEnabled) 50 else 1
    override fun issue(request: QrRequest): IssuedQr = generateKhqr(settings, request)

    override fun verify(md5: String): PaymentCheck {
        val token = credentials.current() ?: return PaymentCheck.Unavailable
        val response = http.check(md5, token) ?: return PaymentCheck.Unavailable
        if (response.status == 401 || response.body["errorCode"]?.asInt(-1) == 6) {
            credentials.requestRenewal()
            return PaymentCheck.Unavailable
        }
        val body = response.body
        val responseCode = body["responseCode"]?.asInt(-1)
        if (response.status in listOf(200, 404) && responseCode == 1 && body["errorCode"]?.asInt(-1) == 1) {
            return PaymentCheck.NoPayment
        }
        if (response.status != 200 || responseCode != 0) return PaymentCheck.Unavailable
        return receipt(body["data"])
    }

    override fun verifyBatch(md5s: List<String>): Map<String, PaymentCheck> {
        if (!settings.bulkLookupEnabled) {
            val md5 = md5s.single()
            return mapOf(md5 to verify(md5))
        }
        val token = credentials.current() ?: return emptyMap()
        val reply = http.checkList(md5s, token) ?: return emptyMap()
        if (reply.status == 401 || reply.body["errorCode"]?.asInt(-1) == 6) {
            credentials.requestRenewal()
            return emptyMap()
        }
        if (reply.status != 200 || reply.body["responseCode"]?.asInt(-1) != 0) return emptyMap()
        val rows = reply.body["data"]?.takeIf { it.isArray } ?: return emptyMap()
        val byMd5 = rows.groupBy { it["md5"]?.asString("")?.lowercase(Locale.ROOT) }
        return md5s.associateWith { md5 ->
            val row = byMd5[md5]?.singleOrNull()
            when (row?.get("status")?.asString("")) {
                "NOT_FOUND" -> PaymentCheck.NoPayment
                "SUCCESS" -> receipt(row["data"])
                else -> PaymentCheck.Unavailable
            }
        }
    }

    private fun receipt(data: JsonNode?): PaymentCheck {
        if (data == null) return PaymentCheck.Unavailable
        val hash = data["hash"]?.asString("")?.lowercase(Locale.ROOT)?.takeIf { HASH.matches(it) }
            ?: return PaymentCheck.Unavailable
        val amount = data["amount"]?.asString("")?.toBigDecimalOrNull()?.takeIf {
            it.signum() > 0 && it.stripTrailingZeros().scale() <= 2 && it.precision() - it.scale() <= 14
        } ?: return PaymentCheck.Unavailable
        val currency = Currency.entries.firstOrNull { it.name == data["currency"]?.asString("") } ?: return PaymentCheck.Unavailable
        val to = data["toAccountId"]?.asString("")?.takeIf { it.isNotBlank() && it.length <= 64 } ?: return PaymentCheck.Unavailable
        val created = data["createdDateMs"]?.asLong(0)?.takeIf { it > 0 }?.let(Instant::ofEpochMilli)
        val acknowledged = data["acknowledgedDateMs"]?.asLong(0)?.takeIf { it > 0 }?.let(Instant::ofEpochMilli)
        return PaymentCheck.Found(BakongReceipt(hash, amount, currency, to, created, acknowledged))
    }

    private companion object { val HASH = Regex("[0-9a-f]{64}") }
}

internal fun generateKhqr(settings: BakongSettings, request: QrRequest): IssuedQr {
    if (settings.accountId.isBlank() || settings.accountId.length > 64) throw qrUnavailable()
    val tag = when (request.currency) {
        Currency.USD -> KHQRCurrency.USD
        Currency.KHR -> KHQRCurrency.KHR
    }
    val sdkAmount = request.amount.toDouble()
    if (!sdkAmount.isFinite()) throw qrUnavailable()
    val expiration = request.expiresAt.toEpochMilli()
    val response = when (settings.accountType) {
        BakongAccountType.INDIVIDUAL -> BakongKHQR.generateIndividual(IndividualInfo().apply {
            bakongAccountId = settings.accountId
            merchantName = settings.merchantName
            merchantCity = settings.merchantCity
            currency = tag
            amount = sdkAmount
            billNumber = request.orderNumber
            expirationTimestamp = expiration
        })
        BakongAccountType.MERCHANT -> {
            if (settings.merchantId.isBlank() || settings.acquiringBank.isBlank()) throw qrUnavailable()
            BakongKHQR.generateMerchant(MerchantInfo().apply {
                bakongAccountId = settings.accountId
                merchantName = settings.merchantName
                merchantCity = settings.merchantCity
                merchantId = settings.merchantId
                acquiringBank = settings.acquiringBank
                currency = tag
                amount = sdkAmount
                billNumber = request.orderNumber
                expirationTimestamp = expiration
            })
        }
        null -> throw qrUnavailable()
    }
    if (response.khqrStatus.code.toInt() != 0) throw qrUnavailable()
    val qr = response.data ?: throw qrUnavailable()
    val decoded = BakongKHQR.decode(qr.qr)
    if (decoded.khqrStatus.code.toInt() != 0) throw qrUnavailable()
    val data = decoded.data ?: throw qrUnavailable()
    val amount = data.transactionAmount?.toBigDecimalOrNull()
    val numericCurrency = if (request.currency == Currency.USD) "840" else "116"
    val created = data.creationTimestamp?.toLongOrNull() ?: throw qrUnavailable()
    if (amount?.compareTo(request.amount) != 0 || data.transactionCurrency != numericCurrency ||
        data.billNumber != request.orderNumber || data.bakongAccountID != settings.accountId ||
        data.expirationTimestamp?.toLongOrNull() != expiration ||
        !qr.md5.matches(Regex("[0-9a-fA-F]{32}"))
    ) throw qrUnavailable()
    return IssuedQr(qr.qr, qr.md5.lowercase(Locale.ROOT), settings.accountId, Instant.ofEpochMilli(created))
}

private fun qrUnavailable() = ApiFailure(HttpStatus.SERVICE_UNAVAILABLE, "KHQR_UNAVAILABLE", "KHQR payment is unavailable.")
