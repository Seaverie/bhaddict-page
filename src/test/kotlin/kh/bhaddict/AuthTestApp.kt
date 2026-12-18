package kh.bhaddict

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres
import kh.bhaddict.auth.ResetEmailSender
import kh.bhaddict.auth.SmsSender
import kh.bhaddict.catalog.ImageStorage
import kh.bhaddict.payments.BakongReceipt
import kh.bhaddict.payments.IssuedQr
import kh.bhaddict.payments.PaymentCheck
import kh.bhaddict.payments.PaymentProvider
import kh.bhaddict.payments.QrRequest
import kh.bhaddict.notifications.NotificationTransport
import kh.bhaddict.notifications.OutboundNotification
import org.springframework.boot.builder.SpringApplicationBuilder
import org.springframework.context.ConfigurableApplicationContext
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Primary
import org.springframework.boot.test.context.TestConfiguration
import java.security.SecureRandom
import java.security.MessageDigest
import java.sql.DriverManager
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.util.Base64
import java.util.HexFormat
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicReference
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.CopyOnWriteArrayList
import org.springframework.transaction.support.TransactionSynchronizationManager

@TestConfiguration(proxyBeanMethods = false)
class AuthTestDelivery {
    val codes = ConcurrentHashMap<String, String>()
    val resets = ConcurrentHashMap<String, Pair<UUID, String>>()
    val resetCodes = ConcurrentHashMap<String, String>()
    val images = ConcurrentHashMap<String, ByteArray>()
    val failImageUpload = AtomicBoolean(false)
    val failImageDelete = AtomicBoolean(false)

    @Bean
    @Primary
    fun testSms() = SmsSender { phone, message -> codes[phone] = Regex("[0-9]{6}").find(message)!!.value }

    @Bean
    @Primary
    fun testEmail() = ResetEmailSender { email, id, token, code ->
        resets[email] = id to token
        if (code != null) resetCodes[email] = code
    }

    @Bean
    @Primary
    fun testImageStorage(): ImageStorage = object : ImageStorage {
        override fun upload(key: String, bytes: ByteArray) {
            images[key] = bytes.copyOf()
            check(!failImageUpload.getAndSet(false)) { "Simulated upload failure after object creation" }
        }
        override fun delete(key: String) {
            check(!failImageDelete.getAndSet(false)) { "Simulated deletion failure" }
            images.remove(key)
        }
    }

    @Bean
    @Primary
    fun testClock() = AdjustableClock()

    @Bean
    @Primary
    fun testPaymentProvider(clock: AdjustableClock) = FakePaymentProvider(clock)

    @Bean
    @Primary
    fun testNotificationTransport() = RecordingNotificationTransport()
}

class RecordingNotificationTransport : NotificationTransport {
    val sent = CopyOnWriteArrayList<OutboundNotification>()
    val failNext = AtomicBoolean(false)

    override fun send(notification: OutboundNotification) {
        check(!TransactionSynchronizationManager.isActualTransactionActive())
        if (failNext.getAndSet(false)) throw java.io.IOException("Simulated provider outage")
        sent += notification
    }
}

class AdjustableClock : Clock() {
    private val offset = AtomicReference(Duration.ZERO)
    override fun getZone(): ZoneId = ZoneId.of("UTC")
    override fun withZone(zone: ZoneId): Clock = Clock.offset(Clock.system(zone), offset.get())
    override fun instant(): Instant = Instant.now().plus(offset.get())
    fun advance(delta: Duration) { offset.updateAndGet { it.plus(delta) } }
}

class FakePaymentProvider(private val clock: Clock) : PaymentProvider {
    private val checks = ConcurrentHashMap<String, PaymentCheck>()
    private val latest = ConcurrentHashMap<String, String>()
    @Volatile var beforeVerify: () -> Unit = {}
    val batches = java.util.concurrent.ConcurrentLinkedQueue<List<String>>()
    override fun issue(request: QrRequest): IssuedQr {
        val payload = "TEST:${request.orderNumber}:${request.expiresAt}"
        val hash = md5(payload)
        latest[request.orderNumber] = hash
        return IssuedQr(payload, hash, "bhaddict@devb", clock.instant())
    }

    override fun verify(md5: String): PaymentCheck {
        beforeVerify()
        return checks[md5] ?: PaymentCheck.NoPayment
    }

    override fun verifyBatch(md5s: List<String>): Map<String, PaymentCheck> {
        batches.add(md5s.toList())
        beforeVerify()
        return md5s.associateWith { checks[it] ?: PaymentCheck.NoPayment }
    }

    fun found(orderNumber: String, receipt: BakongReceipt) {
        checks[latest.getValue(orderNumber)] = PaymentCheck.Found(receipt)
    }

    private fun md5(orderNumber: String): String = HexFormat.of().formatHex(
        MessageDigest.getInstance("MD5").digest(orderNumber.toByteArray())
    )
}

fun verifyCheckoutFixture(app: ConfigurableApplicationContext, account: UUID, phone: String) {
    val auth = app.getBean(kh.bhaddict.auth.AuthService::class.java)
    val challenge = auth.requestPhone(kh.bhaddict.auth.PhoneRequest(phone), account)
    val code = app.getBean(AuthTestDelivery::class.java).codes.getValue(phone)
    auth.verifyPhone(kh.bhaddict.auth.PhoneVerifyRequest(challenge.challengeId, code), account)
}

fun authTestApp(url: String, username: String, password: String, vararg extra: String): ConfigurableApplicationContext {
    val secret = Base64.getEncoder().encodeToString(ByteArray(32).also(SecureRandom()::nextBytes))
    return SpringApplicationBuilder(BhaddictApplication::class.java, AuthTestDelivery::class.java)
        .profiles("test")
        .run(
            "--server.port=0", "--server.address=127.0.0.1",
            "--spring.datasource.url=$url", "--spring.datasource.username=$username",
            "--spring.datasource.password=$password", "--bhaddict.auth.secret=$secret",
            "--bhaddict.images.public-base-url=https://images.example.test", *extra
        )
}

class TestPostgres private constructor(
    val url: String, val user: String, val password: String, private val shutdown: () -> Unit
) : AutoCloseable {
    override fun close() = shutdown()

    companion object {
        fun start(): TestPostgres {
            val localUrl = System.getenv("BHADDICT_TEST_POSTGRES_URL")
            if (localUrl.isNullOrBlank()) {
                val embedded = EmbeddedPostgres.start()
                return TestPostgres(embedded.getJdbcUrl("postgres", "postgres"), "postgres", "") { embedded.close() }
            }
            val user = System.getenv("BHADDICT_TEST_POSTGRES_USER") ?: "postgres"
            val password = System.getenv("BHADDICT_TEST_POSTGRES_PASSWORD") ?: ""
            val schema = "bhaddict_test_" + UUID.randomUUID().toString().replace("-", "")
            fun execute(sql: String) {
                DriverManager.getConnection(localUrl, user, password).use { connection ->
                    connection.createStatement().use { it.execute(sql) }
                }
            }
            execute("create schema $schema")
            val separator = if ('?' in localUrl) '&' else '?'
            return TestPostgres("$localUrl${separator}currentSchema=$schema,public", user, password) {
                execute("drop schema $schema cascade")
            }
        }
    }
}
