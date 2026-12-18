package kh.bhaddict.returns

import kh.bhaddict.catalog.ProductRepository
import kh.bhaddict.catalog.VariantRepository
import kh.bhaddict.common.ApiFailure
import kh.bhaddict.inventory.InventoryService
import kh.bhaddict.orders.*
import kh.bhaddict.shipping.ShipmentRepository
import org.springframework.data.domain.PageRequest
import org.springframework.data.domain.Sort
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.Duration
import java.util.UUID
import kh.bhaddict.common.DatabaseSql

@Service
class ReturnsService(
    private val orders: OrderService, private val orderRows: OrderRepository, private val items: OrderItemRepository,
    private val returns: ReturnRepository, private val shipments: ShipmentRepository, private val products: ProductRepository,
    private val variants: VariantRepository, private val inventory: InventoryService, private val jdbc: JdbcTemplate,
    private val db: DatabaseSql, private val clock: Clock
) {
    @Transactional
    fun request(orderId: UUID, account: UUID?, guest: String?, input: ReturnInput): ReturnView {
        val order = orders.lock(orderId)
        orders.checkOwnership(order, account, guest, sensitive = true)
        val delivered = shipments.findByOrderId(orderId)?.deliveredAt ?: throw conflict()
        val now = clock.instant()
        if (order.status != OrderStatus.DELIVERED || now.isAfter(delivered.plus(Duration.ofDays(7)))) throw conflict()
        val item = orderItem(order.id, input.orderItemId)
        val requested = returns.findByOrderItemId(item.id).filter { it.status != ReturnStatus.REJECTED }
            .sumOf { it.quantity.toLong() }
        if (input.quantity <= 0 || requested + input.quantity > item.quantity) throw conflict()
        input.replacementVariantId?.let { exchangeVariant(item.variantId, it) }
        return returns.save(MerchandiseReturn(UUID.randomUUID(), order.id, item.id, input.quantity,
            input.replacementVariantId, ReturnStatus.REQUESTED, input.reason.trim(), createdAt = now)).view()
    }

    @Transactional(readOnly = true)
    fun customerList(orderId: UUID, account: UUID?, guest: String?): List<ReturnView> {
        val order = orderRows.findById(orderId).orElseThrow { missing() }
        orders.checkOwnership(order, account, guest)
        return returns.findByOrderIdOrderByCreatedAtAscIdAsc(orderId).map { it.view() }
    }

    @Transactional(readOnly = true)
    fun customerGet(id: UUID, account: UUID?, guest: String?): ReturnView {
        val request = returns.findById(id).orElseThrow { missing() }
        val order = orderRows.findById(request.orderId).orElseThrow { missing() }
        orders.checkOwnership(order, account, guest)
        return request.view()
    }

    @Transactional(readOnly = true)
    fun staffList(page: Int): List<ReturnView> {
        if (page !in 0..10000) throw ApiFailure(HttpStatus.BAD_REQUEST, "INVALID_PAGE", "Invalid page.")
        return returns.findAll(PageRequest.of(page, 50, Sort.by(Sort.Order.desc("createdAt"), Sort.Order.asc("id"))))
            .map { it.view() }.content
    }

    @Transactional
    fun decide(id: UUID, decision: ReturnDecision, actor: UUID): ReturnView {
        val orderId = jdbc.query("SELECT order_id FROM merchandise_return WHERE id = ?", { row, _ ->
            UUID.fromString(row.getString(1))
        }, db.uuid(id)).singleOrNull() ?: throw missing()
        val order = orders.lock(orderId)
        val entry = returns.findById(id).orElseThrow { missing() }
        val next = when (decision.action) {
            ReturnAction.APPROVE -> {
                requireState(entry, ReturnStatus.REQUESTED)
                ReturnStatus.APPROVED
            }
            ReturnAction.REJECT -> {
                requireState(entry, ReturnStatus.REQUESTED)
                ReturnStatus.REJECTED
            }
            ReturnAction.INSPECT_REJECTED -> {
                requireState(entry, ReturnStatus.APPROVED)
                ReturnStatus.REJECTED
            }
            ReturnAction.INSPECT_ACCEPTED -> {
                requireState(entry, ReturnStatus.APPROVED)
                val original = orderItem(order.id, entry.orderItemId)
                val replacement = entry.replacementVariantId
                if (replacement != null) {
                    exchangeVariant(original.variantId, replacement)
                    inventory.lockVariants(setOf(original.variantId, replacement))
                    val hold = UUID.randomUUID()
                    inventory.reserve(hold, mapOf(replacement to entry.quantity), clock.instant().plusSeconds(60))
                    inventory.commit(hold)
                }
                inventory.restockInspected(original.variantId, entry.quantity, actor, "Customer return ${entry.id}")
                if (replacement == null) ReturnStatus.INSPECTED else ReturnStatus.EXCHANGE_READY
            }
            ReturnAction.DISPATCH_EXCHANGE -> {
                requireState(entry, ReturnStatus.EXCHANGE_READY)
                val tracking = decision.trackingNumber?.trim()?.takeIf(String::isNotBlank) ?: throw conflict()
                entry.trackingNumber = tracking
                ReturnStatus.COMPLETED
            }
        }
        entry.status = next
        entry.staffNote = decision.note.trim()
        return entry.view()
    }

    private fun orderItem(order: UUID, id: UUID): OrderItem =
        items.findById(id).orElseThrow { missing() }.takeIf { it.orderId == order } ?: throw missing()

    private fun exchangeVariant(originalId: UUID, replacementId: UUID) {
        val original = variants.findById(originalId).orElseThrow { conflict() }
        val replacement = variants.findById(replacementId).orElseThrow { conflict() }
        if (original.id == replacement.id || original.productId != replacement.productId || !replacement.active ||
            products.findById(replacement.productId).orElse(null)?.active != true) throw conflict()
    }

    private fun requireState(entry: MerchandiseReturn, state: ReturnStatus) {
        if (entry.status != state) throw conflict()
    }

    private fun missing() = ApiFailure(HttpStatus.NOT_FOUND, "RETURN_NOT_FOUND", "The return or order item was not found.")
    private fun conflict() = ApiFailure(HttpStatus.CONFLICT, "RETURN_CONFLICT", "The return is outside policy or cannot make this transition.")
}
