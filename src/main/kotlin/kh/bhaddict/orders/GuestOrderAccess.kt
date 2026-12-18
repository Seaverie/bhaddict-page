package kh.bhaddict.orders

import kh.bhaddict.auth.AuthTokens
import kh.bhaddict.common.DataProtection
import kh.bhaddict.common.DatabaseSql
import kh.bhaddict.common.EphemeralStore
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.core.RowMapper
import org.springframework.stereotype.Component
import org.springframework.transaction.support.TransactionSynchronization
import org.springframework.transaction.support.TransactionSynchronizationManager
import org.springframework.web.context.request.RequestContextHolder
import org.springframework.web.context.request.ServletRequestAttributes
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.security.MessageDigest

@Component
class GuestOrderAccess(
    private val jdbc: JdbcTemplate, private val db: DatabaseSql, private val tokens: AuthTokens,
    private val clock: Clock, private val limiter: EphemeralStore, private val protection: DataProtection
) {
    fun authorize(order: StoreOrder, token: String?, sensitive: Boolean): Boolean {
        if (token == null || !FORMAT.matches(token) || !active(order)) return false
        val context = RequestContextHolder.getRequestAttributes() as? ServletRequestAttributes
        if (context != null && !limiter.permit(
                "guest-order:${protection.lookup("rate-limit", context.request.remoteAddr)}", 120, Duration.ofMinutes(1)
            )) return false
        val credentials = jdbc.query(
            "SELECT guest_access_hash, guest_previous_hash, guest_previous_until " +
                "FROM store_order WHERE id = ? AND account_id IS NULL" + if (sensitive) db.lock else "",
            RowMapper { row, _ ->
                Credential(row.getString(1), row.getString(2), db.instant(row, "guest_previous_until"))
            }, db.uuid(order.id)
        ).singleOrNull() ?: return false
        val now = clock.instant()
        if (!active(order)) return false
        val hash = tokens.hash(token)
        val inGrace = credentials.previousUntil?.isAfter(now) == true
        if (!matches(hash, credentials.current)) {
            if (!inGrace || !matches(hash, credentials.previous)) return false
            val replacement = tokens.rotateOrderAccess(order.id, token)
            if (matches(tokens.hash(replacement), credentials.current)) publish(context, replacement)
            return true
        }
        if (!sensitive || inGrace) return true
        val replacement = tokens.rotateOrderAccess(order.id, token)
        val changed = jdbc.update(
            "UPDATE store_order SET guest_access_hash = ?, guest_previous_hash = ?, guest_previous_until = ? " +
                "WHERE id = ? AND guest_access_hash = ?",
            tokens.hash(replacement), hash, db.timestamp(now.plusSeconds(120)), db.uuid(order.id), hash
        ) == 1
        if (changed) publish(context, replacement)
        return changed
    }

    fun recover(order: StoreOrder): String {
        val token = tokens.opaque()
        check(jdbc.update(
            "UPDATE store_order SET guest_access_hash = ?, guest_previous_hash = NULL, guest_previous_until = NULL " +
                "WHERE id = ? AND account_id IS NULL", tokens.hash(token), db.uuid(order.id)
        ) == 1)
        return token
    }

    private fun matches(hash: String, stored: String?): Boolean =
        stored != null && MessageDigest.isEqual(hash.toByteArray(), stored.toByteArray())

    private fun publish(context: ServletRequestAttributes?, replacement: String) {
        if (context?.response != null) {
            TransactionSynchronizationManager.registerSynchronization(object : TransactionSynchronization {
                override fun afterCommit() {
                    context.response?.setHeader("X-Guest-Order", replacement)
                }
            })
        }
    }

    fun active(order: StoreOrder): Boolean = clock.instant().isBefore(order.createdAt.plus(Duration.ofDays(30)))

    private data class Credential(val current: String, val previous: String?, val previousUntil: Instant?)

    private companion object { val FORMAT = Regex("[A-Za-z0-9_-]{43}") }
}
