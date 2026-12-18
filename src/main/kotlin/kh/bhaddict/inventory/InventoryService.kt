package kh.bhaddict.inventory

import kh.bhaddict.common.ApiFailure
import kh.bhaddict.common.DatabaseSql
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.annotation.Propagation
import java.time.Clock
import java.time.Instant
import java.util.UUID

@Service
class InventoryService(private val repository: InventoryRepository, private val clock: Clock, private val db: DatabaseSql) {
    @Transactional
    fun adjust(variant: UUID, delta: Int, actor: UUID, reason: String): StockBalance {
        require(delta != 0 && reason.isNotBlank() && reason.length <= 250)
        val current = lock(variant)
        val updated = current.onHand.toLong() + delta
        if (updated < current.reserved || updated > Int.MAX_VALUE) throw unavailable()
        return change(current, delta, 0, null, actor, MovementKind.ADJUST, reason)
    }

    @Transactional
    fun setThreshold(variant: UUID, amount: Int): StockBalance {
        require(amount >= 0)
        val current = lock(variant)
        val updated = current.copy(lowThreshold = amount)
        repository.save(updated)
        if (current.available > current.lowThreshold && updated.available <= amount) repository.lowStock(updated, clock.instant())
        return updated
    }

    @Transactional
    fun reserve(id: UUID, quantities: Map<UUID, Int>, expiresAt: Instant) {
        val expiry = db.precision(expiresAt)
        if (quantities.isEmpty() || quantities.values.any { it <= 0 } || !expiry.isAfter(clock.instant())) {
            throw ApiFailure(HttpStatus.BAD_REQUEST, "INVALID_RESERVATION", "Provide positive quantities and a future expiration.")
        }
        if (!repository.createHold(id, expiry)) {
            val existing = requireHold(id)
            if (existing.status == HoldStatus.OPEN && existing.expiresAt == expiry && repository.quantities(id) == quantities) return
            throw conflict()
        }
        for ((variant, quantity) in quantities.toSortedMap()) {
            val balance = lock(variant)
            if (balance.available < quantity) throw unavailable()
            repository.addHoldItem(id, variant, quantity)
            change(balance, 0, quantity, id, null, MovementKind.RESERVE, "Checkout stock reservation")
        }
    }

    @Transactional
    fun commit(id: UUID) = transition(id, HoldStatus.OPEN, HoldStatus.COMMITTED, MovementKind.COMMIT)

    @Transactional
    fun renewHold(id: UUID, quantities: Map<UUID, Int>, expiresAt: Instant): UUID {
        val hold = requireHold(id)
        if (hold.status == HoldStatus.OPEN && repository.quantities(id) == quantities) {
            repository.extendHold(id, db.precision(expiresAt))
            return id
        }
        if (hold.status != HoldStatus.RELEASED) throw conflict()
        return UUID.randomUUID().also { reserve(it, quantities, expiresAt) }
    }

    @Transactional
    fun release(id: UUID) = transition(id, HoldStatus.OPEN, HoldStatus.RELEASED, MovementKind.RELEASE)

    @Transactional
    fun releaseExpired(id: UUID): Boolean {
        val hold = requireHold(id)
        if (hold.status != HoldStatus.OPEN || hold.expiresAt.isAfter(clock.instant())) return false
        transition(id, HoldStatus.OPEN, HoldStatus.RELEASED, MovementKind.RELEASE)
        return true
    }

    @Transactional
    fun restoreUnshipped(id: UUID) = transition(id, HoldStatus.COMMITTED, HoldStatus.RESTOCKED, MovementKind.RESTOCK)

    @Transactional(propagation = Propagation.MANDATORY)
    fun lockVariants(ids: Set<UUID>) {
        ids.sorted().forEach { lock(it) }
    }

    @Transactional
    fun restockInspected(variant: UUID, quantity: Int, actor: UUID, reason: String): StockBalance {
        require(quantity > 0)
        val balance = lock(variant)
        if (balance.onHand.toLong() + quantity > Int.MAX_VALUE) throw unavailable()
        return change(balance, quantity, 0, null, actor, MovementKind.RESTOCK, reason)
    }

    private fun transition(id: UUID, expected: HoldStatus, next: HoldStatus, kind: MovementKind) {
        val hold = requireHold(id)
        if (hold.status == next) return
        if (hold.status != expected) throw conflict()
        for ((variant, quantity) in repository.quantities(id).toSortedMap()) {
            val balance = lock(variant)
            val onHand = when (kind) {
                MovementKind.COMMIT -> -quantity
                MovementKind.RESTOCK -> quantity
                else -> 0
            }
            val reserved = if (kind == MovementKind.RESTOCK) 0 else -quantity
            change(balance, onHand, reserved, id, null, kind, "Stock allocation ${next.name.lowercase()}")
        }
        repository.status(id, next)
    }

    private fun change(
        current: StockBalance, onHandDelta: Int, reservedDelta: Int,
        hold: UUID?, actor: UUID?, kind: MovementKind, reason: String
    ): StockBalance {
        val now = clock.instant()
        val updated = current.copy(
            onHand = Math.addExact(current.onHand, onHandDelta),
            reserved = Math.addExact(current.reserved, reservedDelta)
        )
        repository.save(updated)
        repository.movement(updated.variantId, hold, actor, kind, onHandDelta, reservedDelta, reason, now)
        if (current.available > current.lowThreshold && updated.available <= updated.lowThreshold) repository.lowStock(updated, now)
        return updated
    }

    private fun lock(id: UUID) = repository.lock(id)
        ?: throw ApiFailure(HttpStatus.NOT_FOUND, "INVENTORY_NOT_FOUND", "The variant was not found.")

    private fun requireHold(id: UUID) = repository.lockHold(id)
        ?: throw ApiFailure(HttpStatus.NOT_FOUND, "RESERVATION_NOT_FOUND", "The stock reservation was not found.")

    private fun unavailable() = ApiFailure(HttpStatus.CONFLICT, "INSUFFICIENT_STOCK", "The requested stock is unavailable.")
    private fun conflict() = ApiFailure(HttpStatus.CONFLICT, "RESERVATION_CONFLICT", "The stock reservation cannot transition.")
}
