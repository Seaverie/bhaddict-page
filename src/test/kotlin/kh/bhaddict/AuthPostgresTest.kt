package kh.bhaddict

import kh.bhaddict.auth.AuthService
import kh.bhaddict.common.ApiFailure
import org.junit.jupiter.api.*
import org.junit.jupiter.api.Assertions.*
import org.springframework.boot.web.server.context.WebServerApplicationContext
import org.springframework.context.ConfigurableApplicationContext
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import tools.jackson.databind.JsonNode
import tools.jackson.databind.ObjectMapper
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.sql.SQLException
import java.time.Duration
import java.util.UUID
import java.util.concurrent.Callable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import javax.sql.DataSource

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class AuthPostgresTest {
    private lateinit var database: TestPostgres
    private lateinit var app: ConfigurableApplicationContext
    private lateinit var mapper: ObjectMapper
    private lateinit var client: HttpClient
    private lateinit var delivery: AuthTestDelivery
    private var port = 0
    private val password = "a strong store password"

    @BeforeAll
    fun start() {
        database = TestPostgres.start()
        app = try {
            authTestApp(database.url, database.user, database.password)
        } catch (exception: Exception) {
            database.close()
            throw exception
        }
        port = checkNotNull((app as WebServerApplicationContext).webServer).port
        mapper = app.getBean(ObjectMapper::class.java)
        delivery = app.getBean(AuthTestDelivery::class.java)
        client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build()
    }

    @AfterAll
    fun stop() {
        if (::client.isInitialized) client.close()
        if (::app.isInitialized) app.close()
        if (::database.isInitialized) database.close()
    }

    @Test
    fun `register login refresh and logout use hashed persistent credentials`() {
        val email = "${UUID.randomUUID()}@example.com"
        val credentials = mapOf("email" to email, "password" to password)
        val registered = post("register", credentials, 201)
        assertEquals("CUSTOMER", registered["role"].asString())
        post("register", credentials, 409)
        post("login", credentials + ("password" to "definitely incorrect"), 401)
        val session = post("login", credentials, 200)
        val raw = session["refreshToken"].asString()
        val jdbc = app.getBean(JdbcTemplate::class.java)
        val accountId = UUID.fromString(registered["id"].asString())
        val hash = jdbc.queryForObject("select password_hash from account where id = ?", String::class.java, accountId)
        assertTrue(hash!!.startsWith("$" + "2a$"))
        val stored = jdbc.queryForMap("SELECT email, email_lookup FROM account WHERE id = ?", accountId)
        assertTrue((stored["email"] as String).startsWith("enc1."))
        assertFalse((stored["email"] as String).contains(email))
        assertEquals(app.getBean(kh.bhaddict.common.DataProtection::class.java).lookup("email", email), stored["email_lookup"])
        assertEquals(0L, jdbc.queryForObject("select count(*) from refresh_session where token_hash = ?", Long::class.java, raw))
        val rotated = post("refresh", mapOf("refreshToken" to raw), 200)["refreshToken"].asString()
        assertNotEquals(raw, rotated)
        post("refresh", mapOf("refreshToken" to raw), 401)
        post("refresh", mapOf("refreshToken" to rotated), 401)
        val second = post("login", credentials, 200)["refreshToken"].asString()
        post("logout", mapOf("refreshToken" to second), 204)
        post("refresh", mapOf("refreshToken" to second), 401)
    }

    @Test
    fun `simultaneous refresh can rotate a token only once`() {
        val credentials = account()
        val raw = post("login", credentials, 200)["refreshToken"].asString()
        val params = mapOf("refreshToken" to raw)
        Executors.newFixedThreadPool(2).use { executor ->
            val barrier = CountDownLatch(2)
            val call = Callable {
                barrier.countDown()
                check(barrier.await(10, TimeUnit.SECONDS))
                send("refresh", params).statusCode()
            }
            val first = executor.submit(call)
            val second = executor.submit(call)
            assertEquals(listOf(200, 401), listOf(first.get(15, TimeUnit.SECONDS), second.get(15, TimeUnit.SECONDS)).sorted())
        }
    }

    @Test
    fun `guest OTP proof is bound to the guest session and consumed once`() {
        val phone = "+85512345678"
        val session = "A".repeat(43)
        val request = mapOf("phone" to phone, "guestSession" to session)
        val challenge = post("otp/request", request, 202)["challengeId"].asString()
        val verify = mapOf("challengeId" to challenge, "code" to delivery.codes.getValue(phone), "guestSession" to session)
        post("otp/verify", verify + ("guestSession" to "B".repeat(43)), 400)
        val proof = post("otp/verify", verify, 200)["checkoutProof"].asString()
        post("otp/verify", verify, 400)
        val service = app.getBean(AuthService::class.java)
        val tx = TransactionTemplate(app.getBean(PlatformTransactionManager::class.java))
        assertThrows(ApiFailure::class.java) { tx.executeWithoutResult { service.consumeGuestPhoneProof(proof, session, "+85522345678") } }
        tx.executeWithoutResult { service.consumeGuestPhoneProof(proof, session, phone) }
        assertThrows(ApiFailure::class.java) { tx.executeWithoutResult { service.consumeGuestPhoneProof(proof, session, phone) } }
    }

    @Test
    fun `OTP attempt limit persists failed attempts`() {
        val phone = "+85512345679"
        val session = "C".repeat(43)
        val challenge = post("otp/request", mapOf("phone" to phone, "guestSession" to session), 202)["challengeId"].asString()
        val code = delivery.codes.getValue(phone)
        val wrongCode = if (code == "000000") "000001" else "000000"
        val verify = mapOf("challengeId" to challenge, "code" to wrongCode, "guestSession" to session)
        repeat(5) { post("otp/verify", verify, 400) }
        post("otp/verify", verify + ("code" to code), 400)
    }

    @Test
    fun `five failed passwords lock the account until the cooldown ends`() {
        val credentials = account()
        repeat(5) { post("login", credentials + ("password" to "invalid secure password"), 401) }
        post("login", credentials, 401)
        app.getBean(AdjustableClock::class.java).advance(java.time.Duration.ofMinutes(16))
        post("login", credentials, 200)
    }

    @Test
    @org.junit.jupiter.api.extension.ExtendWith(org.springframework.boot.test.system.OutputCaptureExtension::class)
    fun `auth secrets are absent from server output`(output: org.springframework.boot.test.system.CapturedOutput) {
        val credentials = account()
        val session = post("login", credentials, 200)
        val access = session["accessToken"].asString()
        val phone = "+85513731468"
        val challenge = post("otp/request", mapOf("phone" to phone), 202, access)["challengeId"].asString()
        val code = delivery.codes.getValue(phone)
        post("otp/verify", mapOf("challengeId" to challenge, "code" to code), 200, access)
        val email = credentials.getValue("email")
        post("password-reset/request", mapOf("email" to email), 202)
        val reset = delivery.resets.getValue(email).second
        listOf(access, session["refreshToken"].asString(), reset, phone, credentials.getValue("password")).forEach {
            assertFalse(output.all.contains(it), "A sensitive value appeared in server output")
        }
        assertFalse(Regex("(?<![0-9])" + code + "(?![0-9])").containsMatchIn(output.all), "An OTP appeared in server output")
    }

    @Test
    fun `password reset invalidates access and refresh credentials`() {
        val credentials = account()
        val email = credentials.getValue("email")
        val session = post("login", credentials, 200)
        val access = session["accessToken"].asString()
        val raw = session["refreshToken"].asString()
        val phone = "+85512345680"
        val phoneChallenge = post("otp/request", mapOf("phone" to phone), 202, access)["challengeId"].asString()
        post("otp/verify", mapOf("challengeId" to phoneChallenge, "code" to delivery.codes.getValue(phone)), 200, access)
        post("password-reset/request", mapOf("email" to email), 202)
        val (id, resetToken) = delivery.resets.getValue(email)
        val reset = mapOf("challengeId" to id.toString(), "token" to resetToken,
            "password" to "a different secure password", "code" to delivery.codes.getValue(phone))
        post("password-reset/confirm", reset + ("code" to if (reset["code"] == "000000") "000001" else "000000"), 400)
        post("password-reset/confirm", reset, 204)
        post("password-reset/confirm", reset, 400)
        post("refresh", mapOf("refreshToken" to raw), 401)
        post("otp/request", mapOf("phone" to "+85512345681"), 401, access)
        post("login", credentials, 401)
        post("login", credentials + ("password" to reset.getValue("password")), 200)
    }

    @Test
    fun `Flyway constraints and skip locked run on real PostgreSQL`() {
        val credentials = account()
        val email = credentials.getValue("email")
        val protection = app.getBean(kh.bhaddict.common.DataProtection::class.java)
        val lookup = protection.lookup("email", email)
        val dataSource = app.getBean(DataSource::class.java)
        dataSource.connection.use { locked ->
            locked.autoCommit = false
            locked.prepareStatement("select id from account where email_lookup = ? for update").use {
                it.setString(1, lookup)
                it.executeQuery().use { rows -> assertTrue(rows.next()) }
            }
            dataSource.connection.use { other ->
                other.prepareStatement("select id from account where email_lookup = ? for update skip locked").use {
                    it.setString(1, lookup)
                    it.executeQuery().use { rows -> assertFalse(rows.next()) }
                }
            }
            locked.rollback()
        }
        dataSource.connection.use { connection ->
            val error = assertThrows(SQLException::class.java) {
                connection.prepareStatement("insert into account(id,email,password_hash,role,email_lookup) values (?,?,?,?,?)").use {
                    it.setObject(1, UUID.randomUUID())
                    it.setString(2, protection.encrypt(email))
                    it.setString(3, "hash")
                    it.setString(4, "CUSTOMER")
                    it.setString(5, lookup)
                    it.executeUpdate()
                }
            }
            assertEquals("23505", error.sqlState)
        }
    }

    private fun account(): Map<String, String> =
        mapOf("email" to "${UUID.randomUUID()}@example.com", "password" to password).also { post("register", it, 201) }

    private fun post(path: String, body: Map<String, String>, status: Int, access: String? = null): JsonNode {
        val response = send(path, body, access)
        assertEquals(status, response.statusCode(), response.body())
        return mapper.readTree(response.body().ifBlank { "{}" })
    }

    private fun send(path: String, body: Map<String, String>, access: String? = null): HttpResponse<String> {
        val builder = HttpRequest.newBuilder(URI.create("http://127.0.0.1:$port/api/v1/auth/$path"))
            .timeout(Duration.ofSeconds(10)).header("Content-Type", "application/json")
        if (access != null) builder.header("Authorization", "Bearer $access")
        return client.send(builder.POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(body))).build(),
            HttpResponse.BodyHandlers.ofString())
    }
}
