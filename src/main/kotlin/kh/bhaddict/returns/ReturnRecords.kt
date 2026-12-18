package kh.bhaddict.returns

import jakarta.persistence.*
import kh.bhaddict.orders.Currency
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import java.math.BigDecimal
import java.time.Instant
import java.util.UUID

@Entity
@Table(name = "merchandise_return")
class MerchandiseReturn(
    @Id var id: UUID, var orderId: UUID, var orderItemId: UUID, var quantity: Int,
    var replacementVariantId: UUID?, @Enumerated(EnumType.STRING) var status: ReturnStatus,
    @jakarta.persistence.Convert(converter = kh.bhaddict.common.PersonalDataConverter::class) var reason: String,
    @jakarta.persistence.Convert(converter = kh.bhaddict.common.PersonalDataConverter::class) var staffNote: String? = null,
    @jakarta.persistence.Convert(converter = kh.bhaddict.common.PersonalDataConverter::class) var trackingNumber: String? = null,
    var createdAt: Instant
) {
    fun view() = ReturnView(id, orderId, orderItemId, quantity, replacementVariantId, status, reason, staffNote, trackingNumber, createdAt)
}

@Entity
@Table(name = "refund")
class Refund(
    @Id var id: UUID, var orderId: UUID, var returnId: UUID?, var approvalKey: String,
    @Column(precision = 16, scale = 2) var amount: BigDecimal,
    @Enumerated(EnumType.STRING) var currency: Currency,
    @jakarta.persistence.Convert(converter = kh.bhaddict.common.PersonalDataConverter::class) var reason: String,
    var approvedBy: UUID, var approvedAt: Instant, var settlementReference: String? = null,
    var settledAt: Instant? = null, var settledBy: UUID? = null
) {
    fun view() = RefundView(id, orderId, returnId, amount, currency, reason, approvedAt, settlementReference, settledAt)
}

interface ReturnRepository : JpaRepository<MerchandiseReturn, UUID> {
    fun findByOrderIdOrderByCreatedAtAscIdAsc(order: UUID): List<MerchandiseReturn>
    fun findByOrderItemId(orderItem: UUID): List<MerchandiseReturn>
}
interface RefundRepository : JpaRepository<Refund, UUID> {
    fun findByOrderId(order: UUID): List<Refund>
    fun findByOrderIdAndApprovalKey(order: UUID, key: String): Refund?
}
