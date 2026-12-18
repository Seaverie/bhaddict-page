package kh.bhaddict.orders

import jakarta.persistence.*
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Query
import java.math.BigDecimal
import java.time.Instant
import java.util.UUID

enum class OrderStatus { AWAITING_PAYMENT, CONFIRMED, PREPARING, SHIPPED, OUT_FOR_DELIVERY, DELIVERED, DELIVERY_FAILED, RETURN_TO_SENDER, CANCELLED, EXPIRED, REVIEW_REQUIRED, REJECTED }
enum class PaymentMethod { KHQR, COD }
enum class PaymentState { PENDING, FINAL_CHECK, COD_DUE, COD_UNCOLLECTED, PAID, EXPIRED, CANCELLED, REVIEW_REQUIRED, REJECTED, REFUND_PENDING, PARTIALLY_REFUNDED, REFUNDED }
enum class Currency { USD, KHR }
enum class DeliveryZone { PHNOM_PENH, PROVINCES }

@Entity
@Table(name = "store_order")
class StoreOrder(
    @Id var id: UUID,
    var number: String,
    var accountId: UUID?,
    @Column(updatable = false) var guestAccessHash: String?,
    var checkoutScope: String,
    var idempotencyKey: String,
    var requestHash: String,
    @Enumerated(EnumType.STRING) var status: OrderStatus,
    @Enumerated(EnumType.STRING) var paymentMethod: PaymentMethod,
    @Enumerated(EnumType.STRING) var paymentState: PaymentState,
    @Enumerated(EnumType.STRING) var currency: Currency,
    var exchangeRateId: Long,
    @Column(precision = 12, scale = 4) var khrPerUsd: BigDecimal,
    @Column(precision = 12, scale = 2) var subtotalUsd: BigDecimal,
    @Column(precision = 12, scale = 2) var discountUsd: BigDecimal,
    @Column(precision = 12, scale = 2) var deliveryUsd: BigDecimal,
    @Column(precision = 12, scale = 2) var totalUsd: BigDecimal,
    @Column(precision = 16, scale = 2) var payable: BigDecimal,
    @Column(precision = 18, scale = 6) var roundingAdjustment: BigDecimal,
    @jakarta.persistence.Convert(converter = kh.bhaddict.common.PersonalDataConverter::class)
    @Column(columnDefinition = "text") var shippingAddress: String,
    var stockHoldId: UUID,
    var createdAt: Instant,
    var paymentExpiresAt: Instant?,
    var customerCancelledAt: Instant? = null,
    var invoiceNumber: String? = null,
    var invoiceIssuedAt: Instant? = null,
    var checkoutPhoneLookup: String? = null,
    var checkoutIpLookup: String? = null
)

@Entity
@Table(name = "order_item")
class OrderItem(
    @Id var id: UUID, var orderId: UUID, var variantId: UUID, var sku: String,
    var nameEn: String, var nameKm: String, var quantity: Int, @Column(precision = 12, scale = 2) var unitUsd: BigDecimal
)

interface OrderRepository : JpaRepository<StoreOrder, UUID>, org.springframework.data.jpa.repository.JpaSpecificationExecutor<StoreOrder> {
    fun findByCheckoutScopeAndIdempotencyKey(scope: String, key: String): StoreOrder?
    fun findByAccountId(accountId: UUID, page: Pageable): Page<StoreOrder>

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from StoreOrder o where o.id = :id")
    fun lockById(id: UUID): StoreOrder?
}

interface OrderItemRepository : JpaRepository<OrderItem, UUID> {
    fun findByOrderIdOrderBySku(orderId: UUID): List<OrderItem>
}
