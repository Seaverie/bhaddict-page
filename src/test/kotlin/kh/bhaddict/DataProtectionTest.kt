package kh.bhaddict

import kh.bhaddict.auth.AuthSecret
import kh.bhaddict.common.DataProtection
import kh.bhaddict.common.EncryptionKeys
import kh.bhaddict.common.validateTransport
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.springframework.mock.env.MockEnvironment
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.AEADBadTagException

class DataProtectionTest {
    @Test
    fun `ciphertext uses fresh nonces and authenticates its content and purpose`() {
        val old = key()
        val current = key()
        val original = EncryptionKeys("PII", "old", mapOf("old" to old))
        val encrypted = original.seal("sample private address")
        assertNotEquals(encrypted, original.seal("sample private address"))
        assertFalse(encrypted.contains("sample private address"))
        assertTrue(encrypted.startsWith("enc1.old."))

        val rotated = EncryptionKeys("PII", "new", mapOf("old" to old, "new" to current))
        val reencrypted = rotated.seal(rotated.open(encrypted))
        assertEquals("sample private address", EncryptionKeys("PII", "new", mapOf("new" to current)).open(reencrypted))
        assertThrows(AEADBadTagException::class.java) {
            EncryptionKeys("BAKONG", "old", mapOf("old" to old)).open(encrypted)
        }
        val data = Base64.getUrlDecoder().decode(encrypted.substringAfterLast('.'))
        data[data.lastIndex] = (data.last().toInt() xor 1).toByte()
        assertThrows(AEADBadTagException::class.java) {
            original.open("enc1.old." + Base64.getUrlEncoder().withoutPadding().encodeToString(data))
        }
    }

    @Test
    fun `lookup hashes are keyed and separated by purpose`() {
        fun protection(): DataProtection {
            val env = MockEnvironment().withProperty("bhaddict.auth.secret", Base64.getEncoder().encodeToString(key()))
            return DataProtection(env, AuthSecret(env))
        }
        val first = protection()
        val value = "someone@example.invalid"
        assertEquals(first.lookup("email", value), first.lookup("email", value))
        assertNotEquals(first.lookup("email", value), first.lookup("phone", value))
        assertNotEquals(first.lookup("email", value), protection().lookup("email", value))
    }

    @Test
    fun `production rejects insecure transports and wildcard CORS`() {
        fun production() = MockEnvironment()
            .withProperty("spring.datasource.url", "jdbc:postgresql://database/shop?sslmode=verify-full")
            .withProperty("spring.datasource.username", "application")
            .withProperty("spring.flyway.user", "migrator")
            .withProperty("spring.data.redis.url", "rediss://redis:6379")
            .withProperty("server.ssl.enabled", "true")
            .withProperty("spring.mail.properties.mail.smtp.starttls.enable", "true")
            .withProperty("spring.mail.properties.mail.smtp.starttls.required", "true")
            .withProperty("spring.mail.properties.mail.smtp.ssl.checkserveridentity", "true")
            .withProperty("bhaddict.auth.cors-origins", "https://shop.example.invalid")

        validateTransport(production())
        for ((property, insecure) in mapOf(
            "spring.datasource.url" to "jdbc:postgresql://database/shop?sslmode=require",
            "spring.data.redis.url" to "redis://redis:6379",
            "server.ssl.enabled" to "false",
            "spring.mail.properties.mail.smtp.starttls.required" to "false",
            "bhaddict.auth.cors-origins" to "*",
            "spring.flyway.user" to "application"
        )) {
            assertThrows(IllegalArgumentException::class.java) { validateTransport(production().withProperty(property, insecure)) }
        }
    }

    private fun key() = ByteArray(32).also(SecureRandom()::nextBytes)

    @Test
    fun `production refuses to initialize if any required key or active ID is missing`() {
        fun randomBase64() = Base64.getEncoder().encodeToString(key())
        val settings = mapOf(
            "bhaddict.auth.secret" to randomBase64(),
            "PII_ENCRYPTION_KEYS" to "pii-v1:${randomBase64()}",
            "PII_ACTIVE_KEY_ID" to "pii-v1",
            "PII_LOOKUP_KEY" to randomBase64(),
            "BAKONG_ENCRYPTION_KEYS" to "bakong-v1:${randomBase64()}",
            "BAKONG_ACTIVE_KEY_ID" to "bakong-v1"
        )
        fun load(without: String? = null): DataProtection {
            val env = MockEnvironment()
            env.setActiveProfiles("prod")
            settings.filterKeys { it != without }.forEach { (property, value) -> env.setProperty(property, value) }
            return DataProtection(env, AuthSecret(env))
        }
        assertNotNull(load())
        settings.keys.forEach { missing -> assertThrows(IllegalStateException::class.java) { load(missing) } }
    }
}
