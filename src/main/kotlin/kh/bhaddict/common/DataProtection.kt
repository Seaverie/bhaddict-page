package kh.bhaddict.common

import jakarta.persistence.AttributeConverter
import jakarta.persistence.Converter
import kh.bhaddict.auth.AuthSecret
import org.springframework.core.env.Environment
import org.springframework.core.env.Profiles
import org.springframework.stereotype.Component
import java.nio.charset.StandardCharsets.UTF_8
import java.security.SecureRandom
import java.util.Base64
import java.util.HexFormat
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

internal class EncryptionKeys(private val purpose: String, val active: String, private val keys: Map<String, ByteArray>) {
    private val random = SecureRandom()

    init {
        require(active in keys && keys.all { (id, bytes) -> ID.matches(id) && bytes.size == 32 }) {
            "Invalid AES-256 key ring configuration."
        }
    }

    fun seal(value: String): String {
        val nonce = ByteArray(12).also(random::nextBytes)
        val encrypted = cipher(Cipher.ENCRYPT_MODE, active, nonce).doFinal(value.toByteArray(UTF_8))
        return "enc1.$active.${Base64.getUrlEncoder().withoutPadding().encodeToString(nonce + encrypted)}"
    }

    fun uses(key: ByteArray): Boolean = keys.values.any { it.contentEquals(key) }
    fun sharesKey(other: EncryptionKeys): Boolean = keys.values.any(other::uses)

    fun open(value: String): String {
        val parts = value.split('.', limit = 3)
        require(parts.size == 3 && parts[0] == "enc1") { "Invalid encrypted value." }
        val bytes = Base64.getUrlDecoder().decode(parts[2])
        require(bytes.size >= 28) { "Invalid encrypted value." }
        return cipher(Cipher.DECRYPT_MODE, parts[1], bytes.copyOfRange(0, 12))
            .doFinal(bytes, 12, bytes.size - 12).toString(UTF_8)
    }

    private fun cipher(mode: Int, id: String, nonce: ByteArray) = Cipher.getInstance("AES/GCM/NoPadding").apply {
        val key = keys[id] ?: error("Encrypted record uses an unavailable key.")
        init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
        updateAAD("$purpose:$id".toByteArray(UTF_8))
    }

    private companion object { val ID = Regex("[A-Za-z0-9_-]{1,32}") }
}

@Component
class DataProtection(env: Environment, auth: AuthSecret) {
    private val production = env.acceptsProfiles(Profiles.of("prod"))
    private val local by lazy { auth.load() }
    internal val personal = ring(env, "PII")
    internal val bakong = ring(env, "BAKONG")
    private val lookupKey = env.getProperty("PII_LOOKUP_KEY")?.takeIf(String::isNotBlank)?.let(::decode)
        ?: if (production) error("Set PII_LOOKUP_KEY.") else mac(local, "local-pii-lookup")

    init {
        require(!personal.sharesKey(bakong) && !personal.uses(lookupKey) && !bakong.uses(lookupKey) &&
            !personal.uses(local) && !bakong.uses(local) && !lookupKey.contentEquals(local)) {
            "JWT, personal data, Bakong, and lookup keys must be distinct."
        }
    }

    fun lookup(purpose: String, value: String): String = HexFormat.of().formatHex(mac(lookupKey, "$purpose:$value"))

    fun encrypt(value: String): String = personal.seal(value)
    fun decrypt(value: String): String = if (value.startsWith("enc1.")) personal.open(value) else value

    private fun ring(env: Environment, purpose: String): EncryptionKeys {
        val supplied = env.getProperty("${purpose}_ENCRYPTION_KEYS")?.takeIf(String::isNotBlank)
        if (supplied == null) {
            check(!production) { "Set ${purpose}_ENCRYPTION_KEYS and ${purpose}_ACTIVE_KEY_ID." }
            return EncryptionKeys(purpose, "local", mapOf("local" to mac(local, "local-encryption:$purpose")))
        }
        val entries = supplied.split(',').map {
            val split = it.indexOf(':')
            require(split > 0) { "Invalid $purpose key ring configuration." }
            it.substring(0, split) to decode(it.substring(split + 1))
        }
        require(entries.map { it.first }.distinct().size == entries.size) { "Duplicate encryption key IDs." }
        val active = env.getProperty("${purpose}_ACTIVE_KEY_ID") ?: error("Set ${purpose}_ACTIVE_KEY_ID.")
        return EncryptionKeys(purpose, active, entries.toMap())
    }

    private fun decode(encoded: String): ByteArray {
        val key = runCatching { Base64.getDecoder().decode(encoded) }.getOrNull()
        require(key?.size == 32) { "Protection keys must be 32 random bytes encoded as Base64." }
        return key
    }

    private fun mac(key: ByteArray, value: String): ByteArray = Mac.getInstance("HmacSHA256").run {
        init(SecretKeySpec(key, "HmacSHA256"))
        doFinal(value.toByteArray(UTF_8))
    }
}

@Converter
@Component
class PersonalDataConverter(private val protection: DataProtection) : AttributeConverter<String, String> {
    override fun convertToDatabaseColumn(value: String?): String? = value?.let(protection::encrypt)
    override fun convertToEntityAttribute(value: String?): String? = value?.let(protection::decrypt)
}
