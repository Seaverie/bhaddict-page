package kh.bhaddict.shipping

import kh.bhaddict.common.DatabaseSql
import jakarta.persistence.*
import jakarta.validation.Valid
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Positive
import jakarta.validation.constraints.Size
import kh.bhaddict.common.ApiFailure
import kh.bhaddict.inventory.InventoryService
import kh.bhaddict.orders.*
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.core.RowMapper
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.math.RoundingMode
import java.time.Clock
import java.time.Instant
import java.util.UUID

enum class ShipmentStatus { SHIPPED, OUT_FOR_DELIVERY, DELIVERED, DELIVERY_FAILED, RETURN_TO_SENDER }
enum class ReturnCause { CUSTOMER_REFUSED, CUSTOMER_UNREACHABLE, SHOP_FAULT, CARRIER_FAULT }
enum class ParcelCondition { SELLABLE, DAMAGED, MISSING }

@Entity
class Shipment(
    @Id var id: UUID, var orderId: UUID, var carrier: String,
    @jakarta.persistence.Convert(converter = kh.bhaddict.common.PersonalDataConverter::class) var trackingNumber: String,
    @Enumerated(EnumType.STRING) var status: ShipmentStatus, var createdAt: Instant,
    @Enumerated(EnumType.STRING) var returnCause: ReturnCause? = null,
    var deliveredAt: Instant? = null
)

interface ShipmentRepository : JpaRepository<Shipment, UUID> {
    fun findByOrderId(orderId: UUID): Shipment?
    @Query("select s.orderId from Shipment s where s.id = :id")
    fun orderForShipment(id: UUID): UUID?
}

data class ShipOrder(
    @field:NotBlank @field:Size(max = 100) val carrier: String,
    @field:NotBlank @field:Size(max = 100) val trackingNumber: String
)
data class ShipmentChange(
    val status: ShipmentStatus, @field:NotBlank @field:Size(max = 250) val detail: String, val returnCause: ReturnCause? = null
)
data class ShipmentEvent(val status: ShipmentStatus, val detail: String, val createdAt: Instant)
data class ShipmentView(
    val id: UUID, val orderId: UUID, val carrier: String, val trackingNumber: String, val status: ShipmentStatus,
    val returnCause: ReturnCause?, val deliveredAt: Instant?, val events: List<ShipmentEvent>
)
data class CashCollection(@field:NotBlank @field:Size(max = 100) val reference: String)
data class ParcelLine(val orderItemId: UUID, @field:Positive val quantity: Int, val condition: ParcelCondition)
data class ParcelInspection(@field:Valid @field:Size(min = 1, max = 100) val items: List<ParcelLine>)
data class InspectionResult(val id: UUID, val items: List<ParcelLine>)

@Service
class ShippingService(
    private val orders: OrderService, private val orderRepository: OrderRepository, private val orderItems: OrderItemRepository,
    private val shipments: ShipmentRepository, private val ledger: OrderLedger,
    private val inventory: InventoryService, private val jdbc: JdbcTemplate, private val db: DatabaseSql, private val clock: Clock,
    private val protection: kh.bhaddict.common.DataProtection
) {
    @Transactional(readOnly = true)
    fun details(id: UUID): ShipmentView = view(shipments.findById(id).orElseThrow { missing() })

    @Transactional
    fun updateTracking(id: UUID, input: ShipOrder): ShipmentView {
        val (_, shipment) = locked(id)
        if (shipment.status == ShipmentStatus.DELIVERED || shipment.status == ShipmentStatus.RETURN_TO_SENDER) throw conflict()
        shipment.carrier = input.carrier.trim()
        shipment.trackingNumber = input.trackingNumber.trim()
        try {
            shipments.flush()
        } catch (_: DataIntegrityViolationException) {
            throw ApiFailure(HttpStatus.CONFLICT, "TRACKING_IN_USE", "This tracking number is already in use for the carrier.")
        }
        return view(shipment)
    }
    @Transactional
    fun ship(orderId: UUID, input: ShipOrder, actor: UUID): ShipmentView {
        val order = orders.lock(orderId)
        val existing = shipments.findByOrderId(orderId)
        if (existing != null && existing.carrier == input.carrier && existing.trackingNumber == input.trackingNumber) return view(existing)
        if (order.status != OrderStatus.PREPARING || existing != null || order.customerCancelledAt != null) throw conflict()
        val now = clock.instant()
        val shipment = Shipment(UUID.randomUUID(), orderId, input.carrier.trim(), input.trackingNumber.trim(), ShipmentStatus.SHIPPED, now)
        try {
            shipments.saveAndFlush(shipment)
        } catch (_: DataIntegrityViolationException) {
            throw ApiFailure(HttpStatus.CONFLICT, "TRACKING_IN_USE", "This tracking number is already in use for the carrier.")
        }
        record(order, shipment, "Handed to carrier", actor, now)
        return view(shipment)
    }

    @Transactional
    fun change(id: UUID, input: ShipmentChange, actor: UUID): ShipmentView {
        val (order, shipment) = locked(id)
        if (shipment.status == input.status && shipment.returnCause == input.returnCause) return view(shipment)
        val allowed = when (shipment.status) {
            ShipmentStatus.SHIPPED -> setOf(ShipmentStatus.OUT_FOR_DELIVERY)
            ShipmentStatus.OUT_FOR_DELIVERY -> setOf(ShipmentStatus.DELIVERED, ShipmentStatus.DELIVERY_FAILED)
            ShipmentStatus.DELIVERY_FAILED -> setOf(ShipmentStatus.OUT_FOR_DELIVERY, ShipmentStatus.RETURN_TO_SENDER)
            ShipmentStatus.DELIVERED, ShipmentStatus.RETURN_TO_SENDER -> emptySet()
        }
        if (input.status !in allowed || (input.status == ShipmentStatus.RETURN_TO_SENDER) != (input.returnCause != null)) throw conflict()
        val now = clock.instant()
        shipment.status = input.status
        shipment.returnCause = input.returnCause
        if (input.status == ShipmentStatus.DELIVERED) shipment.deliveredAt = now
        if (input.status == ShipmentStatus.RETURN_TO_SENDER) {
            if (order.paymentState == PaymentState.COD_DUE) order.paymentState = PaymentState.COD_UNCOLLECTED
            if (order.paymentState == PaymentState.PAID) {
                val cause = checkNotNull(input.returnCause)
                val includesDelivery = cause == ReturnCause.SHOP_FAULT || cause == ReturnCause.CARRIER_FAULT
                val merchandise = order.subtotalUsd.subtract(order.discountUsd)
                val maximum = when {
                    includesDelivery -> order.payable
                    order.currency == Currency.USD -> merchandise
                    else -> merchandise.multiply(order.khrPerUsd).setScale(-2, RoundingMode.HALF_UP).setScale(2)
                }
                if (maximum.signum() > 0) ledger.requestRefund(order, "Return to sender: ${cause.name}", now, maximum)
            }
        }
        record(order, shipment, input.detail.trim(), actor, now)
        return view(shipment)
    }

    @Transactional
    fun collect(orderId: UUID, reference: String, actor: UUID): OrderResponse {
        val order = orders.lock(orderId)
        val saved = jdbc.query("SELECT reference FROM cod_collection WHERE order_id = ?", RowMapper { row, _ -> row.getString(1) }, db.uuid(orderId)).singleOrNull()
        if (saved == reference) return orders.response(order)
        if (saved != null || order.paymentMethod != PaymentMethod.COD || order.paymentState != PaymentState.COD_DUE ||
            order.status !in setOf(OrderStatus.OUT_FOR_DELIVERY, OrderStatus.DELIVERED, OrderStatus.DELIVERY_FAILED)) throw conflict()
        val now = clock.instant()
        val added = jdbc.update("""
            INSERT INTO cod_collection(order_id,reference,amount,currency,actor_id,collected_at) VALUES (?,?,?,?,?,?)
            ON CONFLICT DO NOTHING
        """.trimIndent(), db.uuid(order.id), reference, order.payable, order.currency.name, db.uuid(actor), db.timestamp(now))
        if (added == 0) throw conflict()
        order.paymentState = PaymentState.PAID
        ledger.status(order, order.status, "Staff recorded COD collection", actor, now)
        return orders.response(order)
    }

    @Transactional
    fun inspect(id: UUID, key: String, input: ParcelInspection, actor: UUID): InspectionResult {
        val (order, shipment) = locked(id)
        if (shipment.status != ShipmentStatus.RETURN_TO_SENDER || key.isBlank() || key.length > 100) throw conflict()
        val lines = input.items.sortedWith(compareBy(ParcelLine::orderItemId, ParcelLine::condition))
        if (lines.isEmpty() || lines.any { it.quantity <= 0 } || lines.distinctBy { it.orderItemId to it.condition }.size != lines.size) {
            throw conflict()
        }
        val replay = jdbc.query("SELECT id FROM parcel_inspection WHERE shipment_id = ? AND request_key = ?",
            RowMapper { row, _ -> UUID.fromString(row.getString(1)) }, db.uuid(id), key).singleOrNull()
        if (replay != null) {
            val prior = jdbc.query("SELECT order_item_id,quantity,condition FROM parcel_inspection_item WHERE inspection_id = ?",
                RowMapper { row, _ -> ParcelLine(UUID.fromString(row.getString(1)), row.getInt(2), ParcelCondition.valueOf(row.getString(3))) }, db.uuid(replay))
            if (prior.toSet() != lines.toSet()) throw conflict()
            return InspectionResult(replay, lines)
        }
        val ordered = orderItems.findByOrderIdOrderBySku(order.id).associateBy { it.id }
        for ((itemId, group) in lines.groupBy { it.orderItemId }) {
            val item = ordered[itemId] ?: throw conflict()
            val inspected = jdbc.queryForObject("""
                SELECT coalesce(sum(i.quantity),0) FROM parcel_inspection_item i JOIN parcel_inspection p ON p.id = i.inspection_id
                WHERE p.shipment_id = ? AND i.order_item_id = ?
            """.trimIndent(), Long::class.java, db.uuid(id), db.uuid(itemId)) ?: 0
            if (inspected + group.sumOf { it.quantity.toLong() } > item.quantity) throw conflict()
        }

        val inspection = UUID.randomUUID()
        jdbc.update("INSERT INTO parcel_inspection(id,shipment_id,request_key,actor_id,created_at) VALUES (?,?,?,?,?)",
            db.uuid(inspection), db.uuid(id), key, db.uuid(actor), db.timestamp(clock.instant()))
        for (line in lines.sortedBy { ordered.getValue(it.orderItemId).variantId }) {
            jdbc.update("INSERT INTO parcel_inspection_item(inspection_id,order_item_id,quantity,condition) VALUES (?,?,?,?)",
                db.uuid(inspection), db.uuid(line.orderItemId), line.quantity, line.condition.name)
            if (line.condition == ParcelCondition.SELLABLE) {
                inventory.restockInspected(ordered.getValue(line.orderItemId).variantId, line.quantity, actor, "Parcel inspection $inspection")
            }
        }
        return InspectionResult(inspection, lines)
    }

    @Transactional(readOnly = true)
    fun tracking(orderId: UUID, account: UUID?, guest: String?): ShipmentView {
        val order = orderRepository.findById(orderId).orElseThrow { missing() }
        orders.checkOwnership(order, account, guest)
        return view(shipments.findByOrderId(orderId) ?: throw missing())
    }

    private fun locked(id: UUID): Pair<StoreOrder, Shipment> {
        val orderId = shipments.orderForShipment(id) ?: throw missing()
        val order = orders.lock(orderId)
        val shipment = shipments.findById(id).orElseThrow { missing() }
        return order to shipment
    }

    private fun record(order: StoreOrder, shipment: Shipment, detail: String, actor: UUID, now: Instant) {
        if (order.status != OrderStatus.CANCELLED) {
            ledger.status(order, OrderStatus.valueOf(shipment.status.name), detail, actor, now)
        }
        jdbc.update("INSERT INTO shipment_event(shipment_id,status,detail,actor_id,created_at) VALUES (?,?,?,?,?)",
            db.uuid(shipment.id), shipment.status.name, protection.encrypt(detail), db.uuid(actor), db.timestamp(now))
    }

    private fun view(shipment: Shipment): ShipmentView {
        val history = jdbc.query("SELECT status,detail,created_at FROM shipment_event WHERE shipment_id = ? ORDER BY id",
            RowMapper { row, _ -> ShipmentEvent(ShipmentStatus.valueOf(row.getString(1)), protection.decrypt(row.getString(2)),
                checkNotNull(db.instant(row, "created_at"))) }, db.uuid(shipment.id))
        return ShipmentView(shipment.id, shipment.orderId, shipment.carrier, shipment.trackingNumber, shipment.status,
            shipment.returnCause, shipment.deliveredAt, history)
    }

    private fun missing() = ApiFailure(HttpStatus.NOT_FOUND, "SHIPMENT_NOT_FOUND", "The shipment was not found.")
    private fun conflict() = ApiFailure(HttpStatus.CONFLICT, "SHIPMENT_CONFLICT", "The shipment or payment cannot make this transition.")
}
