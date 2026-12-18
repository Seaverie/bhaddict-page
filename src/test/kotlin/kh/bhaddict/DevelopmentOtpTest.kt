package kh.bhaddict

import kh.bhaddict.auth.DevelopmentSmsSender
import kh.bhaddict.auth.SmsSender
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.api.extension.ExtendWith
import org.springframework.boot.test.system.CapturedOutput
import org.springframework.boot.test.system.OutputCaptureExtension
import org.springframework.boot.builder.SpringApplicationBuilder
import org.springframework.boot.web.server.context.WebServerApplicationContext
import tools.jackson.databind.ObjectMapper
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.nio.file.Path

@ExtendWith(OutputCaptureExtension::class)
class DevelopmentOtpTest {
    @Test
    fun `dev checkout routes work and request logs never show secrets`(@TempDir root: Path, output: CapturedOutput) {
        val outbox = root.resolve("build/dev-sms")
        SpringApplicationBuilder(BhaddictApplication::class.java).profiles("dev").run(
            "--server.port=0", "--server.address=127.0.0.1",
            "--SQLITE_PATH=${root.resolve("test.sqlite")}",
            "--bhaddict.auth.secret=", "--bhaddict.auth.dev-secret-path=${root.resolve("dev-secret")}",
            "--bhaddict.admin.bootstrap-email=", "--bhaddict.admin.bootstrap-password=",
            "--bhaddict.sms.dev-directory=$outbox", "--bhaddict.payments.jobs-enabled=false",
            "--bhaddict.request-log.enabled=true", "--bhaddict.request-log.detailed=true",
            "--bhaddict.bakong.test-total=true", "--bhaddict.bakong.account-type=INDIVIDUAL",
            "--bhaddict.bakong.account-id=bhaddict@devb"
        ).use { app ->
            assertInstanceOf(DevelopmentSmsSender::class.java, app.getBean(SmsSender::class.java))
            val port = checkNotNull((app as WebServerApplicationContext).webServer).port
            val json = app.getBean(ObjectMapper::class.java)
            HttpClient.newHttpClient().use { client ->
                val session = "A".repeat(43)
                fun send(method: String, path: String, body: Any? = null, token: String? = null, guest: String? = null,
                         idempotencyKey: String? = null): HttpResponse<String> {
                    val request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:$port/api/v1$path"))
                    if (token != null) request.header("Authorization", "Bearer $token")
                    if (guest != null) request.header("X-Guest-Cart", guest)
                    if (idempotencyKey != null) request.header("Idempotency-Key", idempotencyKey)
                    if (body != null) request.header("Content-Type", "application/json")
                    val publisher = if (body == null) HttpRequest.BodyPublishers.noBody()
                        else HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body))
                    return client.send(request.method(method, publisher).build(), HttpResponse.BodyHandlers.ofString())
                }
                for (phone in listOf("012345678", "+85512345678", "12345678")) {
                    val response = send("POST", "/auth/otp/request", mapOf("phone" to phone, "guestSession" to session))
                    assertEquals(202, response.statusCode())
                    assertEquals(setOf("challengeId"), json.readTree(response.body()).properties().map { it.key }.toSet())
                }
                val bad = send("POST", "/auth/otp/request", mapOf("phone" to "+855000SECRET", "guestSession" to session))
                assertEquals(400, bad.statusCode())
                val badBody = json.readTree(bad.body())
                assertEquals("INVALID_REQUEST", badBody["code"].asString())
                val badId = badBody["requestId"].asString()
                assertEquals(badId, bad.headers().firstValue("X-Request-ID").orElseThrow())

                val password = "verification-password-test"
                val email = "private-checkout@example.invalid"
                val credentials = mapOf("email" to email, "password" to password)
                assertEquals(201, send("POST", "/auth/register", credentials).statusCode())
                val login = send("POST", "/auth/login", credentials)
                assertEquals(200, login.statusCode())
                val sessionBody = json.readTree(login.body())
                val access = sessionBody["accessToken"].asString()

                val variant = json.readTree(send("GET", "/products/black-cotton-t-shirt").body())["variants"]
                    .first { it["sku"].asString() == "BH-TEE-M-BLK" }["id"].asString()
                val cartPath = "/cart/items/$variant"
                assertEquals(200, send("PUT", cartPath, mapOf("quantity" to 1), token = access).statusCode())
                assertEquals(200, send("PUT", cartPath, mapOf("quantity" to 1)).statusCode())
                for ((method, path) in listOf("GET" to "/cart", "PUT" to cartPath)) {
                    val result = send(method, path, if (method == "PUT") mapOf("quantity" to 1) else null, guest = session)
                    assertEquals(404, result.statusCode())
                    assertEquals("CART_NOT_FOUND", json.readTree(result.body())["code"].asString())
                }

                fun location(path: String) = json.readTree(send("GET", path).body()).first()["id"].asString()
                val province = location("/locations")
                val district = location("/locations?parentId=$province")
                val commune = location("/locations?parentId=$district")
                val address = mapOf("provinceId" to province, "districtId" to district, "communeId" to commune,
                    "recipientName" to "Private recipient", "recipientPhone" to "012345678", "addressLine" to "Private address")
                assertEquals(400, send("POST", "/me/addresses", address - "recipientPhone", token = access).statusCode())
                assertEquals(201, send("POST", "/me/addresses", address, token = access).statusCode())
                val checkoutAddress = address + ("recipientPhone" to "012345679")
                val otpRequest = send("POST", "/auth/otp/request", mapOf("phone" to "012345679"), token = access)
                assertEquals(202, otpRequest.statusCode())
                val code = Files.list(outbox).use { messages ->
                    messages.map { Files.readAllLines(it) }.filter { it.first() == "+85512345679" }
                        .map { Regex("code is ([0-9]{6})").find(it[1])!!.groupValues[1] }.findFirst().orElseThrow()
                }
                assertEquals(200, send("POST", "/auth/otp/verify",
                    mapOf("challengeId" to json.readTree(otpRequest.body())["challengeId"].asString(), "code" to code),
                    token = access).statusCode())
                val checkout = mapOf("quote" to mapOf("currency" to "KHR", "address" to checkoutAddress), "paymentMethod" to "KHQR")
                val placed = send("POST", "/orders", checkout, token = access, idempotencyKey = "test-khqr-cent")
                assertEquals(201, placed.statusCode())
                val orderId = json.readTree(placed.body())["order"]["id"].asString()
                val payment = json.readTree(send("GET", "/orders/$orderId/payment", token = access).body())
                assertEquals("USD", payment["currency"].asString())
                assertEquals(0, java.math.BigDecimal("0.01").compareTo(payment["amount"].decimalValue()))
                val qr = payment["qr"].asString()
                val decoded = kh.gov.nbc.bakong_khqr.BakongKHQR.decode(qr).data
                assertEquals("840", decoded.transactionCurrency)
                assertEquals(0, java.math.BigDecimal("0.01").compareTo(checkNotNull(decoded.transactionAmount).toBigDecimal()))
                assertFalse(output.all.contains(qr), "The QR appeared in the logs")
                listOf(password, email, access, sessionBody["refreshToken"].asString(), session, "+85512345678",
                    "012345678", "+855000SECRET", "Private address", "Private recipient").forEach {
                    assertFalse(output.all.contains(it), "A sensitive request value appeared in the logs")
                }
                val logLine = output.all.lineSequence().single { it.contains("requestId=$badId") }
                assertTrue(logLine.contains("code=INVALID_REQUEST") && logLine.contains("fields=[phone]"))
                assertTrue(output.all.lineSequence().any { it.contains("path=/api/v1/me/addresses status=201") && it.contains("role=CUSTOMER") })
            }
            Files.list(outbox).use { files ->
                val messages = files.toList()
                assertEquals(4, messages.size)
                messages.forEach {
                    val lines = Files.readAllLines(it)
                    assertTrue(lines.first() in setOf("+85512345678", "+85512345679"))
                    assertTrue(Regex(".*verification code is [0-9]{6}\\..*").matches(lines[1]))
                    val otp = Regex("code is ([0-9]{6})").find(lines[1])!!.groupValues[1]
                    assertFalse(Regex("(?<![0-9])" + otp + "(?![0-9])").containsMatchIn(output.all), "An OTP appeared in the logs")
                }
            }
        }
    }
}
