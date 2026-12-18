package kh.bhaddict.payments

import kh.bhaddict.common.DatabaseSql
import kh.bhaddict.orders.Currency
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.core.RowMapper
import org.springframework.stereotype.Repository
import java.sql.ResultSet
import java.time.Instant
import java.util.UUID

enum class ReviewResolution { CONFIRM, REFUND, REJECT }

data class PaymentAttempt(
    val orderId: UUID, val qr: String, val md5: String, val account: String, val issuedAt: Instant,
    val reconcileUntil: Instant, val attempts: Int, val lease: UUID?
)

data class PaymentReview(
    val id: UUID, val orderId: UUID, val reason: String, val receipt: BakongReceipt?,
    val observedAt: Instant, val resolvedAt: Instant?, val resolution: ReviewResolution?
)

@Repository
class PaymentRepository(
    private val jdbc: JdbcTemplate, private val db: DatabaseSql,
    private val protection: kh.bhaddict.common.DataProtection
) {
    fun requestFinalCheck(orderId: UUID, now: Instant) {
        jdbc.update(
            "UPDATE khqr_payment SET next_poll_at = ? WHERE order_id = ? AND next_poll_at > ?",
            db.timestamp(now), db.uuid(orderId), db.timestamp(now)
        )
    }

    fun requestReconciliation(orderId: UUID, now: Instant) {
        jdbc.update("UPDATE khqr_payment SET next_poll_at = ? WHERE order_id = ? " +
            "AND next_poll_at IS NULL AND lease_id IS NULL", db.timestamp(now), db.uuid(orderId))
    }
    fun create(order: UUID, qr: IssuedQr, expiresAt: Instant, now: Instant) {
        jdbc.update("""
            INSERT INTO khqr_payment(order_id,qr_payload,md5,expected_account,issued_at,next_poll_at,reconcile_until)
            VALUES (?,?,?,?,?,?,?)
        """.trimIndent(), db.uuid(order), protection.encrypt(qr.qr), qr.md5, protection.encrypt(qr.receiver),
            db.timestamp(qr.issuedAt), db.timestamp(now.plusSeconds(30)),
            db.timestamp(expiresAt.plusSeconds(86_400)))
    }

    fun byOrder(id: UUID): PaymentAttempt? = jdbc.query(
        "SELECT * FROM khqr_payment WHERE order_id = ?", attemptMapper, db.uuid(id)
    ).singleOrNull()

    fun locked(id: UUID): PaymentAttempt? = jdbc.query(
        "SELECT * FROM khqr_payment WHERE order_id = ?${db.lock}", attemptMapper, db.uuid(id)
    ).singleOrNull()

    fun leaseForRenewal(order: UUID, lease: UUID, now: Instant): Boolean = jdbc.update("""
        UPDATE khqr_payment SET lease_id = ?, lease_until = ?, last_poll_at = ?
        WHERE order_id = ? AND (lease_until IS NULL OR lease_until <= ?)
          AND (last_poll_at IS NULL OR last_poll_at <= ?)
    """.trimIndent(), db.uuid(lease), db.timestamp(now.plusSeconds(120)), db.timestamp(now),
        db.uuid(order), db.timestamp(now), db.timestamp(now.minusSeconds(30))) == 1

    fun releaseRenewal(order: UUID, lease: UUID) {
        jdbc.update("UPDATE khqr_payment SET lease_id = NULL, lease_until = NULL WHERE order_id = ? AND lease_id = ?",
            db.uuid(order), db.uuid(lease))
    }

    fun replace(attempt: PaymentAttempt, qr: IssuedQr, oldExpiry: Instant, expiresAt: Instant, now: Instant) {
        jdbc.update("""
            INSERT INTO khqr_retired_attempt(md5,order_id,issued_at,expired_at,replaced_at) VALUES (?,?,?,?,?)
        """.trimIndent(), attempt.md5, db.uuid(attempt.orderId), db.timestamp(attempt.issuedAt),
            db.timestamp(oldExpiry), db.timestamp(now))
        check(jdbc.update("""
            UPDATE khqr_payment SET qr_payload = ?, md5 = ?, expected_account = ?, issued_at = ?, next_poll_at = ?,
                reconcile_until = ?, poll_count = 0, lease_id = NULL, lease_until = NULL
            WHERE order_id = ? AND lease_id = ?
        """.trimIndent(), protection.encrypt(qr.qr), qr.md5, protection.encrypt(qr.receiver), db.timestamp(qr.issuedAt),
            db.timestamp(now.plusSeconds(30)), db.timestamp(expiresAt.plusSeconds(86_400)),
            db.uuid(attempt.orderId), db.uuid(attempt.lease)) == 1)
    }

    fun claim(now: Instant, lease: UUID, limit: Int): List<PaymentAttempt> = jdbc.query("""
        WITH due AS (
            SELECT order_id FROM khqr_payment WHERE next_poll_at <= ?
                AND (last_poll_at IS NULL OR last_poll_at <= ?)
                AND (lease_until IS NULL OR lease_until <= ?)
            ORDER BY next_poll_at, order_id LIMIT ? ${db.skipLocked}
        )
        UPDATE khqr_payment AS p SET lease_id = ?, lease_until = ?, last_poll_at = ?
        FROM due WHERE p.order_id = due.order_id RETURNING ${if (db.sqlite) "*" else "p.*"}
    """.trimIndent(), attemptMapper, db.timestamp(now), db.timestamp(now.minusSeconds(30)),
        db.timestamp(now), limit, db.uuid(lease), db.timestamp(now.plusSeconds(120)), db.timestamp(now))

    fun reschedule(attempt: PaymentAttempt, at: Instant?) {
        jdbc.update("""
            UPDATE khqr_payment SET next_poll_at = ?, lease_id = NULL, lease_until = NULL,
                poll_count = poll_count + 1 WHERE order_id = ? AND lease_id = ?
        """.trimIndent(), db.timestamp(at), db.uuid(attempt.orderId), db.uuid(attempt.lease))
    }

    fun claimReceipt(order: UUID, receipt: BakongReceipt, now: Instant, disposition: String): Boolean =
        jdbc.update("""
            INSERT INTO payment_receipt(transaction_hash,order_id,amount,currency,recipient,provider_created_at,
                provider_acknowledged_at,observed_at,disposition)
            VALUES (?,?,?,?,?,?,?,?,?) ON CONFLICT DO NOTHING
        """.trimIndent(), receipt.hash, db.uuid(order), receipt.amount, receipt.currency.name, protection.encrypt(receipt.receiver),
            db.timestamp(receipt.createdAt), db.timestamp(receipt.acknowledgedAt), db.timestamp(now), disposition) == 1

    fun receiptOwner(hash: String): UUID? = jdbc.query(
        "SELECT order_id FROM payment_receipt WHERE transaction_hash = ?",
        RowMapper { row, _ -> UUID.fromString(row.getString("order_id")) }, hash
    ).singleOrNull()

    fun receiptForOrder(order: UUID): BakongReceipt? = jdbc.query("""
        SELECT transaction_hash,amount,currency,recipient,provider_created_at,provider_acknowledged_at
        FROM payment_receipt WHERE order_id = ? AND disposition = 'ACCEPTED'
    """.trimIndent(), RowMapper { row, _ -> row.receipt() }, db.uuid(order)).singleOrNull()

    fun observed(order: UUID, hash: String): Boolean = jdbc.queryForObject(
        "SELECT EXISTS (SELECT 1 FROM payment_review WHERE order_id = ? AND transaction_hash = ?)",
        Boolean::class.java, db.uuid(order), hash
    ) == true

    fun reviewForUpdate(id: UUID): PaymentReview? =
        jdbc.query("SELECT * FROM payment_review WHERE id = ?${db.lock}", reviewMapper, db.uuid(id)).singleOrNull()

    fun review(id: UUID): PaymentReview? = jdbc.query("SELECT * FROM payment_review WHERE id = ?", reviewMapper, db.uuid(id)).singleOrNull()

    fun reviews(limit: Int): List<PaymentReview> = jdbc.query(
        "SELECT * FROM payment_review WHERE resolved_at IS NULL ORDER BY observed_at,id LIMIT ?", reviewMapper, limit
    )

    fun openReview(order: UUID, reason: String, receipt: BakongReceipt?, now: Instant) {
        if (receipt != null) {
            val updated = jdbc.update("""
                UPDATE payment_review SET reason = ?, transaction_hash = ?, amount = ?, currency = ?, recipient = ?,
                    provider_created_at = ?, provider_acknowledged_at = ?, observed_at = ?
                WHERE order_id = ? AND transaction_hash IS NULL AND resolved_at IS NULL
            """.trimIndent(), reason, receipt.hash, receipt.amount, receipt.currency.name, protection.encrypt(receipt.receiver),
                db.timestamp(receipt.createdAt), db.timestamp(receipt.acknowledgedAt), db.timestamp(now), db.uuid(order))
            if (updated != 0) return
        }
        jdbc.update("""
            INSERT INTO payment_review(id,order_id,reason,transaction_hash,amount,currency,recipient,provider_created_at,
                provider_acknowledged_at,observed_at)
            VALUES (?,?,?,?,?,?,?,?,?,?) ON CONFLICT DO NOTHING
        """.trimIndent(), db.uuid(UUID.randomUUID()), db.uuid(order), reason, receipt?.hash, receipt?.amount,
            receipt?.currency?.name, receipt?.receiver?.let(protection::encrypt),
            db.timestamp(receipt?.createdAt), db.timestamp(receipt?.acknowledgedAt), db.timestamp(now))
    }

    fun resolve(id: UUID, result: ReviewResolution, reason: String, actor: UUID, now: Instant) {
        jdbc.update("""
            UPDATE payment_review SET resolution = ?, resolution_reason = ?, operator_id = ?, resolved_at = ?
            WHERE id = ? AND resolved_at IS NULL
        """.trimIndent(), result.name, protection.encrypt(reason), db.uuid(actor), db.timestamp(now), db.uuid(id))
    }

    fun recordDefinitiveAbsence(order: UUID) {
        jdbc.update("""
            UPDATE payment_review SET reason = 'NO_PAYMENT_CONFIRMED'
            WHERE order_id = ? AND transaction_hash IS NULL AND resolved_at IS NULL
        """.trimIndent(), db.uuid(order))
    }

    private val attemptMapper = RowMapper { row, _ ->
        PaymentAttempt(row.uuid("order_id"), protection.decrypt(row.getString("qr_payload")), row.getString("md5"),
            protection.decrypt(row.getString("expected_account")),
            checkNotNull(row.time("issued_at")), checkNotNull(row.time("reconcile_until")), row.getInt("poll_count"),
            row.getString("lease_id")?.let(UUID::fromString))
    }

    private val reviewMapper = RowMapper { row, _ ->
        PaymentReview(row.uuid("id"), row.uuid("order_id"), row.getString("reason"), row.receipt(),
            checkNotNull(row.time("observed_at")), row.time("resolved_at"),
            row.getString("resolution")?.let(ReviewResolution::valueOf))
    }

    private fun ResultSet.receipt(): BakongReceipt? = getString("transaction_hash")?.let {
        BakongReceipt(it, getBigDecimal("amount"), Currency.valueOf(getString("currency")), protection.decrypt(getString("recipient")),
            time("provider_created_at"), time("provider_acknowledged_at"))
    }
    private fun ResultSet.uuid(column: String) = UUID.fromString(getString(column))
    private fun ResultSet.time(column: String) = db.instant(this, column)
}
