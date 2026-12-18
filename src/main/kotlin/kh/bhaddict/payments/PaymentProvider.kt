package kh.bhaddict.payments

import kh.bhaddict.orders.Currency
import java.math.BigDecimal
import java.time.Instant

data class QrRequest(val orderNumber: String, val amount: BigDecimal, val currency: Currency, val expiresAt: Instant)
data class IssuedQr(val qr: String, val md5: String, val receiver: String, val issuedAt: Instant)
data class BakongReceipt(
    val hash: String, val amount: BigDecimal, val currency: Currency, val receiver: String,
    val createdAt: Instant?, val acknowledgedAt: Instant?
)

sealed interface PaymentCheck {
    data class Found(val receipt: BakongReceipt) : PaymentCheck
    data object NoPayment : PaymentCheck
    data object Unavailable : PaymentCheck
}

interface PaymentProvider {
    val maxBatchSize: Int get() = 50
    fun issue(request: QrRequest): IssuedQr
    fun verify(md5: String): PaymentCheck
    fun verifyBatch(md5s: List<String>): Map<String, PaymentCheck>
}
