package kh.bhaddict.payments

import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import kh.bhaddict.orders.Currency
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import tools.jackson.databind.JsonNode
import tools.jackson.databind.ObjectMapper
import tools.jackson.databind.node.ArrayNode
import tools.jackson.databind.node.ObjectNode
import tools.jackson.databind.node.StringNode
import java.awt.image.BufferedImage
import java.math.BigDecimal
import java.net.URI
import java.nio.file.Files
import java.nio.file.Path
import java.time.Duration
import java.time.Instant
import java.util.UUID
import javax.imageio.ImageIO

@Tag("live")
class BakongLiveTest {
    private val mapper = ObjectMapper()
    private val sample = Path.of("docs/bakong-sample.md")

    @Test
    @Timeout(300)
    fun `issue a real KHQR and poll for a manual payment`() {
        val requests = RequestCounter()
        try {
            runSmokeTest(requests)
        } finally {
            println("Bakong requests used: ${requests.used}")
        }
    }

    private fun runSmokeTest(requests: RequestCounter) {
        val dotenv = Path.of(".env")
        check(Files.isRegularFile(dotenv)) { "Create .env in the repository root first." }
        val values = Files.readAllLines(dotenv).mapNotNull { line ->
            val entry = line.trim().removePrefix("export ")
            val split = entry.indexOf('=')
            if (split < 1 || entry.startsWith("#")) return@mapNotNull null
            val value = entry.substring(split + 1).trim()
            val quote = value.firstOrNull()
            val endQuote = if (quote == '"' || quote == '\'') value.indexOf(quote, startIndex = 1) else -1
            entry.substring(0, split).trim() to if (endQuote > 0) {
                value.substring(1, endQuote)
            } else {
                value.substringBefore(" #").trimEnd()
            }
        }.toMap()
        fun required(key: String) = values[key]?.takeIf { it.isNotBlank() }
            ?: error("Set $key in .env.")

        val token = required("BAKONG_TOKEN")
        check(token.all { it in '!'..'~' }) { "BAKONG_TOKEN contains invalid header characters." }
        val baseUrl = values["BAKONG_BASE_URL"].orEmpty().ifBlank { "https://api-bakong.nbc.gov.kh" }
        val uri = runCatching { URI.create(baseUrl) }.getOrNull()
        check(uri?.scheme == "https" && uri.host != null && uri.userInfo == null &&
            uri.rawQuery == null && uri.rawFragment == null) {
            "BAKONG_BASE_URL must be an HTTPS base URL without credentials, query or fragment."
        }
        val lookupFile = Path.of("build", "bakong-live.md5")
        fun positiveSetting(key: String, default: Int): Int {
            val value = values[key]?.takeIf(String::isNotBlank) ?: return default
            return value.toIntOrNull()?.takeIf { it > 0 } ?: error("Set $key to a positive integer.")
        }
        val interval = Duration.ofSeconds(positiveSetting("BAKONG_LIVE_POLL_SECONDS", 60).toLong())
        val cap = positiveSetting("BAKONG_LIVE_MAX_REQUESTS", 30)
        val lookupOnly = (System.getenv("BAKONG_LIVE_LOOKUP_ONLY") ?: values["BAKONG_LIVE_LOOKUP_ONLY"]) == "1"
        val previousMd5 = if (lookupOnly) {
            check(Files.isRegularFile(lookupFile)) { "No saved lookup from a smoke test is available." }
            Files.readString(lookupFile).trim().also {
                check(it.matches(Regex("[0-9a-f]{32}"))) { "The saved lookup is invalid." }
            }
        } else null
        val configuredType = required("BAKONG_ACCOUNT_TYPE")
        val type = BakongAccountType.entries.firstOrNull { it.name == configuredType }
            ?: error("Set BAKONG_ACCOUNT_TYPE to INDIVIDUAL or MERCHANT.")
        val settings = BakongSettings(
            baseUrl = baseUrl,
            accountId = required("BAKONG_ACCOUNT_ID"),
            accountType = type,
            merchantName = values["MERCHANT_NAME"].orEmpty().ifBlank { "Bhaddict" },
            merchantCity = values["MERCHANT_CITY"].orEmpty().ifBlank { "PHNOM PENH" },
            merchantId = if (type == BakongAccountType.MERCHANT) required("BAKONG_MERCHANT_ID") else "",
            acquiringBank = if (type == BakongAccountType.MERCHANT) required("BAKONG_ACQUIRING_BANK") else ""
        )
        val request = QrRequest("SMOKE-${UUID.randomUUID().toString().take(12)}",
            BigDecimal("100"), Currency.KHR, Instant.now().plusSeconds(180))
        val qr = if (previousMd5 == null) {
            runCatching { generateKhqr(settings, request) }.getOrNull()
                ?: error("The SDK could not issue the QR. Check the account type and merchant configuration.")
        } else null
        val md5 = previousMd5 ?: checkNotNull(qr).md5
        val http = BakongHttp(settings, mapper)
        fun checkPayment(): BakongReply? {
            check(requests.used < cap) { "The live smoke test reached its request cap." }
            check(lookupOnly || Instant.now().isBefore(request.expiresAt)) { "The live smoke test QR expired." }
            requests.used++
            return http.check(md5, token)
        }
        val secrets = (values.filterKeys {
            Regex("token|secret|password|key|email|account_id|merchant_id", RegexOption.IGNORE_CASE).containsMatchIn(it)
        }.values + listOf(token, qr?.qr.orEmpty(), md5)).filter { it.isNotBlank() }.distinct().sortedByDescending { it.length }
        val sections = mutableListOf(
            "# Bakong live sample\n\n100 KHR KHQR issued ${qr?.issuedAt}, expiring ${request.expiresAt}. " +
                "Timestamp fields are recorded as received. This sample does not establish their semantics."
        )
        fun record(label: String, reply: BakongReply?) {
            val observation = if (reply == null) {
                "No usable HTTP response. Check DNS, HTTPS connectivity and timeout from this host."
            } else {
                val body = mapper.writerWithDefaultPrettyPrinter()
                    .writeValueAsString(redact(reply.body, secrets))
                "HTTP ${reply.status}\n\n```json\n$body\n```"
            }
            val section = "## $label (${Instant.now()})\n\n$observation"
            println(section)
            sections.add(section)
            if (lookupOnly) {
                if (!Files.exists(sample)) Files.writeString(sample, "# Bakong live sample\n")
                Files.writeString(sample, "\n\n$section\n", java.nio.file.StandardOpenOption.APPEND)
            } else {
                Files.writeString(sample, sections.joinToString("\n\n", postfix = "\n"))
            }
        }
        if (lookupOnly) {
            val reply = checkPayment()
            record("Lookup of saved QR", reply)
            if (isUnpaid(reply)) error("Bakong reported no transaction for the saved QR.")
            verifyPaid(reply, request, settings)
            return
        }
        checkNotNull(qr)
        val initial = checkPayment()
        record("Before payment", initial)
        if (!isUnpaid(initial)) error(diagnosis(initial))

        val imagePath = Path.of("build", "bakong-live.png").toAbsolutePath()
        Files.createDirectories(imagePath.parent)
        Files.writeString(lookupFile, md5)
        writeQr(qr.qr, imagePath)
        println("Open $imagePath and scan it with your banking app. Pay exactly 100 KHR by ${request.expiresAt}.")
        try {
            var lastUnpaid = initial
            while (requests.used < cap) {
                val remaining = Duration.between(Instant.now(), request.expiresAt)
                if (remaining.isZero || remaining.isNegative) break
                Thread.sleep(minOf(interval, remaining))
                if (remaining <= interval || !Instant.now().isBefore(request.expiresAt)) break
                val reply = checkPayment()
                if (isUnpaid(reply)) {
                    lastUnpaid = reply
                    continue
                }
                record("After payment prompt", reply)
                verifyPaid(reply, request, settings)
                return
            }
            record("Last check remained unpaid", lastUnpaid)
            val reason = if (requests.used == cap) "request cap reached" else "QR expired"
            error("Bakong still reported unpaid ($reason). See docs/bakong-sample.md.")
        } finally {
            Files.deleteIfExists(imagePath)
        }
    }

    private class RequestCounter(var used: Int = 0)

    private fun verifyPaid(reply: BakongReply?, request: QrRequest, settings: BakongSettings) {
        if (reply?.status != 200 || reply.body["responseCode"]?.asInt(-1) != 0) error(diagnosis(reply))
        val data = reply.body["data"]
        check(data?.get("amount")?.asString("")?.toBigDecimalOrNull()?.compareTo(request.amount) == 0 &&
            data["currency"]?.asString("") == request.currency.name &&
            data["toAccountId"]?.asString("") == settings.accountId) {
            "Bakong returned success, but the amount, currency or receiver did not match."
        }
    }

    private fun isUnpaid(reply: BakongReply?): Boolean =
        reply?.status in listOf(200, 404) && reply?.body?.get("responseCode")?.asInt(-1) == 1 &&
            reply.body["errorCode"]?.asInt(-1) == 1

    private fun diagnosis(reply: BakongReply?): String = when {
        reply == null -> "No usable HTTP response. Check DNS, TLS and network connectivity from this host."
        reply.body["errorCode"]?.asInt(-1) == 17 ->
            "Bakong reports the daily request limit was exceeded. Stop and try again tomorrow."
        reply.status == 401 || reply.body["errorCode"]?.asInt(-1) == 6 ->
            "Bakong rejected authentication. Check or renew BAKONG_TOKEN for this endpoint."
        reply.status == 403 ->
            "The endpoint returned HTTP 403. Ask NBC or the acquirer to identify the denial using the host and request time."
        else -> "Unexpected Bakong response. See the sanitized HTTP status and fields in docs/bakong-sample.md."
    }

    private fun redact(node: JsonNode, secrets: List<String>): JsonNode = when (node) {
        is ObjectNode -> mapper.createObjectNode().apply {
            node.properties().forEach { (key, value) ->
                val safeKey = redactText(key, secrets)
                if (Regex("token|authorization|password|secret|account|merchant.?id|email|phone|api.?key|hash", RegexOption.IGNORE_CASE)
                        .containsMatchIn(key)) put(safeKey, "[redacted]")
                else set(safeKey, redact(value, secrets))
            }
        }
        is ArrayNode -> mapper.createArrayNode().apply { node.forEach { add(redact(it, secrets)) } }
        is StringNode -> StringNode.valueOf(redactText(node.asString(), secrets))
        else -> node
    }

    private fun redactText(text: String, secrets: List<String>): String =
        secrets.fold(text) { result, secret -> result.replace(secret, "[redacted]", ignoreCase = true) }

    private fun writeQr(payload: String, path: Path) {
        val matrix = QRCodeWriter().encode(payload, BarcodeFormat.QR_CODE, 480, 480)
        val image = BufferedImage(matrix.width, matrix.height, BufferedImage.TYPE_BYTE_BINARY)
        for (y in 0 until matrix.height) for (x in 0 until matrix.width) {
            image.setRGB(x, y, if (matrix[x, y]) 0xFF000000.toInt() else 0xFFFFFFFF.toInt())
        }
        check(ImageIO.write(image, "png", path.toFile())) { "Could not write the QR PNG." }
    }
}
