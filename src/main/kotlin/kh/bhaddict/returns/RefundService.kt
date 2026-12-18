package kh.bhaddict.returns

import kh.bhaddict.common.ApiFailure
import kh.bhaddict.common.DatabaseSql
import kh.bhaddict.orders.*
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Clock
import java.util.UUID

@Service
class RefundService(
    private val orders: OrderService, private val ordersItems: OrderItemRepository, private val returns: ReturnRepository,
    private val refunds: RefundRepository, private val jdbc: JdbcTemplate, private val db: DatabaseSql, private val clock: Clock,
    private val ledger: OrderLedger, private val protection: kh.bhaddict.common.DataProtection
) {
    @Transactional
    fun approve(key: String, input: RefundInput, actor: UUID): RefundView {
        if (key.isBlank() || key.length > 100 || input.amount.signum() <= 0) throw conflict()
        val order = orders.lock(input.orderId)
        val previous = refunds.findByOrderIdAndApprovalKey(order.id, key)
        if (previous != null) {
            if (previous.returnId != input.returnId || previous.amount.compareTo(input.amount) != 0 ||
                previous.reason != input.reason.trim()) throw conflict()
            return previous.view()
        }
        val received = funds(order)
        val sourceCap = cap(order, input.returnId, received)
        val amount = input.amount
        if (amount.stripTrailingZeros().scale() > if (received.currency == Currency.KHR) 0 else 2) throw conflict()
        val approved = refunds.findByOrderId(order.id)
        val alreadyApproved = total(approved)
        val sourceApproved = total(approved.filter { it.returnId == input.returnId })
        if (alreadyApproved.add(amount) > received.amount || sourceApproved.add(amount) > sourceCap) throw conflict()
        order.paymentState = PaymentState.REFUND_PENDING
        return refunds.save(Refund(UUID.randomUUID(), order.id, input.returnId, key, amount, received.currency,
            input.reason.trim(), actor, clock.instant())).view()
    }

    @Transactional
    fun settle(id: UUID, reference: String, actor: UUID): RefundView {
        val orderId = jdbc.query("SELECT order_id FROM refund WHERE id = ?",
            { row, _ -> UUID.fromString(row.getString(1)) }, db.uuid(id)).singleOrNull() ?: throw missing()
        val order = orders.lock(orderId)
        val refund = refunds.findById(id).orElseThrow { missing() }
        if (refund.settlementReference == reference) return refund.view()
        if (refund.settledAt != null || reference.isBlank()) throw conflict()
        refund.settledAt = clock.instant()
        refund.settlementReference = reference
        refund.settledBy = actor
        try {
            refunds.flush()
        } catch (_: DataIntegrityViolationException) {
            throw conflict()
        }
        val reviewed = refunds.findByOrderId(order.id)
        val settlement = total(reviewed.filter { it.settledAt != null })
        order.paymentState = when {
            reviewed.any { it.settledAt == null } -> PaymentState.REFUND_PENDING
            settlement >= funds(order).amount -> PaymentState.REFUNDED
            else -> PaymentState.PARTIALLY_REFUNDED
        }
        refund.returnId?.let { id ->
            val entry = returns.findById(id).orElseThrow { missing() }
            val fullySettled = total(reviewed.filter { it.returnId == id && it.settledAt != null }) >= cap(order, id, funds(order))
            if (fullySettled) entry.status = ReturnStatus.COMPLETED
        }
        return refund.view()
    }

    @Transactional(readOnly = true)
    fun list(page: Int): List<RefundView> {
        if (page !in 0..10000) throw ApiFailure(HttpStatus.BAD_REQUEST, "INVALID_PAGE", "Invalid page.")
        return jdbc.query("""
            WITH cancellation_cases AS (
                SELECT r.order_id, r.currency, r.reason, r.created_at,
                    ROUND(CAST(r.max_amount AS NUMERIC) - COALESCE((
                        SELECT SUM(CAST(f.amount AS NUMERIC)) FROM refund f
                        WHERE f.order_id = r.order_id
                    ), 0), 2) AS remaining
                FROM order_refund_request r
                WHERE r.currency IS NOT NULL
            )
            SELECT id, order_id, return_id, CAST(amount AS NUMERIC) AS amount, currency, reason,
                approved_at, settlement_reference, settled_at, approved_at AS sort_at, 0 AS pending
            FROM refund
            UNION ALL
            SELECT order_id, order_id, NULL, remaining, currency, reason,
                NULL, NULL, NULL, created_at, 1
            FROM cancellation_cases WHERE remaining > 0
            ORDER BY sort_at DESC, id, pending
            LIMIT 50 OFFSET ?
        """.trimIndent(), { row, _ ->
            val approvedAt = db.instant(row, "approved_at")
            val settledAt = db.instant(row, "settled_at")
            val status = when {
                approvedAt == null -> RefundCaseStatus.PENDING_APPROVAL
                settledAt != null -> RefundCaseStatus.SETTLED
                else -> RefundCaseStatus.APPROVED
            }
            RefundView(UUID.fromString(row.getString("id")), UUID.fromString(row.getString("order_id")),
                row.getString("return_id")?.let(UUID::fromString), row.getBigDecimal("amount").setScale(2),
                Currency.valueOf(row.getString("currency")), protection.decrypt(row.getString("reason")),
                approvedAt, row.getString("settlement_reference"), settledAt, status)
        }, page * 50)
    }

    private fun funds(order: StoreOrder): OrderLedger.ReceivedFunds {
        if (order.paymentState !in setOf(PaymentState.PAID, PaymentState.REFUND_PENDING, PaymentState.PARTIALLY_REFUNDED, PaymentState.REFUNDED)) {
            throw conflict()
        }
        return ledger.receivedFunds(order, includeReview = true) ?: throw conflict()
    }

    private fun cap(order: StoreOrder, returnId: UUID?, received: OrderLedger.ReceivedFunds): BigDecimal {
        if (returnId == null) {
            return jdbc.query("SELECT max_amount FROM order_refund_request WHERE order_id = ?",
                { row, _ -> row.getBigDecimal(1) ?: received.amount }, db.uuid(order.id))
                .singleOrNull()?.min(received.amount) ?: throw conflict()
        }
        val entry = returns.findById(returnId).orElseThrow { missing() }
        if (entry.orderId != order.id || entry.replacementVariantId != null ||
            entry.status !in setOf(ReturnStatus.INSPECTED, ReturnStatus.COMPLETED)) throw conflict()
        val item = ordersItems.findById(entry.orderItemId).orElseThrow { missing() }
        val line = item.unitUsd.multiply(entry.quantity.toBigDecimal())
        val merchandise = order.subtotalUsd.subtract(order.discountUsd)
        val fraction = line.multiply(merchandise).divide(order.subtotalUsd, 12, RoundingMode.HALF_UP)
        val value = if (received.currency == Currency.KHR) {
            fraction.multiply(order.khrPerUsd).setScale(-2, RoundingMode.HALF_UP)
        } else fraction.setScale(2, RoundingMode.HALF_UP)
        return value.min(received.amount)
    }

    private fun total(entries: List<Refund>) = entries.fold(BigDecimal.ZERO) { sum, refund -> sum.add(refund.amount) }
    private fun missing() = ApiFailure(HttpStatus.NOT_FOUND, "REFUND_NOT_FOUND", "The refund or return was not found.")
    private fun conflict() = ApiFailure(HttpStatus.CONFLICT, "REFUND_CONFLICT", "The refund does not match available funds or an approved return.")
}
