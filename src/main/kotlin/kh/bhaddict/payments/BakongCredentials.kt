package kh.bhaddict.payments

import kh.bhaddict.common.DatabaseSql
import kh.bhaddict.common.DataProtection
import com.nimbusds.jwt.SignedJWT
import org.slf4j.LoggerFactory
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.core.RowMapper
import org.springframework.stereotype.Service
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import java.time.Clock
import java.time.Instant
import java.util.Base64
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

@Service
class BakongCredentials(
    private val settings: BakongSettings, private val jdbc: JdbcTemplate, private val http: BakongHttp,
    private val clock: Clock, private val db: DatabaseSql, manager: PlatformTransactionManager,
    private val protection: DataProtection
) {
    private val tx = TransactionTemplate(manager)
    private val logger = LoggerFactory.getLogger(javaClass)
    // Only credentials written before key IDs were introduced need this key.
    private val legacyKey by lazy {
        val bytes = runCatching { Base64.getDecoder().decode(settings.credentialKey) }.getOrNull()
        bytes?.takeIf { it.size == 32 }?.let { SecretKeySpec(it, "AES") }
    }

    fun current(): String? {
        val now = clock.instant()
        val credential = jdbc.query("SELECT token_encrypted,token_expires_at FROM bakong_credential WHERE id = 1", RowMapper { row, _ ->
            row.getString("token_encrypted") to db.instant(row, "token_expires_at")
        }).single()
        if (credential.first != null && credential.second?.isAfter(now) == true) {
            return unseal(checkNotNull(credential.first))
        }
        return settings.token.takeIf { expiration(it)?.isAfter(now) == true }
    }

    fun requestRenewal() {
        jdbc.update("UPDATE bakong_credential SET force_renew = true WHERE id = 1")
    }

    fun renewIfNeeded() {
        if (settings.email.isBlank()) return
        val lease = UUID.randomUUID()
        val now = clock.instant()
        val claimed = tx.execute {
            val row = jdbc.query("""
                SELECT token_expires_at,force_renew FROM bakong_credential
                WHERE id = 1 AND next_attempt_at <= ? AND (lease_until IS NULL OR lease_until <= ?)
                ${db.skipLocked}
            """.trimIndent(), RowMapper { r, _ ->
                db.instant(r, "token_expires_at") to r.getBoolean("force_renew")
            }, db.timestamp(now), db.timestamp(now)).singleOrNull() ?: return@execute false
            val expiry = row.first ?: expiration(settings.token)
            if (!row.second && expiry?.isAfter(now) == true) return@execute false
            jdbc.update("UPDATE bakong_credential SET lease_id = ?, lease_until = ? WHERE id = 1",
                db.uuid(lease), db.timestamp(now.plusSeconds(60)))
            true
        }
        if (claimed != true) return

        val token = try {
            http.renew()
        } catch (limit: BakongQuotaExceeded) {
            jdbc.update("UPDATE bakong_credential SET lease_id = NULL, lease_until = NULL, next_attempt_at = ? " +
                "WHERE id = 1 AND lease_id = ?", db.timestamp(limit.retryAt), db.uuid(lease))
            return
        }
        val expires = token?.let(::expiration)?.takeIf { it.isAfter(clock.instant()) }
        val finished = clock.instant()
        tx.executeWithoutResult {
            if (token != null && expires != null) {
                jdbc.update("""
                    UPDATE bakong_credential SET token_encrypted = ?, token_expires_at = ?, force_renew = false,
                    lease_id = NULL, lease_until = NULL, next_attempt_at = ?
                    WHERE id = 1 AND lease_id = ?
                """.trimIndent(), protection.bakong.seal(token), db.timestamp(expires), db.timestamp(finished), db.uuid(lease))
            } else {
                val updated = jdbc.update("""
                    UPDATE bakong_credential SET lease_id = NULL, lease_until = NULL, next_attempt_at = ?
                    WHERE id = 1 AND lease_id = ?
                """.trimIndent(), db.timestamp(finished.plusSeconds(900)), db.uuid(lease))
                if (updated == 1) {
                    jdbc.update("INSERT INTO operational_alert(kind,message,created_at) VALUES (?,?,?)",
                        "BAKONG_RENEWAL_FAILED", "Bakong token renewal failed. Verify the registered email and credentials.", db.timestamp(finished))
                    logger.warn("Bakong token renewal failed")
                }
            }
        }
    }

    private fun expiration(token: String): Instant? = runCatching {
        SignedJWT.parse(token).jwtClaimsSet.expirationTime?.toInstant()
    }.getOrNull()

    fun rotateStoredToken() {
        val encoded = jdbc.query("SELECT token_encrypted FROM bakong_credential WHERE id = 1",
            RowMapper { row, _ -> row.getString(1) }).singleOrNull() ?: return
        if (encoded.startsWith("enc1.${protection.bakong.active}.")) return
        val token = unseal(encoded)
        if (token == null) {
            logger.warn("Bakong credential rotation requires an available legacy or retired key")
            return
        }
        jdbc.update("UPDATE bakong_credential SET token_encrypted = ? WHERE id = 1 AND token_encrypted = ?",
            protection.bakong.seal(token), encoded)
    }

    private fun unseal(encoded: String): String? = runCatching {
        if (encoded.startsWith("enc1.")) return@runCatching protection.bakong.open(encoded)
        val bytes = Base64.getDecoder().decode(encoded)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, checkNotNull(legacyKey), GCMParameterSpec(128, bytes.copyOfRange(0, 12)))
        cipher.doFinal(bytes, 12, bytes.size - 12).toString(Charsets.UTF_8)
    }.getOrNull()

}
