package kh.bhaddict

import kh.bhaddict.auth.AuthService
import kh.bhaddict.auth.Credentials
import kh.bhaddict.auth.LoginRequest
import kh.bhaddict.cart.CartService
import kh.bhaddict.catalog.ProductSearch
import kh.bhaddict.catalog.ProductSearchQuery
import kh.bhaddict.catalog.CatalogService
import kh.bhaddict.catalog.TermInput
import kh.bhaddict.catalog.TermKind
import kh.bhaddict.catalog.VariantInput
import kh.bhaddict.inventory.InventoryRepository
import kh.bhaddict.inventory.InventoryService
import kh.bhaddict.orders.*
import kh.bhaddict.payments.BakongReceipt
import kh.bhaddict.payments.PaymentService
import kh.bhaddict.shipping.*
import kh.bhaddict.returns.*
import kh.bhaddict.reviews.*
import kh.bhaddict.common.ApiFailure
import kh.bhaddict.notifications.*
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.boot.web.server.context.WebServerApplicationContext
import tools.jackson.databind.ObjectMapper
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.net.URI
import java.time.LocalDate
import kh.bhaddict.users.*
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.math.BigDecimal
import java.nio.file.Path
import java.time.Duration
import java.util.UUID

class SqliteDevelopmentTest {
    @TempDir lateinit var directory: Path

    @Test
    fun `cancellation lists one case for received KHQR or COD and releases only unshipped stock`() {
        val url = "jdbc:sqlite:${directory.resolve("refunds.sqlite")}?foreign_keys=on&transaction_mode=IMMEDIATE"
        val password = "a strong users password"
        authTestApp(url, "", "", "--spring.profiles.active=dev,test",
            "--bhaddict.request-log.enabled=true", "--bhaddict.request-log.detailed=true",
            "--bhaddict.admin.bootstrap-email=admin@example.com", "--bhaddict.admin.bootstrap-password=$password").use { app ->
            val auth = app.getBean(AuthService::class.java)
            val email = "refund-customer@example.com"
            val customer = auth.register(Credentials(email, password)).id
            val customerToken = auth.login(LoginRequest(email, password)).accessToken
            val adminToken = auth.login(LoginRequest("admin@example.com", password)).accessToken
            val users = app.getBean(UserService::class.java)
            val province = users.locations(null).single { it.code == "12" }.id
            val district = users.locations(province).single { it.code == "1201" }.id
            val commune = users.locations(district).single { it.code == "120101" }.id
            val address = AddressRequest(province, district, commune, "Customer", "+85512345678", "Street 21")
            verifyCheckoutFixture(app, customer, address.recipientPhone)
            val variant = UUID.fromString("b0030000-0000-4000-8000-000000000001")
            val carts = app.getBean(CartService::class.java)
            val orders = app.getBean(OrderService::class.java)
            val payments = app.getBean(PaymentService::class.java)
            val clock = app.getBean(AdjustableClock::class.java)
            val provider = app.getBean(FakePaymentProvider::class.java)
            val balances = app.getBean(InventoryRepository::class.java)
            val port = checkNotNull((app as WebServerApplicationContext).webServer).port
            HttpClient.newHttpClient().use { client ->
                val mapper = app.getBean(ObjectMapper::class.java)
                fun call(method: String, path: String, token: String, body: Any? = null, expected: Int = 200,
                         key: String? = null): tools.jackson.databind.JsonNode {
                    val request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:$port/api/v1$path"))
                        .header("Authorization", "Bearer $token")
                    if (key != null) request.header("Idempotency-Key", key)
                    val publisher = if (body == null) HttpRequest.BodyPublishers.noBody() else {
                        request.header("Content-Type", "application/json")
                        HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(body))
                    }
                    val response = client.send(request.method(method, publisher).build(), HttpResponse.BodyHandlers.ofString())
                    assertEquals(expected, response.statusCode(), "$method $path")
                    assertTrue(response.headers().firstValue("X-Request-ID").isPresent)
                    return mapper.readTree(response.body())
                }
                fun place(method: PaymentMethod, currency: Currency): OrderResponse {
                    carts.put(customer, null, variant, 1)
                    return orders.place(customer, null, UUID.randomUUID().toString(),
                        PlaceOrderRequest(QuoteRequest(currency, address = address), method)).order
                }
                fun paidKhqr(currency: Currency, hashDigit: Char): OrderResponse {
                    val order = place(PaymentMethod.KHQR, currency)
                    provider.found(order.number, BakongReceipt(hashDigit.toString().repeat(64), order.totals.payable,
                        currency, "bhaddict@devb", clock.instant(), clock.instant()))
                    clock.advance(Duration.ofSeconds(31))
                    assertTrue(payments.pollBatch())
                    assertEquals(PaymentState.PAID, orders.get(order.id, customer, null).paymentState)
                    return order
                }
                val reason = mapOf("reason" to "Order cancelled")
                fun cancel(order: OrderResponse, asAdmin: Boolean, refunded: Boolean) {
                    val route = if (asAdmin) "/admin/orders/${order.id}/cancel" else "/orders/${order.id}/cancel"
                    repeat(2) {
                        val cancelled = call("POST", route, if (asAdmin) adminToken else customerToken, reason)
                        assertEquals("CANCELLED", cancelled["status"].asString())
                        assertEquals(if (refunded) "REFUND_PENDING" else "CANCELLED", cancelled["paymentState"].asString())
                        val cases = call("GET", "/admin/refunds", adminToken).filter { it["orderId"].asString() == order.id.toString() }
                        assertEquals(if (refunded) 1 else 0, cases.size)
                        cases.singleOrNull()?.let { case ->
                            assertEquals("PENDING_APPROVAL", case["status"].asString())
                            assertEquals(order.totals.currency.name, case["currency"].asString())
                            assertEquals(0, order.totals.payable.compareTo(case["amount"].decimalValue()))
                        }
                    }
                }
                val first = paidKhqr(Currency.USD, 'a')
                val jdbc = app.getBean(JdbcTemplate::class.java)
                jdbc.execute("""
                    CREATE TRIGGER fail_refund_case BEFORE INSERT ON order_refund_request
                    BEGIN SELECT RAISE(ABORT, 'fixture failure'); END
                """.trimIndent())
                call("POST", "/orders/${first.id}/cancel", customerToken, reason, expected = 500)
                assertEquals(OrderStatus.CONFIRMED, orders.get(first.id, customer, null).status)
                assertEquals(PaymentState.PAID, orders.get(first.id, customer, null).paymentState)
                assertEquals(11, balances.get(variant)!!.onHand)
                assertEquals(0, call("GET", "/admin/refunds", adminToken).size())
                jdbc.execute("DROP TRIGGER fail_refund_case")
                cancel(first, asAdmin = false, refunded = true)
                assertEquals(12, balances.get(variant)!!.onHand)
                val second = paidKhqr(Currency.KHR, 'b')
                call("POST", "/admin/orders/${second.id}/prepare", adminToken, reason)
                cancel(second, asAdmin = true, refunded = true)
                assertEquals(12, balances.get(variant)!!.onHand)

                val collected = place(PaymentMethod.COD, Currency.KHR)
                call("POST", "/admin/orders/${collected.id}/prepare", adminToken, reason)
                val shipment = call("POST", "/admin/orders/${collected.id}/shipments", adminToken,
                    mapOf("carrier" to "Fixture carrier", "trackingNumber" to "fixture-refunds"), expected = 201)["id"].asString()
                call("POST", "/admin/shipments/$shipment/events", adminToken,
                    mapOf("status" to "OUT_FOR_DELIVERY", "detail" to "Dispatched"))
                call("POST", "/admin/orders/${collected.id}/cod-collection", adminToken, mapOf("reference" to "fixture-collection"))
                cancel(collected, asAdmin = true, refunded = true)
                assertEquals(11, balances.get(variant)!!.onHand)

                val unpaid = place(PaymentMethod.COD, Currency.USD)
                cancel(unpaid, asAdmin = false, refunded = false)
                assertEquals(11, balances.get(variant)!!.onHand)
                assertEquals(0, balances.get(variant)!!.reserved)
                assertEquals(3, call("GET", "/admin/refunds", adminToken).size())
                assertEquals(0, call("GET", "/admin/refunds?page=1", adminToken).size())

                val approval = call("POST", "/admin/refunds", adminToken, mapOf("orderId" to first.id,
                    "amount" to first.totals.payable, "reason" to "Approved cancellation"), expected = 201, key = "refund-confirm")
                assertEquals("APPROVED", approval["status"].asString())
                call("POST", "/admin/refunds/${approval["id"].asString()}/settle", adminToken, mapOf("reference" to "fixture-settlement"))
                assertEquals(PaymentState.REFUNDED, orders.get(first.id, customer, null).paymentState)
                assertEquals(3, call("GET", "/admin/refunds", adminToken).size())
            }
        }
    }

    @Test
    fun `local SQLite handles browse checkout payment and shipment without a database server`() {
        val file = directory.resolve("store.sqlite").toAbsolutePath()
        val url = "jdbc:sqlite:$file?foreign_keys=on&busy_timeout=5000&journal_mode=WAL&transaction_mode=IMMEDIATE"
        authTestApp(url, "", "", "--spring.profiles.active=dev,test",
            "--bhaddict.notifications.telegram-chat=1234", "--bhaddict.admin.bootstrap-email=admin@example.com",
            "--bhaddict.admin.bootstrap-password=a strong users password").use { app ->
            val catalog = app.getBean(ProductSearch::class.java)
            val auth = app.getBean(AuthService::class.java)
            val users = app.getBean(UserService::class.java)
            val checkout = app.getBean(OrderService::class.java)
            val payments = app.getBean(PaymentService::class.java)
            val clock = app.getBean(AdjustableClock::class.java)
            val shipping = app.getBean(ShippingService::class.java)
            val balances = app.getBean(InventoryRepository::class.java)
            val results = catalog.search(ProductSearchQuery("អាវយឺត", null, null, null, BigDecimal("12.50"),
                BigDecimal("12.50"), "relevance", 0, 10))
            assertEquals("black-cotton-t-shirt", results.items.single().slug)
            val variant = UUID.fromString("b0030000-0000-4000-8000-000000000001")
            assertEquals(12, balances.get(variant)!!.onHand)
            val shopper = auth.register(Credentials("sqlite@example.com", "a strong store password")).id
            verifyCheckoutFixture(app, shopper, "+85512345678")
            assertFalse(auth.login(LoginRequest("sqlite@example.com", "a strong store password")).accessToken.isBlank())
            val province = users.locations(null).single { it.code == "12" }.id
            val district = users.locations(province).single { it.code == "1201" }.id
            val commune = users.locations(district).single { it.code == "120101" }.id
            val address = AddressRequest(province, district, commune, "សុភា", "+85512345678", "Street 21")
            app.getBean(CartService::class.java).put(shopper, null, variant, 1)
            val order = checkout.place(shopper, null, "sqlite-order", PlaceOrderRequest(
                QuoteRequest(Currency.USD, address = address), PaymentMethod.KHQR)).order
            assertEquals(0, BigDecimal("14.00").compareTo(order.totals.payable))
            assertEquals(1, balances.get(variant)!!.reserved)
            assertNotNull(payments.view(order.id, shopper, null).qr)
            app.getBean(FakePaymentProvider::class.java).found(order.number, BakongReceipt(
                "a".repeat(64), order.totals.payable, Currency.USD, "bhaddict@devb", clock.instant(), clock.instant()))
            clock.advance(Duration.ofSeconds(30))
            assertTrue(payments.pollBatch())
            val paid = checkout.get(order.id, shopper, null)
            assertEquals(PaymentState.PAID, paid.paymentState)
            assertNotNull(paid.invoiceNumber)
            assertEquals(11, balances.get(variant)!!.onHand)
            val reviews = app.getBean(ReviewService::class.java)
            val reviewInput = ReviewInput(5, "អាវយឺតល្អ")
            assertThrows(ApiFailure::class.java) { reviews.submit(order.id, paid.items.single().id, shopper, null, reviewInput) }
            checkout.beginPreparing(order.id, shopper, "Packing")
            val shipment = shipping.ship(order.id, ShipOrder("Local carrier", order.number), shopper)
            shipping.change(shipment.id, ShipmentChange(ShipmentStatus.OUT_FOR_DELIVERY, "Out for delivery"), shopper)
            shipping.change(shipment.id, ShipmentChange(ShipmentStatus.DELIVERED, "Delivered"), shopper)
            assertEquals(OrderStatus.DELIVERED, checkout.get(order.id, shopper, null).status)
            val other = auth.register(Credentials("other-sqlite@example.com", "a strong store password")).id
            assertThrows(ApiFailure::class.java) { reviews.submit(order.id, paid.items.single().id, other, null, reviewInput) }
            val review = reviews.submit(order.id, paid.items.single().id, shopper, null, reviewInput)
            val reviewedProduct = results.items.single().id
            assertTrue(reviews.published(reviewedProduct, 0).items.isEmpty())
            reviews.moderate(review.review.id, shopper, ReviewDecision(ModerationDecision.PUBLISH, "Approved"))
            assertTrue(reviews.published(reviewedProduct, 0).items.single().verifiedBuyer)
            reviews.edit(review.review.id, shopper, ReviewInput(4, "Updated"))
            assertTrue(reviews.published(reviewedProduct, 0).items.isEmpty())

            val returns = app.getBean(ReturnsService::class.java)
            val refunds = app.getBean(RefundService::class.java)
            val request = ReturnInput(paid.items.single().id, 1, reason = "Fit")
            val returned = returns.request(order.id, shopper, null, request)
            assertThrows(ApiFailure::class.java) { returns.request(order.id, shopper, null, request) }
            returns.decide(returned.id, ReturnDecision(ReturnAction.APPROVE, "Within return window"), shopper)
            returns.decide(returned.id, ReturnDecision(ReturnAction.INSPECT_ACCEPTED, "Unworn with tags"), shopper)
            assertEquals(12, balances.get(variant)!!.onHand)
            val approval = RefundInput(order.id, returned.id, BigDecimal("12.50"), "Accepted return")
            assertThrows(ApiFailure::class.java) { refunds.approve("too-high", approval.copy(amount = BigDecimal("14.00")), shopper) }
            val refund = refunds.approve("approve-1", approval, shopper)
            assertEquals(refund.id, refunds.approve("approve-1", approval, shopper).id)
            refunds.settle(refund.id, "manual-refund-1", shopper)
            refunds.settle(refund.id, "manual-refund-1", shopper)
            assertEquals(PaymentState.PARTIALLY_REFUNDED, checkout.get(order.id, shopper, null).paymentState)
            assertEquals(ReturnStatus.COMPLETED, returns.customerGet(returned.id, shopper, null).status)
            clock.advance(Duration.ofDays(8))
            assertThrows(ApiFailure::class.java) { returns.request(order.id, shopper, null, request) }

            val catalogAdmin = app.getBean(CatalogService::class.java)
            assertFalse(catalogAdmin.terms(TermKind.COLOR, false).any { it.slug == "blue" })
            val shirt = catalogAdmin.bySlug("black-cotton-t-shirt")
            val blue = catalogAdmin.saveTerm(TermKind.COLOR, null, TermInput("blue", "Blue", "ខៀវ")).id
            assertTrue(catalogAdmin.terms(TermKind.COLOR, false).any { it.id == blue })
            assertTrue(catalogAdmin.terms(TermKind.COLOR, false).any { it.id == blue })
            val replacement = catalogAdmin.saveVariant(shirt.id, null,
                VariantInput(shirt.variants.single().sizeId, blue, "BH-TEE-M-BLUE", BigDecimal("12.50"))).id
            app.getBean(InventoryService::class.java).adjust(replacement, 1, shopper, "Exchange fixture")
            app.getBean(CartService::class.java).put(shopper, null, variant, 1)
            val next = checkout.place(shopper, null, "sqlite-exchange-order",
                PlaceOrderRequest(QuoteRequest(Currency.USD, address = address), PaymentMethod.COD)).order
            checkout.beginPreparing(next.id, shopper, "Packing")
            val parcel = shipping.ship(next.id, ShipOrder("Local carrier", next.number), shopper)
            shipping.change(parcel.id, ShipmentChange(ShipmentStatus.OUT_FOR_DELIVERY, "Out for delivery"), shopper)
            shipping.change(parcel.id, ShipmentChange(ShipmentStatus.DELIVERED, "Delivered"), shopper)
            shipping.collect(next.id, "sqlite-exchange-cod", shopper)
            val exchange = returns.request(next.id, shopper, null, ReturnInput(next.items.single().id, 1, replacement, "Change color"))
            returns.decide(exchange.id, ReturnDecision(ReturnAction.APPROVE, "Within window"), shopper)
            assertEquals(ReturnStatus.EXCHANGE_READY,
                returns.decide(exchange.id, ReturnDecision(ReturnAction.INSPECT_ACCEPTED, "Unworn with tags"), shopper).status)
            assertEquals(0, balances.get(replacement)!!.onHand)
            assertEquals(12, balances.get(variant)!!.onHand)
            assertEquals(ReturnStatus.COMPLETED, returns.decide(exchange.id,
                ReturnDecision(ReturnAction.DISPATCH_EXCHANGE, "Sent", "EXCHANGE-01"), shopper).status)

            val notificationService = app.getBean(NotificationService::class.java)
            val transport = app.getBean(RecordingNotificationTransport::class.java)
            app.getBean(JdbcTemplate::class.java).update(
                "INSERT INTO operational_alert(kind,message,created_at) VALUES (?,?,?)",
                "BAKONG_RENEWAL_FAILED", "Bakong renewal failed", clock.instant().toEpochMilli())
            while (notificationService.materializeOne()) { /* Drain committed events. */ }
            transport.failNext.set(true)
            assertTrue(notificationService.dispatchOne())
            assertTrue(notificationService.list().any { it.state == NotificationState.PENDING && it.attempts == 1 })
            clock.advance(Duration.ofMinutes(1))
            while (notificationService.dispatchOne()) { /* Drain pending deliveries. */ }
            assertTrue(notificationService.list().all { it.state == NotificationState.SENT })
            assertTrue(transport.sent.any { it.channel == NotificationChannel.TELEGRAM && it.message.contains("Bakong renewal failed") })
            assertTrue(transport.sent.any { it.channel == NotificationChannel.SMS && it.message.contains("delivered") })
            assertTrue(transport.sent.any { it.channel == NotificationChannel.EMAIL && it.recipient == "sqlite@example.com" })
            val count = transport.sent.size
            assertFalse(notificationService.materializeOne())
            assertFalse(notificationService.dispatchOne())
            assertEquals(count, transport.sent.size)

            val port = checkNotNull((app as WebServerApplicationContext).webServer).port
            HttpClient.newHttpClient().use { client ->
                val mapper = app.getBean(ObjectMapper::class.java)
                val api = UsersTestHttp(client, port, mapper)
                val admin = api.login("admin@example.com")
                val shopperToken = auth.login(LoginRequest("sqlite@example.com", "a strong store password")).accessToken
                api.request("GET", "/admin/users", 403, shopperToken)
                api.request("PUT", "/admin/users/$other/role", 200, admin, mapOf("role" to "STAFF"))
                assertEquals("STAFF", api.request("GET", "/admin/users/$other", 200, admin)["role"].asString())
                val staffToken = auth.login(LoginRequest("other-sqlite@example.com", "a strong store password")).accessToken
                val names = mapOf("nameEn" to "Temporary province", "nameKm" to "សាកល្បង")
                val createdLocation = api.request("POST", "/admin/locations", 201, admin,
                    names + mapOf("level" to "PROVINCE", "code" to "TEST"))
                val locationRoute = "/admin/locations/${createdLocation["id"].asString()}"
                val promotion = api.request("POST", "/admin/promotions", 201, admin, mapOf(
                    "name" to "Seasonal", "kind" to "FIXED", "amount" to 1, "minimumUsd" to 0,
                    "startsAt" to "2026-01-01T00:00:00Z", "endsAt" to "2027-01-01T00:00:00Z"
                ))
                val promotionRoute = "/admin/promotions/${promotion["id"].asString()}"
                for (blockedToken in listOf(shopperToken, staffToken)) {
                    api.request("PATCH", "/admin/products/${shirt.id}", 403, blockedToken, mapOf("nameEn" to "Edited"))
                    api.request("PATCH", promotionRoute, 403, blockedToken, mapOf("amount" to 2))
                    api.request("PATCH", locationRoute, 403, blockedToken, names)
                    api.request("DELETE", locationRoute, 403, blockedToken)
                    api.request("PATCH", "/admin/users/$other", 403, blockedToken, mapOf("displayName" to "Changed"))
                    api.request("PATCH", "/admin/shipments/${shipment.id}", 403, blockedToken,
                        mapOf("carrier" to "Example", "trackingNumber" to "NEW-1"))
                    api.request("PATCH", "/admin/shipping-rates/PHNOM_PENH", 403, blockedToken, mapOf("amountUsd" to 2))
                    api.request("POST", "/admin/orders/${order.id}/transitions", 403, blockedToken,
                        mapOf("status" to "CANCELLED", "reason" to "Test"))
                }
                api.request("PATCH", locationRoute, 200, admin, names + ("nameEn" to "Renamed"))
                assertEquals("Renamed", api.request("GET", locationRoute, 200, admin)["nameEn"].asString())
                api.request("DELETE", locationRoute, 204, admin)
                api.request("DELETE", "/admin/locations/$province", 409, admin)
                api.request("PATCH", "/admin/users/$other", 200, admin, mapOf("displayName" to "Staff member"))
                val patchedProduct = api.request("PATCH", "/admin/products/${shirt.id}", 200, admin, mapOf("nameEn" to "Edited"))
                assertEquals("Edited", patchedProduct["nameEn"].asString())
                assertEquals(shirt.slug, patchedProduct["slug"].asString())
                api.request("PATCH", "/admin/products/${shirt.id}", 400, admin, mapOf("active" to null))
                assertEquals(2, api.request("PATCH", promotionRoute, 200, admin, mapOf("amount" to 2))["amount"].asInt())
                val audit = api.request("GET", "/admin/audit-events", 200, admin)
                assertTrue(audit.any { it["phase"].asString() == "COMPLETED" && it["httpStatus"].asInt() == 200 })
                val today = LocalDate.now()
                val report = api.request("GET", "/admin/reports/sales?from=${today.minusDays(1)}&to=${today.plusDays(10)}&groupBy=TOTAL",
                    200, admin).single()
                assertEquals(2, report["orders"].asInt())
                assertEquals(0, BigDecimal("28.00").compareTo(report["gross"].decimalValue()))
                assertEquals(0, BigDecimal("12.50").compareTo(report["refunds"].decimalValue()))
                assertEquals(0, BigDecimal("15.50").compareTo(report["net"].decimalValue()))
                val currentOrder = checkout.get(order.id, shopper, null)
                val term = "search=${order.number}&createdFrom=${order.createdAt.minusSeconds(1)}&createdBefore=${order.createdAt.plusSeconds(1)}"
                val filtered = api.request("GET", "/admin/orders?status=${currentOrder.status}&$term", 200, admin)
                assertEquals(1, filtered["total"].asInt())
                assertEquals(order.number, filtered["items"].single()["number"].asString())
                val counts = api.request("GET", "/admin/orders/status-counts?$term", 200, admin)
                assertEquals(1, counts["total"].asInt())
                assertEquals(1, counts["counts"][currentOrder.status.name].asInt())
                assertEquals(0, counts["counts"]["AWAITING_PAYMENT"].asInt())
                val excluded = api.request("GET", "/admin/orders?search=${order.number}&createdBefore=${order.createdAt.minusSeconds(1)}", 200, admin)
                assertEquals(0, excluded["total"].asInt())
                val swagger = client.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:$port/v3/api-docs")).GET().build(),
                    HttpResponse.BodyHandlers.ofString())
                assertEquals(200, swagger.statusCode(), swagger.body())
                val apiDocs = mapper.readTree(swagger.body())
                assertTrue(apiDocs["security"].single().has("bearerAuth"))
                val paths = apiDocs["paths"]
                assertTrue(paths.has("/api/v1/orders"))
                assertFalse(paths["/api/v1/me"]["get"].has("security"))
                assertEquals(0, paths["/api/v1/auth/login"]["post"]["security"].size())
                assertTrue(paths["/api/v1/cart"]["get"]["security"].any { it.has("bearerAuth") })
            }
        }
    }
}
