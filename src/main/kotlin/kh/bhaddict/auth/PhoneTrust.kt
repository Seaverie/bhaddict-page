package kh.bhaddict.auth

import kh.bhaddict.common.DataProtection
import kh.bhaddict.common.DatabaseSql
import org.springframework.beans.factory.annotation.Value
import org.springframework.http.ResponseCookie
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Service
import java.time.Clock
import java.time.Duration
import java.util.UUID

@Service
class PhoneTrust(
    private val jdbc: JdbcTemplate, private val db: DatabaseSql, private val protection: DataProtection,
    private val accounts: AccountRepository, private val tokens: AuthTokens, private val clock: Clock,
    @Value("\${bhaddict.auth.guest-phone-trust-days:90}") days: Long
) {
    private val lifetime = Duration.ofDays(days.also { require(it in 1..3650) { "Invalid guest phone trust duration." } })

    fun lockVerification() {
        jdbc.queryForObject("SELECT id FROM admin_control WHERE id = 1${db.lock}", Int::class.java)
    }

    fun verifyAccount(account: Account, phone: String) {
        val digest = lookup(phone)
        val previous = jdbc.query("SELECT id FROM account WHERE phone_lookup = ? AND id <> ?",
            { row, _ -> UUID.fromString(row.getString(1)) }, digest, db.uuid(account.id))
        if (previous.isNotEmpty()) {
            jdbc.update("UPDATE account SET verified_phone = NULL, phone_lookup = NULL, phone_verified_at = NULL " +
                "WHERE phone_lookup = ? AND id <> ?", digest, db.uuid(account.id))
            previous.forEach { event("PHONE_VERIFICATION_REVOKED", digest, it) }
        }
        if (account.phoneLookup != null && account.phoneLookup != digest) event("PHONE_CHANGED", digest, account.id)
        account.verifiedPhone = phone
        account.phoneLookup = digest
        account.phoneVerifiedAt = clock.instant()
        event("PHONE_VERIFIED", digest, account.id)
    }

    fun issueGuest(phone: String): String {
        val raw = tokens.guestPhoneCredential()
        val digest = lookup(phone)
        jdbc.update("INSERT INTO guest_phone_trust(credential_hash,phone_lookup,expires_at) VALUES (?,?,?)",
            tokens.hash(raw), digest, db.timestamp(clock.instant().plus(lifetime)))
        event("PHONE_VERIFIED", digest, null)
        event("GUEST_CREDENTIAL_ISSUED", digest, null)
        return raw
    }

    fun revokeGuest(phone: String) {
        val digest = lookup(phone)
        if (jdbc.update("UPDATE guest_phone_trust SET revoked_at = ? WHERE phone_lookup = ? AND revoked_at IS NULL",
                db.timestamp(clock.instant()), digest) > 0) event("GUEST_CREDENTIAL_REVOKED", digest, null)
    }

    fun isVerified(account: UUID?, phone: String, credential: String?, lockAccount: Boolean = false): Boolean {
        val digest = lookup(phone)
        if (account != null) {
            val record = if (lockAccount) accounts.lockById(account) else accounts.findById(account).orElse(null)
            return record?.phoneVerifiedAt != null && record.phoneLookup == digest
        }
        if (credential == null || !tokens.isSignedGuestPhoneCredential(credential)) return false
        return jdbc.queryForObject(
            "SELECT count(*) FROM guest_phone_trust WHERE credential_hash = ? AND phone_lookup = ? AND expires_at > ? AND revoked_at IS NULL",
            Int::class.java, tokens.hash(credential), digest, db.timestamp(clock.instant())
        ) == 1
    }

    fun cookie(value: String, secure: Boolean): ResponseCookie = ResponseCookie.from(COOKIE, value)
        .httpOnly(true).secure(secure).sameSite("Lax").path("/")
        .maxAge(if (value.isEmpty()) Duration.ZERO else lifetime).build()

    fun lookup(phone: String): String = protection.lookup("phone", kh.bhaddict.common.canonicalCambodianPhone(phone))

    fun recordAddressPhoneChange(account: UUID, phone: String) {
        event("ADDRESS_PHONE_CHANGED", lookup(phone), account)
    }

    private fun event(event: String, digest: String, account: UUID?) {
        jdbc.update("INSERT INTO phone_security_event(id,event,account_id,phone_lookup,created_at) VALUES (?,?,?,?,?)",
            db.uuid(UUID.randomUUID()), event, db.uuid(account), digest, db.timestamp(clock.instant()))
    }

    companion object { const val COOKIE = "bh-verified-phone" }
}
