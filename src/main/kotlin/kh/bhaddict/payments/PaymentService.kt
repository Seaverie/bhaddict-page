package kh.bhaddict.payments

import kh.bhaddict.common.ApiFailure
import kh.bhaddict.inventory.InventoryService
import kh.bhaddict.orders.*
import kh.bhaddict.promotions.PromotionService
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionTemplate
import java.math.BigDecimal
import java.time.Clock
import java.time.Instant
import java.util.UUID

data class PaymentView(
    val method: PaymentMethod, val state: PaymentState, val amount: BigDecimal, val currency: Currency,
    val qr: String?, val expiresAt: Instant?
)

@Service
class PaymentService(
    private val payments: PaymentRepository, private val orderRows: OrderRepository, private val orders: OrderService,
    private val lines: OrderItemRepository, private val inventory: InventoryService, private val promotions: PromotionService,
    private val ledger: OrderLedger, private val provider: PaymentProvider, private val settings: BakongSettings,
    private val clock: Clock, private val budget: BakongBudget, manager: PlatformTransactionManager
) {
    private val tx = TransactionTemplate(manager)

    @Transactional(readOnly = true)
    fun view(id: UUID, account: UUID?, guest: String?): PaymentView {
        val order = orderRows.findById(id).orElseThrow { missing() }
        orders.checkOwnership(order, account, guest)
        return paymentView(order, payments.byOrder(id))
    }

    private fun paymentView(order: StoreOrder, attempt: PaymentAttempt?): PaymentView {
        return PaymentView(order.paymentMethod, order.paymentState, order.payable, order.currency,
            attempt?.qr?.takeIf { order.status == OrderStatus.AWAITING_PAYMENT && order.customerCancelledAt == null &&
                order.paymentExpiresAt?.isAfter(clock.instant()) == true }, order.paymentExpiresAt)
    }

    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
    fun renew(id: UUID, account: UUID?, guest: String?): PaymentView {
        val lease = UUID.randomUUID()
        val initial = checkNotNull(tx.execute {
            val order = orders.lock(id)
            orders.checkOwnership(order, account, guest)
            val attempt = payments.locked(id) ?: throw missing()
            requireRenewable(order)
            val now = clock.instant()
            if (checkNotNull(order.paymentExpiresAt).isAfter(now)) return@execute attempt to paymentView(order, attempt)
            if (!payments.leaseForRenewal(id, lease, now)) throw ApiFailure(
                HttpStatus.CONFLICT, "PAYMENT_CHECK_PENDING", "Try renewal again after the current payment check."
            )
            attempt to null
        })
        initial.second?.let { return it }
        val started = clock.instant()
        try {
            budget.deferIfBlocked()?.let { throw BakongQuotaExceeded(it) }
            val result = provider.verifyBatch(listOf(initial.first.md5))[initial.first.md5] ?: PaymentCheck.Unavailable
            if (result == PaymentCheck.Unavailable) throw ApiFailure(
                HttpStatus.SERVICE_UNAVAILABLE, "PAYMENT_CHECK_UNAVAILABLE", "The previous QR could not be verified."
            )
            return checkNotNull(tx.execute {
                val order = orders.lock(id)
                val attempt = payments.locked(id)?.takeIf { it.lease == lease } ?: throw conflict()
                requireRenewable(order)
                val now = clock.instant()
                if (result is PaymentCheck.Found) {
                    if (order.status == OrderStatus.EXPIRED) {
                        openReview(order, "LATE_FUNDS", result.receipt, now)
                    } else {
                        apply(order, attempt, result, now, started)
                    }
                    payments.reschedule(attempt, null)
                    return@execute paymentView(order, attempt)
                }
                val oldExpiry = checkNotNull(order.paymentExpiresAt)
                val expiresAt = now.truncatedTo(java.time.temporal.ChronoUnit.MILLIS).plusSeconds(600)
                val quantities = lines.findByOrderIdOrderBySku(id).groupingBy { it.variantId }.fold(0) { count, line ->
                    count + line.quantity
                }
                promotions.rehold(id)
                order.stockHoldId = inventory.renewHold(order.stockHoldId, quantities, expiresAt)
                val qr = provider.issue(QrRequest(order.number, order.payable, order.currency, expiresAt))
                payments.replace(attempt, qr, oldExpiry, expiresAt, now)
                order.paymentState = PaymentState.PENDING
                order.paymentExpiresAt = expiresAt
                ledger.status(order, OrderStatus.AWAITING_PAYMENT, "KHQR renewed", account, now)
                paymentView(order, payments.byOrder(id))
            })
        } catch (_: BakongQuotaExceeded) {
            throw ApiFailure(HttpStatus.SERVICE_UNAVAILABLE, "BAKONG_BUDGET_EXHAUSTED", "Payment verification has reached its daily limit.")
        } finally {
            tx.executeWithoutResult { payments.releaseRenewal(id, lease) }
        }
    }

    private fun requireRenewable(order: StoreOrder) {
        if (order.paymentMethod != PaymentMethod.KHQR || order.customerCancelledAt != null ||
            !(order.status == OrderStatus.AWAITING_PAYMENT && order.paymentState in setOf(PaymentState.PENDING, PaymentState.FINAL_CHECK) ||
                order.status == OrderStatus.EXPIRED && order.paymentState == PaymentState.EXPIRED)) {
            throw ApiFailure(HttpStatus.CONFLICT, "PAYMENT_NOT_RENEWABLE", "Only an unpaid, uncancelled KHQR order can renew.")
        }
    }

    internal fun pollBatch(limit: Int = 50): Boolean {
        val started = clock.instant()
        val claimed = tx.execute { payments.claim(started, UUID.randomUUID(), minOf(limit, provider.maxBatchSize)) }.orEmpty()
        if (claimed.isEmpty()) return false
        val results = try {
            budget.deferIfBlocked()?.let { throw BakongQuotaExceeded(it) }
            provider.verifyBatch(claimed.map { it.md5 })
        } catch (quota: BakongQuotaExceeded) {
            finishBatch(claimed) { order, attempt ->
                quota.retryAt.takeIf {
                    order.status == OrderStatus.AWAITING_PAYMENT || !it.isAfter(attempt.reconcileUntil)
                }
            }
            return false
        }
        val now = clock.instant()
        finishBatch(claimed) { order, attempt ->
            val next = apply(order, attempt, results[attempt.md5] ?: PaymentCheck.Unavailable, now, started)
            next?.takeIf { order.status == OrderStatus.AWAITING_PAYMENT || !it.isAfter(attempt.reconcileUntil) }
        }
        return true
    }

    private fun finishBatch(claimed: List<PaymentAttempt>, next: (StoreOrder, PaymentAttempt) -> Instant?) {
        for (claim in claimed) tx.executeWithoutResult {
            val order = orders.lock(claim.orderId)
            val attempt = payments.locked(order.id) ?: return@executeWithoutResult
            if (attempt.lease == claim.lease) payments.reschedule(attempt, next(order, attempt))
        }
    }

    @Transactional(readOnly = true)
    fun reviews() = payments.reviews(100)

    @Transactional
    fun reconcile(id: UUID) {
        val order = orders.lock(id)
        val attempt = payments.locked(id) ?: throw missing()
        val now = clock.instant()
        if (order.status !in CLOSED_RECONCILABLE || !now.isBefore(attempt.reconcileUntil)) throw conflict()
        payments.requestReconciliation(id, now)
    }

    @Transactional
    fun resolve(id: UUID, decision: ReviewResolution, reason: String, actor: UUID): PaymentReview {
        val initial = payments.review(id) ?: throw missing()
        val order = orders.lock(initial.orderId)
        val review = payments.reviewForUpdate(id) ?: throw missing()
        if (review.resolvedAt != null) {
            if (review.resolution == decision) return review
            throw conflict()
        }
        if (order.status != OrderStatus.REVIEW_REQUIRED) throw conflict()
        val attempt = payments.locked(order.id) ?: throw missing()
        val receipt = review.receipt
        val now = clock.instant()
        when (decision) {
            ReviewResolution.CONFIRM -> {
                if (order.customerCancelledAt != null || receipt == null || !matches(order, attempt, receipt)) throw conflict()
                promotions.reinstate(order.id)
                val hold = UUID.randomUUID()
                inventory.reserve(hold, lines.findByOrderIdOrderBySku(order.id).associate { it.variantId to it.quantity }, now.plusSeconds(60))
                if (!payments.claimReceipt(order.id, receipt, now, "ACCEPTED")) throw conflict()
                order.stockHoldId = hold
                confirm(order, now, actor, reason, manual = true)
            }
            ReviewResolution.REFUND -> {
                if (receipt == null || !sameReceiver(attempt.account, receipt.receiver) ||
                    !payments.claimReceipt(order.id, receipt, now, "REFUND")
                ) throw conflict()
                order.paymentState = PaymentState.REFUND_PENDING
                ledger.requestRefund(order, reason, now)
                ledger.status(order, OrderStatus.CANCELLED, reason, actor, now)
            }
            ReviewResolution.REJECT -> {
                if (receipt == null && review.reason != "NO_PAYMENT_CONFIRMED") throw conflict()
                if (receipt != null && sameReceiver(attempt.account, receipt.receiver) && payments.receiptOwner(receipt.hash) == null) {
                    throw conflict()
                }
                order.paymentState = PaymentState.REJECTED
                ledger.status(order, OrderStatus.REJECTED, reason, actor, now)
            }
        }
        payments.resolve(id, decision, reason, actor, now)
        return review.copy(resolvedAt = now, resolution = decision)
    }

    private fun apply(order: StoreOrder, attempt: PaymentAttempt, result: PaymentCheck, now: Instant, started: Instant): Instant? {
        val expiry = checkNotNull(order.paymentExpiresAt)
        if (order.status != OrderStatus.AWAITING_PAYMENT) {
            if (now.isAfter(attempt.reconcileUntil)) return null
            if (order.status == OrderStatus.REVIEW_REQUIRED && result == PaymentCheck.NoPayment) {
                payments.recordDefinitiveAbsence(order.id)
            }
            if (order.status in CLOSED_RECONCILABLE && result is PaymentCheck.Found &&
                !payments.observed(order.id, result.receipt.hash) && payments.receiptOwner(result.receipt.hash) != order.id
            ) {
                openReview(order, "LATE_FUNDS", result.receipt, now)
            }
            return null
        }
        val cancelling = order.customerCancelledAt?.let { !started.isBefore(it) } == true
        val deadlineReached = !started.isBefore(expiry)
        when (result) {
            is PaymentCheck.Found -> {
                val receipt = result.receipt
                val eligible = order.customerCancelledAt == null && matches(order, attempt, receipt) &&
                    cutoffEligible(attempt, receipt, expiry, now)
                if (eligible && payments.claimReceipt(order.id, receipt, now, "ACCEPTED")) {
                    confirm(order, now, null, "Bakong confirmed matching funds", manual = false)
                    return null
                }
                val reason = when {
                    order.customerCancelledAt != null -> "CUSTOMER_CANCELLED"
                    !matches(order, attempt, receipt) -> "PAYMENT_MISMATCH"
                    !eligible -> "TIMING_REVIEW"
                    else -> "DUPLICATE_TRANSACTION"
                }
                openReview(order, reason, receipt, now)
                return null
            }
            PaymentCheck.NoPayment -> if (deadlineReached || cancelling) {
                promotions.release(order.id)
                inventory.release(order.stockHoldId)
                order.paymentState = if (cancelling) PaymentState.CANCELLED else PaymentState.EXPIRED
                ledger.status(order, if (cancelling) OrderStatus.CANCELLED else OrderStatus.EXPIRED,
                    if (cancelling) "Bakong final check cleared cancellation" else "Bakong final check found no payment", null, now)
                return null
            }
            PaymentCheck.Unavailable -> if (deadlineReached || cancelling) {
                order.paymentState = PaymentState.FINAL_CHECK
                val grace = minOf(expiry, order.customerCancelledAt ?: expiry).plusSeconds(1800)
                if (!now.isBefore(grace)) {
                    openReview(order, "PROVIDER_UNAVAILABLE", null, now)
                    return null
                }
                return minOf(grace, retry(now, attempt.attempts))
            }
        }
        return minOf(maxOf(expiry, now.plusSeconds(30)), retry(now, attempt.attempts))
    }

    private fun cutoffEligible(attempt: PaymentAttempt, receipt: BakongReceipt, expiry: Instant, now: Instant): Boolean {
        if (!settings.autoConfirmLate) return now.isBefore(expiry)
        val tolerance = settings.clockTolerance
        val created = receipt.createdAt
        val acknowledged = receipt.acknowledgedAt
        if (created == null || acknowledged == null) return now.isBefore(expiry)
        return !created.isBefore(attempt.issuedAt.minus(tolerance)) && created.isBefore(expiry.plus(tolerance)) &&
            !acknowledged.isBefore(created.minus(tolerance)) && !acknowledged.isAfter(now.plus(tolerance))
    }

    private fun openReview(order: StoreOrder, reason: String, receipt: BakongReceipt?, now: Instant) {
        if (order.status == OrderStatus.AWAITING_PAYMENT) {
            promotions.release(order.id)
            inventory.release(order.stockHoldId)
        }
        if (order.status != OrderStatus.REVIEW_REQUIRED) {
            order.paymentState = PaymentState.REVIEW_REQUIRED
            ledger.status(order, OrderStatus.REVIEW_REQUIRED, reason, null, now)
        }
        payments.openReview(order.id, reason, receipt, now)
    }

    private fun confirm(order: StoreOrder, now: Instant, actor: UUID?, reason: String, manual: Boolean) {
        if (order.customerCancelledAt != null) throw conflict()
        if (!manual) promotions.consume(order.id)
        inventory.commit(order.stockHoldId)
        order.paymentState = PaymentState.PAID
        ledger.allocateInvoice(order, now)
        ledger.status(order, OrderStatus.CONFIRMED, reason, actor, now)
    }

    private fun matches(order: StoreOrder, attempt: PaymentAttempt, receipt: BakongReceipt) =
        receipt.amount.compareTo(order.payable) == 0 && receipt.currency == order.currency && sameReceiver(attempt.account, receipt.receiver)

    private fun sameReceiver(expected: String, actual: String) = expected == actual
    private fun retry(now: Instant, attempts: Int) = now.plusSeconds(30L shl attempts.coerceIn(0, 2))
    private fun missing() = ApiFailure(HttpStatus.NOT_FOUND, "PAYMENT_NOT_FOUND", "The payment or review case was not found.")
    private fun conflict() = ApiFailure(HttpStatus.CONFLICT, "PAYMENT_REVIEW_CONFLICT", "The payment evidence or order state prevents this action.")

    private companion object {
        val CLOSED_RECONCILABLE = setOf(OrderStatus.EXPIRED, OrderStatus.CANCELLED, OrderStatus.REJECTED, OrderStatus.REVIEW_REQUIRED)
    }
}
