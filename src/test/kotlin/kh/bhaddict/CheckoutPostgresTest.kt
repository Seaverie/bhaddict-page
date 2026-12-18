package kh.bhaddict

import kh.bhaddict.auth.AuthService
import kh.bhaddict.auth.AccountRepository
import kh.bhaddict.auth.AuthTokens
import kh.bhaddict.auth.Role
import kh.bhaddict.auth.Credentials
import kh.bhaddict.auth.PhoneRequest
import kh.bhaddict.auth.PhoneVerifyRequest
import kh.bhaddict.cart.CartService
import kh.bhaddict.catalog.*
import kh.bhaddict.common.ApiFailure
import kh.bhaddict.inventory.InventoryRepository
import kh.bhaddict.inventory.InventoryService
import kh.bhaddict.orders.*
import kh.bhaddict.promotions.*
import kh.bhaddict.users.AddressRequest
import kh.bhaddict.users.LocationCreate
import kh.bhaddict.users.LocationLevel
import kh.bhaddict.users.UserService
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.springframework.boot.web.server.context.WebServerApplicationContext
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.mock.web.MockHttpServletResponse
import org.springframework.web.context.request.RequestContextHolder
import org.springframework.web.context.request.ServletRequestAttributes
import java.math.BigDecimal
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Instant
import java.time.Duration
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class CheckoutPostgresTest {
    @Test
    fun `guest COD checkout verifies phone snapshots prices rounds once and handles cancellation`() {
        TestPostgres.start().use { pg ->
            authTestApp(pg.url, pg.user, pg.password).use { app ->
                val auth = app.getBean(AuthService::class.java)
                val users = app.getBean(UserService::class.java)
                val carts = app.getBean(CartService::class.java)
                val catalog = app.getBean(CatalogService::class.java)
                val orders = app.getBean(OrderService::class.java)
                val ledger = app.getBean(OrderLedger::class.java)
                val inventory = app.getBean(InventoryService::class.java)
                val balances = app.getBean(InventoryRepository::class.java)
                val promotions = app.getBean(PromotionService::class.java)
                val admin = auth.register(Credentials("checkout-admin@example.com", "a strong password")).id
                val size = catalog.saveTerm(TermKind.SIZE, null, TermInput("m", "M", "M")).id
                val color = catalog.saveTerm(TermKind.COLOR, null, TermInput("black", "Black", "ខ្មៅ")).id
                val product = catalog.saveProduct(null, ProductInput("tee", "T-shirt", "អាវយឺត", "Cotton", "កប្បាស", active = true)).id
                val variant = catalog.saveVariant(product, null, VariantInput(size, color, "TEE-M-BLK", BigDecimal("12.51"))).id
                inventory.adjust(variant, 3, admin, "Checkout fixture")
                val pp = users.addLocation(LocationCreate(null, LocationLevel.PROVINCE, "12", "Phnom Penh", "ភ្នំពេញ")).id
                val district = users.addLocation(LocationCreate(pp, LocationLevel.DISTRICT, "1201", "Chamkar Mon", "ចំការមន")).id
                val commune = users.addLocation(LocationCreate(district, LocationLevel.COMMUNE, "120101", "Tonle Bassac", "ទន្លេបាសាក់")).id
                val phone = "+85512345672"
                val address = AddressRequest(pp, district, commune, "សុភា", phone, "Street 101")
                val guest = checkNotNull(carts.view(null, null).guestCartToken)
                carts.put(null, guest, variant, 2)
                val promo = promotions.savePromotion(null, PromotionInput("Launch", DiscountKind.FIXED,
                    BigDecimal("1.05"), BigDecimal.ZERO, Instant.now().minusSeconds(60), Instant.now().plusSeconds(120)))
                promotions.saveCoupon(null, CouponInput(promo.id, "launch", 2, 1))
                val request = QuoteRequest(Currency.KHR, address = address, coupon = "LAUNCH")
                val quote = orders.quote(null, guest, request)
                assertEquals(BigDecimal("25.02"), quote.subtotalUsd)
                assertEquals(BigDecimal("1.50"), quote.deliveryUsd)
                assertEquals(BigDecimal("25.47"), quote.totalUsd)
                assertEquals(BigDecimal("101900.00"), quote.payable)
                assertEquals(0, BigDecimal("20").compareTo(quote.roundingAdjustment))
                assertThrows(ApiFailure::class.java) { orders.place(null, guest, "first", PlaceOrderRequest(request, PaymentMethod.COD)) }

                val challenge = auth.requestPhone(PhoneRequest(phone, guest), null)
                val code = app.getBean(AuthTestDelivery::class.java).codes.getValue(phone)
                val proof = auth.verifyPhone(PhoneVerifyRequest(challenge.challengeId, code, guest), null).checkoutProof
                val placement = PlaceOrderRequest(request, PaymentMethod.COD, proof)
                val created = orders.place(null, guest, "first", placement)
                val id = created.order.id
                val orderToken = checkNotNull(created.guestOrderToken)
                assertEquals(OrderStatus.CONFIRMED, created.order.status)
                assertEquals(PaymentState.COD_DUE, created.order.paymentState)
                assertEquals(1, balances.get(variant)!!.onHand)
                assertEquals(id, orders.place(null, guest, "first", placement).order.id)
                assertThrows(ApiFailure::class.java) { orders.place(null, guest, "first", placement.copy(paymentMethod = PaymentMethod.KHQR)) }
                assertThrows(ApiFailure::class.java) { orders.get(id, admin, null) }
                ledger.changeRate(BigDecimal("4100"), admin)
                val (_, statusHeader) = withGuestResponse {
                    assertEquals(0, BigDecimal("4000").compareTo(orders.get(id, null, orderToken).totals.khrPerUsd))
                    assertNull(orders.get(id, null, orderToken).shippingAddress)
                    assertNull(app.getBean(kh.bhaddict.payments.PaymentService::class.java).view(id, null, orderToken).qr)
                }
                assertNull(statusHeader)
                val start = CountDownLatch(1)
                val rotated = Executors.newFixedThreadPool(2).use { pool ->
                    val requests = List(2) {
                        pool.submit<String> {
                            check(start.await(10, TimeUnit.SECONDS))
                            val (shipping, next) = withGuestResponse { orders.deliveryAddress(id, null, orderToken) }
                            assertEquals(phone, shipping.recipientPhone)
                            checkNotNull(next)
                        }
                    }
                    start.countDown()
                    requests.map { it.get(20, TimeUnit.SECONDS) }.distinct().single()
                }
                assertNotEquals(orderToken, rotated)
                val (status, replacementAfterLostResponse) = withGuestResponse { orders.get(id, null, orderToken) }
                assertEquals(id, status.id)
                assertEquals(rotated, replacementAfterLostResponse)
                assertEquals(id, orders.get(id, null, rotated).id)
                assertTrue(orders.invoice(id, null, rotated).invoiceNumber.matches(Regex("BH-[0-9]{4}-000001")))
                val clock = app.getBean(AdjustableClock::class.java)
                clock.advance(Duration.ofMinutes(2).plusSeconds(1))
                assertThrows(ApiFailure::class.java) { orders.get(id, null, orderToken) }
                assertThrows(ApiFailure::class.java) { orders.deliveryAddress(id, null, orderToken) }
                val (_, latest) = withGuestResponse { orders.deliveryAddress(id, null, rotated) }
                fun proofFor(number: String): String {
                    val otp = auth.requestPhone(PhoneRequest(number, guest), null)
                    val sms = app.getBean(AuthTestDelivery::class.java).codes.getValue(number)
                    return checkNotNull(auth.verifyPhone(PhoneVerifyRequest(otp.challengeId, sms, guest), null).checkoutProof)
                }
                assertThrows(ApiFailure::class.java) {
                    orders.recoverGuestOrder(id, GuestOrderRecovery(guest, proofFor("+85512345671")))
                }
                val recovery = GuestOrderRecovery(guest, proofFor(phone))
                val recovered = orders.recoverGuestOrder(id, recovery).guestOrderToken
                assertThrows(ApiFailure::class.java) { orders.recoverGuestOrder(id, recovery) }
                assertThrows(ApiFailure::class.java) { orders.get(id, null, rotated) }
                assertThrows(ApiFailure::class.java) { orders.get(id, null, latest) }
                assertEquals(id, orders.get(id, null, recovered).id)

                orders.beginPreparing(id, admin, "Packing")
                assertThrows(ApiFailure::class.java) { orders.cancelCustomer(id, null, recovered, "Changed mind") }
                val cancelled = orders.cancelAdmin(id, admin, "Requested by shop manager")
                assertEquals(OrderStatus.CANCELLED, cancelled.status)
                assertEquals(PaymentState.CANCELLED, cancelled.paymentState)
                assertEquals(3, balances.get(variant)!!.onHand)
                assertEquals("Requested by shop manager", cancelled.history.last().reason)
                orders.cancelAdmin(id, admin, "Repeated request")
                assertEquals(3, balances.get(variant)!!.onHand)
                carts.put(admin, null, variant, 1)
                verifyCheckoutFixture(app, admin, address.recipientPhone)
                val privateOrder = orders.place(admin, null, "private",
                    PlaceOrderRequest(QuoteRequest(Currency.USD, address = address), PaymentMethod.COD)).order
                val foreign = auth.register(Credentials("foreign@example.com", "a strong password")).id
                assertThrows(ApiFailure::class.java) { orders.get(privateOrder.id, foreign, recovered) }
                assertThrows(ApiFailure::class.java) { orders.deliveryAddress(privateOrder.id, null, recovered) }
                assertThrows(ApiFailure::class.java) { orders.deliveryAddress(UUID.randomUUID(), null, recovered) }
                val repo = app.getBean(AccountRepository::class.java)
                val jwt = app.getBean(AuthTokens::class.java)
                val foreignTokens = Role.entries.map { role ->
                    val actor = if (role == Role.CUSTOMER) foreign else
                        auth.register(Credentials("foreign-${role.name.lowercase()}@example.com", "a strong password")).id
                    val account = repo.findById(actor).orElseThrow()
                    account.role = role
                    jwt.access(repo.saveAndFlush(account))
                }
                val ownerToken = jwt.access(repo.findById(admin).orElseThrow())
                val port = checkNotNull((app as WebServerApplicationContext).webServer).port
                HttpClient.newHttpClient().use { client ->
                    fun status(suffix: String, token: String?, cancellation: Boolean = false): Int {
                        val request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:$port/api/v1/orders/${privateOrder.id}$suffix"))
                            .timeout(Duration.ofSeconds(10))
                        if (token != null) request.header("Authorization", "Bearer $token")
                        if (cancellation) request.header("Content-Type", "application/json")
                            .POST(HttpRequest.BodyPublishers.ofString("{\"reason\":\"Wrong account\"}"))
                        return client.send(request.build(), HttpResponse.BodyHandlers.discarding()).statusCode()
                    }
                    assertEquals(200, status("", ownerToken))
                    assertEquals(200, status("/address", ownerToken))
                    for (token in listOf(null) + foreignTokens) {
                        for (suffix in listOf("", "/address", "/invoice", "/payment", "/tracking", "/returns")) {
                            assertEquals(404, status(suffix, token), "Foreign order route $suffix")
                        }
                        assertEquals(404, status("/cancel", token, cancellation = true))
                    }
                }
            }
        }
    }

    private fun <T> withGuestResponse(action: () -> T): Pair<T, String?> {
        val response = MockHttpServletResponse()
        RequestContextHolder.setRequestAttributes(ServletRequestAttributes(MockHttpServletRequest(), response))
        return try {
            action() to response.getHeader("X-Guest-Order")
        } finally {
            RequestContextHolder.resetRequestAttributes()
        }
    }
}
