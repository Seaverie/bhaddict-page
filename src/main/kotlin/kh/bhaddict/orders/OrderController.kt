package kh.bhaddict.orders

import jakarta.validation.Valid
import jakarta.servlet.http.HttpServletRequest
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size
import org.springframework.http.HttpStatus
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.*
import java.security.Principal
import java.util.UUID

enum class AdminOrderTransition { PREPARING, CANCELLED }
data class TransitionOrder(
    val status: AdminOrderTransition,
    @field:NotBlank @field:Size(max = 250) val reason: String
)

@RestController
@RequestMapping("/api/v1")
class OrderController(
    private val orders: OrderService, private val ledger: OrderLedger,
    private val limiter: kh.bhaddict.common.EphemeralStore,
    private val protection: kh.bhaddict.common.DataProtection, private val phoneRisk: CheckoutPhoneRisk,
    private val phoneTrust: kh.bhaddict.auth.PhoneTrust
) {
    @PostMapping("/checkout/quote")
    fun quote(
        principal: Principal?, @RequestHeader("X-Guest-Cart", required = false) guest: String?,
        @Valid @RequestBody input: QuoteRequest, request: HttpServletRequest,
        @CookieValue(name = kh.bhaddict.auth.PhoneTrust.COOKIE, required = false) credential: String?
    ): OrderTotals {
        limit(request, "quote", input.coupon != null)
        return orders.quote(principal.account(), guest, input, credential, request.remoteAddr)
    }

    @PostMapping("/orders")
    @ResponseStatus(HttpStatus.CREATED)
    fun place(
        principal: Principal?, @RequestHeader("X-Guest-Cart", required = false) guest: String?,
        @RequestHeader("Idempotency-Key") key: String, @Valid @RequestBody input: PlaceOrderRequest,
        request: HttpServletRequest, @CookieValue(name = kh.bhaddict.auth.PhoneTrust.COOKIE, required = false) credential: String?
    ): OrderCreated {
        limit(request, "place", input.quote.coupon != null)
        return orders.place(principal.account(), guest, key, input, credential, request.remoteAddr)
    }

    private fun limit(request: HttpServletRequest, operation: String, coupon: Boolean) {
        val ip = protection.lookup("rate-limit", request.remoteAddr)
        val window = java.time.Duration.ofMinutes(1)
        if (!limiter.permit("checkout:$operation:$ip", 30, window) ||
            (coupon && !limiter.permit("checkout:coupon:$ip", 10, window))) {
            phoneRisk.ipLookup(request.remoteAddr)?.let {
                limiter.put("checkout:step-up:$it", "1", java.time.Duration.ofHours(1))
            }
            throw kh.bhaddict.common.ApiFailure(HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED", "Too many checkout requests.")
        }
    }

    @GetMapping("/orders")
    fun list(principal: Principal, @RequestParam(defaultValue = "0") page: Int) =
        orders.list(UUID.fromString(principal.name), page)

    @GetMapping("/orders/{id}")
    fun get(principal: Principal?, @RequestHeader("X-Guest-Order", required = false) guest: String?, @PathVariable id: UUID) =
        orders.get(id, principal.account(), guest)

    @GetMapping("/orders/{id}/address")
    fun deliveryAddress(principal: Principal?, @RequestHeader("X-Guest-Order", required = false) guest: String?, @PathVariable id: UUID) =
        orders.deliveryAddress(id, principal.account(), guest)

    @PostMapping("/orders/{id}/guest-recovery")
    fun recoverGuestOrder(@PathVariable id: UUID, @Valid @RequestBody input: GuestOrderRecovery, request: HttpServletRequest,
                          response: jakarta.servlet.http.HttpServletResponse): RecoveredGuestOrder {
        limit(request, "guest-recovery", false)
        return orders.recoverGuestOrder(id, input).also {
            response.addHeader("Set-Cookie", phoneTrust.cookie("", request.isSecure).toString())
        }
    }

    @GetMapping("/orders/{id}/invoice")
    fun invoice(principal: Principal?, @RequestHeader("X-Guest-Order", required = false) guest: String?, @PathVariable id: UUID) =
        orders.invoice(id, principal.account(), guest)

    @PostMapping("/orders/{id}/cancel")
    fun cancel(
        principal: Principal?, @RequestHeader("X-Guest-Order", required = false) guest: String?,
        @PathVariable id: UUID, @Valid @RequestBody input: OrderAction
    ) = orders.cancelCustomer(id, principal.account(), guest, input.reason.trim())

    @GetMapping("/admin/orders")
    fun adminOrders(@RequestParam(defaultValue = "0") page: Int, @org.springdoc.core.annotations.ParameterObject filter: AdminOrderFilter) =
        orders.adminList(page, filter)

    @GetMapping("/admin/orders/status-counts")
    fun adminStatusCounts(@org.springdoc.core.annotations.ParameterObject filter: AdminOrderFilter) = orders.adminStatusCounts(filter)

    @GetMapping("/admin/orders/{id}")
    fun adminOrder(@PathVariable id: UUID) = orders.adminGet(id)

    @PostMapping("/admin/orders/{id}/prepare")
    fun prepare(principal: Principal, @PathVariable id: UUID, @Valid @RequestBody input: OrderAction) =
        orders.beginPreparing(id, UUID.fromString(principal.name), input.reason.trim())

    @PostMapping("/admin/orders/{id}/cancel")
    @PreAuthorize("hasRole('ADMIN')")
    fun adminCancel(principal: Principal, @PathVariable id: UUID, @Valid @RequestBody input: OrderAction) =
        orders.cancelAdmin(id, UUID.fromString(principal.name), input.reason.trim())

    @PostMapping("/admin/orders/{id}/transitions")
    @PreAuthorize("hasRole('ADMIN')")
    fun transition(principal: Principal, @PathVariable id: UUID, @Valid @RequestBody input: TransitionOrder) =
        when (input.status) {
            AdminOrderTransition.PREPARING -> orders.beginPreparing(id, UUID.fromString(principal.name), input.reason.trim())
            AdminOrderTransition.CANCELLED -> orders.cancelAdmin(id, UUID.fromString(principal.name), input.reason.trim())
        }

    @GetMapping("/admin/exchange-rates")
    @PreAuthorize("hasRole('ADMIN')")
    fun rates() = ledger.rates()

    @PostMapping("/admin/exchange-rates")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('ADMIN')")
    fun changeRate(principal: Principal, @Valid @RequestBody input: ExchangeRateInput) =
        ledger.changeRate(input.khrPerUsd, UUID.fromString(principal.name))

    @GetMapping("/admin/shipping-rates")
    fun ratesByZone() = ledger.deliveries()

    @GetMapping("/admin/shipping-zones")
    fun shippingZones() = DeliveryZone.entries

    @GetMapping("/admin/shipping-zones/{zone}", "/admin/shipping-rates/{zone}")
    fun shippingZone(@PathVariable zone: DeliveryZone) = DeliveryRateResponse(zone, ledger.delivery(zone))

    @RequestMapping("/admin/shipping-rates/{zone}", method = [RequestMethod.PUT, RequestMethod.PATCH])
    @PreAuthorize("hasRole('ADMIN')")
    fun changeDelivery(@PathVariable zone: DeliveryZone, @Valid @RequestBody input: DeliveryRateInput) =
        ledger.changeDelivery(zone, input.amountUsd)

    private fun Principal?.account() = this?.name?.let(UUID::fromString)
}
