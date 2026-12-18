package kh.bhaddict.orders

import jakarta.validation.Valid
import jakarta.validation.constraints.DecimalMin
import jakarta.validation.constraints.Digits
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Pattern
import jakarta.validation.constraints.Size
import kh.bhaddict.users.AddressRequest
import kh.bhaddict.users.LocationResponse
import java.math.BigDecimal
import java.time.Instant
import java.util.UUID

data class QuoteRequest(
    val currency: Currency,
    val addressId: UUID? = null,
    @field:Valid val address: AddressRequest? = null,
    @field:Size(max = 40) val coupon: String? = null
)
data class PlaceOrderRequest(
    @field:Valid val quote: QuoteRequest,
    val paymentMethod: PaymentMethod,
    @field:Pattern(regexp = "[A-Za-z0-9_-]{43}") val phoneProof: String? = null
)
data class ShippingAddress(
    val province: LocationResponse, val district: LocationResponse, val commune: LocationResponse,
    val recipientName: String, val recipientPhone: String, val addressLine: String
)
data class OrderTotals(
    val currency: Currency, val khrPerUsd: BigDecimal, val subtotalUsd: BigDecimal, val discountUsd: BigDecimal,
    val deliveryUsd: BigDecimal, val totalUsd: BigDecimal, val payable: BigDecimal, val roundingAdjustment: BigDecimal,
    val phoneVerified: Boolean = false
)
data class OrderLine(
    val id: UUID, val variantId: UUID, val sku: String, val nameEn: String, val nameKm: String, val quantity: Int, val unitUsd: BigDecimal
) {
    val totalUsd: BigDecimal get() = unitUsd.multiply(quantity.toBigDecimal())
}
data class OrderEvent(val status: OrderStatus, val reason: String?, val createdAt: Instant)
data class OrderResponse(
    val id: UUID, val number: String, val status: OrderStatus, val paymentMethod: PaymentMethod,
    val paymentState: PaymentState, val createdAt: Instant, val paymentExpiresAt: Instant?,
    val shippingAddress: ShippingAddress?, val totals: OrderTotals, val items: List<OrderLine>, val history: List<OrderEvent>,
    val invoiceNumber: String?, val invoiceIssuedAt: Instant?, val cancellationRequested: Boolean
)
data class OrderCreated(val order: OrderResponse, val guestOrderToken: String?)
data class GuestOrderRecovery(
    @field:jakarta.validation.constraints.Pattern(regexp = "[A-Za-z0-9_-]{43}") val guestSession: String,
    @field:jakarta.validation.constraints.Pattern(regexp = "[A-Za-z0-9_-]{43}") val phoneProof: String
)
data class RecoveredGuestOrder(val guestOrderToken: String)
data class InvoiceResponse(
    val invoiceNumber: String, val issuedAt: Instant, val orderNumber: String, val storeName: String,
    val totals: OrderTotals, val recipient: ShippingAddress, val items: List<OrderLine>
)
data class OrderAction(@field:NotBlank @field:Size(max = 250) val reason: String)
data class ExchangeRateInput(@field:DecimalMin("0.0001") @field:Digits(integer = 8, fraction = 4) val khrPerUsd: BigDecimal)
data class DeliveryRateInput(@field:DecimalMin("0.01") @field:Digits(integer = 10, fraction = 2) val amountUsd: BigDecimal)
data class RateResponse(val id: Long, val khrPerUsd: BigDecimal, val createdAt: Instant)
data class DeliveryRateResponse(val zone: DeliveryZone, val amountUsd: BigDecimal)
