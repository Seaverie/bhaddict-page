package kh.bhaddict.orders

import kh.bhaddict.auth.AuthService
import kh.bhaddict.auth.AuthTokens
import kh.bhaddict.cart.CartLine
import kh.bhaddict.cart.CartService
import kh.bhaddict.catalog.PageResponse
import kh.bhaddict.catalog.ProductRepository
import kh.bhaddict.common.ApiFailure
import kh.bhaddict.inventory.InventoryService
import kh.bhaddict.promotions.PromotionService
import kh.bhaddict.payments.PaymentIssuer
import kh.bhaddict.users.UserService
import org.springframework.data.domain.PageRequest
import org.springframework.data.domain.Sort
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import tools.jackson.databind.ObjectMapper
import java.math.BigDecimal
import java.time.Clock
import java.time.Duration
import java.time.temporal.ChronoUnit
import java.util.UUID

@Service
class OrderService(
    private val carts: CartService, private val users: UserService, private val auth: AuthService,
    private val tokens: AuthTokens, private val inventory: InventoryService, private val promotions: PromotionService,
    private val products: ProductRepository, private val orders: OrderRepository, private val items: OrderItemRepository,
    private val ledger: OrderLedger, private val mapper: ObjectMapper, private val clock: Clock,
    private val paymentIssuer: PaymentIssuer, private val guestAccess: GuestOrderAccess,
    private val protection: kh.bhaddict.common.DataProtection, private val adminFilters: AdminOrderFilters,
    environment: org.springframework.core.env.Environment, private val phoneTrust: kh.bhaddict.auth.PhoneTrust,
    private val phoneRisk: CheckoutPhoneRisk
) {
    private val testKhqrTotal = environment.matchesProfiles("dev & !prod & !postgres") &&
        environment.getProperty("bhaddict.bakong.test-total", Boolean::class.java, false)
    @Transactional
    fun quote(account: UUID?, guestCart: String?, input: QuoteRequest, credential: String? = null, remoteIp: String? = null): OrderTotals {
        val address = address(account, input)
        val cart = cart(account, guestCart)
        val rate = ledger.rate()
        val subtotal = subtotal(cart)
        val discount = promotions.quote(input.coupon, shopperHash(account, address.recipientPhone), subtotal)
        val verified = phoneTrust.isVerified(account, address.recipientPhone, credential) &&
            !phoneRisk.requiresFreshProof(phoneTrust.lookup(address.recipientPhone), phoneRisk.ipLookup(remoteIp))
        return totals(input.currency, rate, subtotal, discount, address).copy(phoneVerified = verified)
    }

    @Transactional
    fun place(account: UUID?, guestCart: String?, key: String, input: PlaceOrderRequest,
              credential: String? = null, remoteIp: String? = null): OrderCreated {
        if (!IDEMPOTENCY_KEY.matches(key)) throw bad("INVALID_IDEMPOTENCY_KEY", "Provide a valid Idempotency-Key header.")
        val scope = tokens.hash(account?.let { "account:$it" } ?: "guest:${requireGuest(guestCart)}")
        val requestHash = tokens.hash(mapper.writeValueAsString(input))
        val cart = carts.view(account, guestCart).items
        val previous = orders.findByCheckoutScopeAndIdempotencyKey(scope, key)
        if (previous != null) {
            if (previous.requestHash != requestHash) throw conflict("IDEMPOTENCY_CONFLICT", "The key was used with a different checkout.")
            return created(previous, guestCart)
        }
        validateCart(cart)
        val address = address(account, input.quote)
        val phoneLookup = phoneTrust.lookup(address.recipientPhone)
        val ipLookup = phoneRisk.ipLookup(remoteIp)
        phoneRisk.lock(phoneLookup, ipLookup)
        val freshRequired = phoneRisk.requiresFreshProof(phoneLookup, ipLookup)
        val verified = phoneTrust.isVerified(account, address.recipientPhone, credential, lockAccount = true)
        if (account != null && !verified) throw bad("PHONE_PROOF_REQUIRED", "Verify the checkout phone number.")
        if (freshRequired || !verified) {
            val proof = input.phoneProof ?: throw bad("PHONE_PROOF_REQUIRED", "Verify the checkout phone number.")
            auth.consumeCheckoutPhoneProof(proof, account, if (account == null) requireGuest(guestCart) else null, address.recipientPhone)
        }
        val id = UUID.randomUUID()
        val now = clock.instant()
        val rate = ledger.rate()
        val subtotal = subtotal(cart)
        val discount = promotions.claim(id, input.quote.coupon, shopperHash(account, address.recipientPhone), subtotal)
        val khqr = input.paymentMethod == PaymentMethod.KHQR
        val testPayment = khqr && testKhqrTotal
        val calculated = totals(if (testPayment) Currency.USD else input.quote.currency, rate, subtotal, discount, address)
        val totals = if (testPayment) calculated.copy(payable = BigDecimal("0.01")) else calculated
        val expiry = now.plus(Duration.ofMinutes(10)).truncatedTo(ChronoUnit.MILLIS)
        inventory.reserve(id, cart.associate { it.variantId to it.quantity }, expiry)
        val order = StoreOrder(id, ledger.number(now), account,
            guestCart?.takeIf { account == null }?.let { tokens.hash(tokens.orderAccess(id, it)) },
            scope, key, requestHash, if (khqr) OrderStatus.AWAITING_PAYMENT else OrderStatus.CONFIRMED,
            input.paymentMethod, if (khqr) PaymentState.PENDING else PaymentState.COD_DUE, totals.currency,
            rate.id, rate.khrPerUsd, subtotal, totals.discountUsd, totals.deliveryUsd, totals.totalUsd, totals.payable,
            totals.roundingAdjustment, mapper.writeValueAsString(address), id, now, expiry.takeIf { khqr },
            checkoutPhoneLookup = phoneLookup, checkoutIpLookup = ipLookup)
        val saved = orders.saveAndFlush(order)
        val productNames = products.findAllById(cart.map { it.productId }).associateBy { it.id }
        items.saveAllAndFlush(cart.map { line ->
            val product = productNames.getValue(line.productId)
            OrderItem(UUID.randomUUID(), id, line.variantId, line.sku, product.nameEn, product.nameKm, line.quantity, line.priceUsd)
        })
        if (khqr) {
            paymentIssuer.issue(saved)
        } else {
            inventory.commit(id)
            promotions.consume(id)
            ledger.allocateInvoice(saved, now)
        }
        ledger.status(saved, saved.status, "Order placed", account, now)
        carts.clearAfterCheckout(account, guestCart)
        return created(saved, guestCart)
    }

    @Transactional(readOnly = true)
    fun get(id: UUID, account: UUID?, guestToken: String?): OrderResponse {
        val order = owned(id, account, guestToken)
        return response(order, includePrivate = order.accountId != null)
    }

    @Transactional
    fun deliveryAddress(id: UUID, account: UUID?, guestToken: String?): ShippingAddress =
        address(owned(id, account, guestToken, sensitive = true))

    @Transactional
    fun recoverGuestOrder(id: UUID, input: GuestOrderRecovery): RecoveredGuestOrder {
        val order = lock(id)
        if (order.accountId != null || !guestAccess.active(order)) throw missing()
        val phone = address(order).recipientPhone
        phoneRisk.lock(phoneTrust.lookup(phone), null)
        auth.consumeGuestPhoneProof(input.phoneProof, input.guestSession, phone)
        phoneTrust.revokeGuest(phone)
        return RecoveredGuestOrder(guestAccess.recover(order))
    }

    @Transactional(readOnly = true)
    fun list(account: UUID, page: Int): PageResponse<OrderResponse> {
        val result = orders.findByAccountId(account, pageable(page))
        return PageResponse(result.content.map(::response), page, result.size, result.totalElements)
    }

    @Transactional(readOnly = true)
    fun adminList(page: Int, filter: AdminOrderFilter = AdminOrderFilter()): PageResponse<OrderResponse> {
        val result = orders.findAll(adminFilters.specification(filter), pageable(page))
        return PageResponse(result.content.map(::response), page, result.size, result.totalElements)
    }

    @Transactional(readOnly = true)
    fun adminStatusCounts(filter: AdminOrderFilter): OrderStatusCounts = adminFilters.counts(filter)

    @Transactional(readOnly = true)
    fun adminGet(id: UUID): OrderResponse = response(orders.findById(id).orElseThrow { missing() })

    @Transactional
    fun invoice(id: UUID, account: UUID?, guestToken: String?): InvoiceResponse {
        val order = owned(id, account, guestToken, sensitive = true)
        val number = order.invoiceNumber ?: throw conflict("INVOICE_UNAVAILABLE", "The invoice has not been issued.")
        return InvoiceResponse(number, checkNotNull(order.invoiceIssuedAt), order.number, "Bhaddict",
            orderTotals(order), address(order), lines(order.id))
    }

    @Transactional
    fun cancelCustomer(id: UUID, account: UUID?, guestToken: String?, reason: String): OrderResponse {
        val order = lock(id)
        checkOwnership(order, account, guestToken, sensitive = true)
        if (order.customerCancelledAt != null) return response(order)
        if (order.status != OrderStatus.AWAITING_PAYMENT && order.status != OrderStatus.CONFIRMED) throw invalidState()
        val now = clock.instant()
        order.customerCancelledAt = now
        if (order.status == OrderStatus.AWAITING_PAYMENT) {
            ledger.status(order, order.status, "Cancellation requested: ${reason.take(225)}", account, now)
            order.paymentState = PaymentState.FINAL_CHECK
            paymentIssuer.requestFinalCheck(order.id, now)
        } else {
            cancelConfirmed(order, account, reason)
        }
        return response(order)
    }

    @Transactional
    fun cancelAdmin(id: UUID, actor: UUID, reason: String): OrderResponse {
        val order = lock(id)
        if (order.status == OrderStatus.CANCELLED) return response(order)
        val collectedAfterDispatch = order.paymentMethod == PaymentMethod.COD && order.paymentState == PaymentState.PAID &&
            order.status in setOf(OrderStatus.OUT_FOR_DELIVERY, OrderStatus.DELIVERY_FAILED, OrderStatus.DELIVERED)
        if (order.status != OrderStatus.CONFIRMED && order.status != OrderStatus.PREPARING && !collectedAfterDispatch) throw invalidState()
        cancelConfirmed(order, actor, reason)
        return response(order)
    }

    @Transactional
    fun beginPreparing(id: UUID, actor: UUID, reason: String): OrderResponse {
        val order = lock(id)
        if (order.status != OrderStatus.CONFIRMED || order.customerCancelledAt != null) throw invalidState()
        ledger.status(order, OrderStatus.PREPARING, reason, actor, clock.instant())
        return response(order)
    }

    internal fun lock(id: UUID): StoreOrder = orders.lockById(id) ?: throw missing()

    internal fun checkOwnership(order: StoreOrder, account: UUID?, guestToken: String?, sensitive: Boolean = false) {
        if (order.accountId != null) {
            if (order.accountId != account) throw missing()
        } else if (!guestAccess.authorize(order, guestToken, sensitive)) {
            throw missing()
        }
    }

    internal fun response(order: StoreOrder, includePrivate: Boolean = true) = OrderResponse(order.id, order.number, order.status, order.paymentMethod, order.paymentState,
        order.createdAt, order.paymentExpiresAt, if (includePrivate) address(order) else null, orderTotals(order), lines(order.id),
        ledger.history(order.id).map { if (includePrivate) it else it.copy(reason = null) },
        order.invoiceNumber, order.invoiceIssuedAt, order.customerCancelledAt != null)

    private fun cancelConfirmed(order: StoreOrder, actor: UUID?, reason: String) {
        promotions.release(order.id)
        if (order.status in setOf(OrderStatus.CONFIRMED, OrderStatus.PREPARING)) inventory.restoreUnshipped(order.stockHoldId)
        val now = clock.instant()
        if (order.paymentState == PaymentState.PAID) {
            val received = ledger.receivedFunds(order) ?: throw ApiFailure(
                HttpStatus.CONFLICT, "REFUND_FUNDS_UNAVAILABLE", "The recorded payment could not be found."
            )
            ledger.requestRefund(order, reason, now, received.amount, received.currency)
            order.paymentState = PaymentState.REFUND_PENDING
        }
        if (order.paymentState == PaymentState.COD_DUE) order.paymentState = PaymentState.CANCELLED
        ledger.status(order, OrderStatus.CANCELLED, reason, actor, now)
    }

    private fun created(order: StoreOrder, guestCart: String?) = OrderCreated(
        response(order), guestCart?.takeIf { order.accountId == null }?.let { tokens.orderAccess(order.id, it) }
            ?.takeIf { tokens.hash(it) == order.guestAccessHash }
    )

    private fun owned(id: UUID, account: UUID?, guestToken: String?, sensitive: Boolean = false): StoreOrder =
        orders.findById(id).orElseThrow { missing() }.also { checkOwnership(it, account, guestToken, sensitive) }

    private fun cart(account: UUID?, guest: String?): List<CartLine> {
        if (account == null) requireGuest(guest)
        return carts.view(account, guest).items.also(::validateCart)
    }

    private fun validateCart(cart: List<CartLine>) {
        if (cart.isEmpty() || cart.size > 100 || cart.any { !it.available }) {
            throw conflict("INVALID_CART", "Checkout requires one to one hundred active cart lines.")
        }
    }

    private fun address(account: UUID?, input: QuoteRequest): ShippingAddress {
        if (input.addressId != null && input.address == null && account != null) {
            val saved = users.address(account, input.addressId)
            return ShippingAddress(saved.province, saved.district, saved.commune, saved.recipientName, saved.recipientPhone, saved.addressLine)
        }
        if (input.addressId == null && input.address != null) {
            val inline = input.address
            val location = users.addressLocation(inline)
            return ShippingAddress(location.province, location.district, location.commune, inline.recipientName.trim(),
                kh.bhaddict.common.canonicalCambodianPhone(inline.recipientPhone), inline.addressLine.trim())
        }
        throw bad("ADDRESS_REQUIRED", "Provide a valid delivery address.")
    }

    private fun subtotal(cart: List<CartLine>): BigDecimal =
        cart.fold(BigDecimal("0.00")) { total, line -> total.add(line.priceUsd.multiply(line.quantity.toBigDecimal())) }

    private fun totals(
        currency: Currency, rate: RateResponse, subtotal: BigDecimal, discount: BigDecimal, address: ShippingAddress
    ): OrderTotals {
        val zone = if (address.province.code == "12" || address.province.code == "120000") DeliveryZone.PHNOM_PENH else DeliveryZone.PROVINCES
        val shipping = ledger.delivery(zone)
        val total = subtotal.subtract(discount).add(shipping)
        if (total.precision() - total.scale() > 10 || subtotal.precision() - subtotal.scale() > 10) throw invalidAmount()
        val exact = if (currency == Currency.KHR) total.multiply(rate.khrPerUsd) else total
        val payable = if (currency == Currency.KHR) roundKhr(exact) else exact
        if (payable.signum() <= 0 || payable.precision() - payable.scale() > 14) throw invalidAmount()
        return OrderTotals(currency, rate.khrPerUsd, subtotal, discount, shipping, total, payable, payable.subtract(exact))
    }

    private fun orderTotals(order: StoreOrder) = OrderTotals(order.currency, order.khrPerUsd, order.subtotalUsd, order.discountUsd,
        order.deliveryUsd, order.totalUsd, order.payable, order.roundingAdjustment)

    private fun address(order: StoreOrder) = mapper.readValue(order.shippingAddress, ShippingAddress::class.java)
    private fun lines(id: UUID) = items.findByOrderIdOrderBySku(id).map {
        OrderLine(it.id, it.variantId, it.sku, it.nameEn, it.nameKm, it.quantity, it.unitUsd)
    }

    private fun pageable(page: Int): PageRequest {
        if (page !in 0..10000) throw bad("INVALID_PAGE", "Invalid page.")
        return PageRequest.of(page, 20, Sort.by(Sort.Order.desc("createdAt"), Sort.Order.asc("id")))
    }

    private fun requireGuest(raw: String?) = raw?.takeIf(GUEST_TOKEN::matches)
        ?: throw bad("GUEST_CART_REQUIRED", "Provide the guest cart token.")

    private fun shopperHash(account: UUID?, phone: String) =
        account?.let { tokens.hash("account:$it") } ?: protection.lookup("coupon-phone", phone)
    private fun missing() = ApiFailure(HttpStatus.NOT_FOUND, "ORDER_NOT_FOUND", "The order was not found.")
    private fun invalidState() = conflict("ORDER_STATE_CONFLICT", "The order cannot make this transition.")
    private fun invalidAmount() = bad("INVALID_ORDER_AMOUNT", "The amount is outside the supported payment range.")
    private fun bad(code: String, message: String) = ApiFailure(HttpStatus.BAD_REQUEST, code, message)
    private fun conflict(code: String, message: String) = ApiFailure(HttpStatus.CONFLICT, code, message)

    private companion object {
        val IDEMPOTENCY_KEY = Regex("[A-Za-z0-9._~-]{1,100}")
        val GUEST_TOKEN = Regex("[A-Za-z0-9_-]{43}")
    }
}
