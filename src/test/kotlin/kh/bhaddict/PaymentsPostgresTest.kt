package kh.bhaddict

import kh.bhaddict.auth.AuthService
import kh.bhaddict.auth.Credentials
import kh.bhaddict.cart.CartService
import kh.bhaddict.catalog.*
import kh.bhaddict.common.ApiFailure
import kh.bhaddict.inventory.InventoryRepository
import kh.bhaddict.inventory.InventoryService
import kh.bhaddict.orders.*
import kh.bhaddict.payments.*
import kh.bhaddict.users.AddressRequest
import kh.bhaddict.users.LocationCreate
import kh.bhaddict.users.LocationLevel
import kh.bhaddict.users.UserService
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.springframework.jdbc.core.JdbcTemplate
import java.math.BigDecimal
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class PaymentsPostgresTest {
    @Test
    fun `official SDK encodes exact amount bill number currency and expiry for both account types`() {
        val deadline = Instant.now().plusSeconds(600)
        for (accountType in BakongAccountType.entries) {
            val config = BakongSettings(accountId = "khqr@devb", accountType = accountType,
                merchantId = "123456", acquiringBank = "Dev Bank")
            for ((currency, amount) in listOf(Currency.USD to BigDecimal("12.51"), Currency.KHR to BigDecimal("51000"))) {
                val qr = generateKhqr(config, QrRequest("BO-2026-00000001", amount, currency, deadline))
                assertEquals(32, qr.md5.length)
                assertTrue(qr.qr.startsWith("000201010212"))
                assertEquals("khqr@devb", qr.receiver)
            }
        }
    }

    @Test
    fun `duplicate expiry review reopening and customer cancellation are enforced`() {
        TestPostgres.start().use { pg ->
            authTestApp(pg.url, pg.user, pg.password).use { app ->
                val checkout = app.getBean(OrderService::class.java)
                val payment = app.getBean(PaymentService::class.java)
                val clock = app.getBean(AdjustableClock::class.java)
                val provider = app.getBean(FakePaymentProvider::class.java)
                val jdbc = app.getBean(JdbcTemplate::class.java)
                val balances = app.getBean(InventoryRepository::class.java)
                val fixture = fixture(app)
                fun place() = place(app, fixture)
                fun receipt(order: OrderResponse, character: Char, receiver: String = "bhaddict@devb") =
                    BakongReceipt(character.toString().repeat(64), order.totals.payable, order.totals.currency, receiver, clock.instant(), clock.instant())
                fun poll(order: OrderResponse) {
                    clock.advance(Duration.ofSeconds(30))
                    jdbc.update("UPDATE khqr_payment SET next_poll_at = ? WHERE order_id = ?", clock.instant().atOffset(ZoneOffset.UTC), order.id)
                    repeat(20) { if (!payment.pollBatch()) return }
                    fail<Unit>("Unexpected number of due payment attempts")
                }

                val paid = place()
                assertNotNull(payment.view(paid.id, fixture.account, null).qr)
                val verified = receipt(paid, 'a')
                provider.found(paid.number, verified)
                poll(paid)
                poll(paid)
                assertEquals(PaymentState.PAID, checkout.get(paid.id, fixture.account, null).paymentState)
                assertEquals(9, balances.get(fixture.variant)!!.onHand)
                assertEquals(1L, jdbc.queryForObject("SELECT count(*) FROM payment_receipt WHERE order_id = ?", Long::class.java, paid.id))
                checkout.beginPreparing(paid.id, fixture.account, "Packing")
                checkout.cancelAdmin(paid.id, fixture.account, "Shop cancelled")
                assertEquals(10, balances.get(fixture.variant)!!.onHand)
                assertEquals(1L, jdbc.queryForObject("SELECT count(*) FROM order_refund_request WHERE order_id = ?", Long::class.java, paid.id))
                val pendingRefund = app.getBean(kh.bhaddict.returns.RefundService::class.java).list(0).single()
                assertEquals(kh.bhaddict.returns.RefundCaseStatus.PENDING_APPROVAL, pendingRefund.status)
                assertEquals(0, verified.amount.compareTo(pendingRefund.amount))

                val duplicate = place()
                provider.found(duplicate.number, verified)
                poll(duplicate)
                val duplicateReview = payment.reviews().single()
                assertEquals("DUPLICATE_TRANSACTION", duplicateReview.reason)
                payment.resolve(duplicateReview.id, ReviewResolution.REJECT, "Already used", fixture.account)
                poll(duplicate)
                assertEquals(OrderStatus.REJECTED, checkout.get(duplicate.id, fixture.account, null).status)
                provider.found(duplicate.number, receipt(duplicate, 'b'))
                poll(duplicate)
                val reopened = payment.reviews().single()
                assertNotEquals(duplicateReview.id, reopened.id)
                payment.resolve(reopened.id, ReviewResolution.CONFIRM, "Different matched receipt", fixture.account)
                assertEquals(OrderStatus.CONFIRMED, checkout.get(duplicate.id, fixture.account, null).status)

                val expired = place()
                val beforeDeadline = receipt(expired, 'c')
                val cancelled = place()
                checkout.cancelCustomer(cancelled.id, fixture.account, null, "Changed mind")
                assertTrue(payment.pollBatch())
                assertEquals(OrderStatus.CANCELLED, checkout.get(cancelled.id, fixture.account, null).status)
                clock.advance(Duration.ofMinutes(11))
                assertNull(payment.view(expired.id, fixture.account, null).qr)
                poll(expired)
                assertEquals(OrderStatus.EXPIRED, checkout.get(expired.id, fixture.account, null).status)
                provider.found(expired.number, beforeDeadline)
                poll(expired)
                assertEquals(OrderStatus.REVIEW_REQUIRED, checkout.get(expired.id, fixture.account, null).status)
                provider.found(cancelled.number, receipt(cancelled, 'd'))
                poll(cancelled)
                val refund = payment.reviews().first { it.orderId == cancelled.id }
                assertThrows(ApiFailure::class.java) { payment.resolve(refund.id, ReviewResolution.CONFIRM, "Must not ship", fixture.account) }
                payment.resolve(refund.id, ReviewResolution.REFUND, "Late funds after cancellation", fixture.account)
                assertEquals(PaymentState.REFUND_PENDING, checkout.get(cancelled.id, fixture.account, null).paymentState)

                clock.advance(Duration.ofHours(25))
                provider.found(cancelled.number, receipt(cancelled, 'f'))
                poll(cancelled)
                assertEquals(OrderStatus.CANCELLED, checkout.get(cancelled.id, fixture.account, null).status)
            }
        }
    }

    @Test
    fun `wrong amount stays unpaid and operators cannot force confirmation`() {
        TestPostgres.start().use { pg ->
            authTestApp(pg.url, pg.user, pg.password).use { app ->
                val fixture = fixture(app)
                val order = place(app, fixture)
                val clock = app.getBean(AdjustableClock::class.java)
                val now = clock.instant()
                app.getBean(FakePaymentProvider::class.java).found(order.number, BakongReceipt(
                    "1".repeat(64), order.totals.payable.add(BigDecimal("0.01")), order.totals.currency,
                    "bhaddict@devb", now, now
                ))
                clock.advance(Duration.ofSeconds(30))
                val payments = app.getBean(PaymentService::class.java)
                assertTrue(payments.pollBatch())
                val review = payments.reviews().single()
                assertEquals("PAYMENT_MISMATCH", review.reason)
                assertThrows(ApiFailure::class.java) {
                    payments.resolve(review.id, ReviewResolution.CONFIRM, "Wrong amount", fixture.account)
                }
                val current = app.getBean(OrderService::class.java).get(order.id, fixture.account, null)
                assertEquals(PaymentState.REVIEW_REQUIRED, current.paymentState)
                assertNull(current.invoiceNumber)
            }
        }
    }

    @Test
    fun `two workers verifying the same hash confirm at most one order`() {
        TestPostgres.start().use { pg ->
            authTestApp(pg.url, pg.user, pg.password).use { app ->
                val fixture = fixture(app)
                val orders = List(2) { place(app, fixture) }
                val clock = app.getBean(AdjustableClock::class.java)
                val now = clock.instant()
                val provider = app.getBean(FakePaymentProvider::class.java)
                val receipt = BakongReceipt("2".repeat(64), orders.first().totals.payable,
                    orders.first().totals.currency, "bhaddict@devb", now, now)
                orders.forEach { provider.found(it.number, receipt) }
                val checking = CountDownLatch(2)
                provider.beforeVerify = {
                    checking.countDown()
                    check(checking.await(10, TimeUnit.SECONDS))
                }
                clock.advance(Duration.ofSeconds(30))
                val payments = app.getBean(PaymentService::class.java)
                Executors.newFixedThreadPool(2).use { workers ->
                    val results = List(2) { workers.submit<Boolean> { payments.pollBatch(1) } }
                    assertTrue(results.all { it.get(20, TimeUnit.SECONDS) })
                }
                val checkout = app.getBean(OrderService::class.java)
                val states = orders.map { checkout.get(it.id, fixture.account, null).paymentState }
                assertEquals(setOf(PaymentState.PAID, PaymentState.REVIEW_REQUIRED), states.toSet())
                assertEquals("DUPLICATE_TRANSACTION", payments.reviews().single().reason)
                assertEquals(9, app.getBean(InventoryRepository::class.java).get(fixture.variant)!!.onHand)
            }
        }
    }

    @Test
    fun `verified timestamp policy can confirm an on-time payment detected after expiry with stock held`() {
        TestPostgres.start().use { pg ->
            authTestApp(pg.url, pg.user, pg.password, "--bhaddict.bakong.auto-confirm-late=true").use { app ->
                val fixture = fixture(app)
                val order = place(app, fixture)
                val clock = app.getBean(AdjustableClock::class.java)
                val expiry = checkNotNull(order.paymentExpiresAt)
                val receipt = BakongReceipt("e".repeat(64), order.totals.payable, order.totals.currency, "bhaddict@devb",
                    expiry.minusSeconds(1), expiry.plusSeconds(1))
                app.getBean(FakePaymentProvider::class.java).found(order.number, receipt)
                clock.advance(Duration.ofMinutes(10).plusSeconds(5))
                assertTrue(app.getBean(PaymentService::class.java).pollBatch())
                assertEquals(PaymentState.PAID, app.getBean(OrderService::class.java).get(order.id, fixture.account, null).paymentState)
            }
        }
    }

    private data class Fixture(val account: UUID, val variant: UUID, val address: AddressRequest)

    @Test
    fun `local budget exhaustion preserves the reservation past expiry`() {
        TestPostgres.start().use { pg ->
            authTestApp(pg.url, pg.user, pg.password, "--bhaddict.bakong.daily-request-budget=1").use { app ->
                val fixture = fixture(app)
                val order = place(app, fixture)
                val budget = app.getBean(BakongBudget::class.java)
                val clock = app.getBean(AdjustableClock::class.java)
                val provider = app.getBean(FakePaymentProvider::class.java)
                val worker = app.getBean(PaymentService::class.java)
                clock.advance(Duration.ofMinutes(11))
                budget.reserve()
                assertFalse(worker.pollBatch())
                assertTrue(provider.batches.isEmpty())
                assertEquals(1, budget.view().requestsToday)
                assertEquals(0, budget.view().budgetRemaining)
                assertPendingReservation(app, fixture, order)
                clock.advance(Duration.between(clock.instant(), checkNotNull(budget.view().retryAt)))
                assertEquals(1, budget.view().budgetRemaining)
                assertTrue(worker.pollBatch())
                assertEquals(OrderStatus.EXPIRED, app.getBean(OrderService::class.java).get(order.id, fixture.account, null).status)
            }
        }
    }

    @Test
    fun `Bakong code 17 during polling pauses all requests and alerts the admin`() {
        TestPostgres.start().use { pg ->
            authTestApp(pg.url, pg.user, pg.password).use { app ->
                val fixture = fixture(app)
                val order = place(app, fixture)
                val budget = app.getBean(BakongBudget::class.java)
                val clock = app.getBean(AdjustableClock::class.java)
                val provider = app.getBean(FakePaymentProvider::class.java)
                val worker = app.getBean(PaymentService::class.java)
                clock.advance(Duration.ofSeconds(30))
                assertTrue(worker.pollBatch())
                clock.advance(Duration.ofMinutes(11))
                provider.beforeVerify = { throw BakongQuotaExceeded(budget.rejected()) }
                assertFalse(worker.pollBatch())
                assertPendingReservation(app, fixture, order)
                assertFalse(worker.pollBatch())
                assertEquals(2, provider.batches.size)
                assertEquals(0, budget.view().budgetRemaining)
                assertEquals(1L, app.getBean(JdbcTemplate::class.java).queryForObject(
                    "SELECT count(*) FROM operational_alert WHERE kind = 'BAKONG_QUOTA_EXHAUSTED'", Long::class.java))
            }
        }
    }

    @Test
    fun `fifty pending payments share one bulk request with a second batch for the remainder`() {
        TestPostgres.start().use { pg ->
            authTestApp(pg.url, pg.user, pg.password, "--bhaddict.checkout.phone-orders-per-hour=100").use { app ->
                val fixture = fixture(app)
                app.getBean(InventoryService::class.java).adjust(fixture.variant, 41, fixture.account, "Batch fixture")
                repeat(51) { place(app, fixture) }
                val clock = app.getBean(AdjustableClock::class.java)
                val provider = app.getBean(FakePaymentProvider::class.java)
                val worker = app.getBean(PaymentService::class.java)
                clock.advance(Duration.ofSeconds(30))
                assertTrue(worker.pollBatch())
                assertTrue(worker.pollBatch())
                assertFalse(worker.pollBatch())
                assertEquals(listOf(50, 1), provider.batches.map { it.size })
                assertEquals(51, provider.batches.flatten().toSet().size)
            }
        }
    }

    @Test
    fun `expired KHQR renews the same order with retained or reacquired stock and preserves the agreed amount`() {
        TestPostgres.start().use { pg ->
            authTestApp(pg.url, pg.user, pg.password).use { app ->
                val fixture = fixture(app)
                val worker = app.getBean(PaymentService::class.java)
                val provider = app.getBean(FakePaymentProvider::class.java)
                val checkout = app.getBean(OrderService::class.java)
                val clock = app.getBean(AdjustableClock::class.java)
                val jdbc = app.getBean(JdbcTemplate::class.java)
                val first = place(app, fixture, Currency.KHR)
                val firstQr = worker.view(first.id, fixture.account, null)
                val second = place(app, fixture)
                app.getBean(OrderLedger::class.java).changeRate(BigDecimal("4300"), fixture.account)
                clock.advance(Duration.ofMinutes(11))
                val verifying = CountDownLatch(1)
                val release = CountDownLatch(1)
                provider.beforeVerify = {
                    check(!org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive())
                    verifying.countDown()
                    check(release.await(10, TimeUnit.SECONDS))
                }
                val renewed = Executors.newSingleThreadExecutor().use { executor ->
                    val pending = executor.submit<kh.bhaddict.payments.PaymentView> { worker.renew(first.id, fixture.account, null) }
                    try {
                        assertTrue(verifying.await(10, TimeUnit.SECONDS))
                        assertThrows(ApiFailure::class.java) { worker.renew(first.id, fixture.account, null) }
                    } finally {
                        release.countDown()
                    }
                    pending.get(15, TimeUnit.SECONDS)
                }
                provider.beforeVerify = {}
                assertNotEquals(firstQr.qr, renewed.qr)
                assertEquals(first.totals.payable, renewed.amount)
                assertEquals(renewed.qr, worker.renew(first.id, fixture.account, null).qr)
                assertEquals(1, provider.batches.size)
                assertEquals(first.number, checkout.get(first.id, fixture.account, null).number)
                assertEquals(2, app.getBean(InventoryRepository::class.java).get(fixture.variant)!!.reserved)

                assertTrue(worker.pollBatch())
                assertEquals(OrderStatus.EXPIRED, checkout.get(second.id, fixture.account, null).status)
                clock.advance(Duration.ofSeconds(31))
                assertNotNull(worker.renew(second.id, fixture.account, null).qr)
                assertEquals(2, app.getBean(InventoryRepository::class.java).get(fixture.variant)!!.reserved)
                assertEquals(2L, jdbc.queryForObject("SELECT count(*) FROM khqr_retired_attempt", Long::class.java))
                assertThrows(ApiFailure::class.java) { worker.renew(second.id, UUID.randomUUID(), null) }
                assertEquals(listOf(first.id), checkout.adminList(0, AdminOrderFilter(
                    status = OrderStatus.AWAITING_PAYMENT, search = first.number)).items.map { it.id })
                val counts = checkout.adminStatusCounts(AdminOrderFilter(search = "PAYMENT@example.com"))
                assertEquals(2L, counts.total)
                assertEquals(2L, counts.counts[OrderStatus.AWAITING_PAYMENT])
            }
        }
    }

    @Test
    fun `renewal refuses unknown or paid QR checks and cannot take sold stock`() {
        TestPostgres.start().use { pg ->
            authTestApp(pg.url, pg.user, pg.password, "--bhaddict.bakong.daily-request-budget=1").use { app ->
                val fixture = fixture(app)
                val worker = app.getBean(PaymentService::class.java)
                val clock = app.getBean(AdjustableClock::class.java)
                val budget = app.getBean(BakongBudget::class.java)
                val provider = app.getBean(FakePaymentProvider::class.java)
                val checkout = app.getBean(OrderService::class.java)
                val inventory = app.getBean(InventoryService::class.java)
                val order = place(app, fixture)
                clock.advance(Duration.ofMinutes(11))
                budget.reserve()
                assertThrows(ApiFailure::class.java) { worker.renew(order.id, fixture.account, null) }
                assertPendingReservation(app, fixture, order)
                assertTrue(provider.batches.isEmpty())
                clock.advance(Duration.between(clock.instant(), checkNotNull(budget.view().retryAt)).plusSeconds(31))
                assertTrue(worker.pollBatch())
                assertEquals(OrderStatus.EXPIRED, checkout.get(order.id, fixture.account, null).status)
                clock.advance(Duration.ofSeconds(31))
                inventory.adjust(fixture.variant, -10, fixture.account, "Sold elsewhere")
                assertThrows(ApiFailure::class.java) { worker.renew(order.id, fixture.account, null) }
                assertEquals(OrderStatus.EXPIRED, checkout.get(order.id, fixture.account, null).status)
                clock.advance(Duration.ofSeconds(31))
                provider.found(order.number, BakongReceipt("3".repeat(64), order.totals.payable, order.totals.currency,
                    "bhaddict@devb", clock.instant(), clock.instant()))
                assertNull(worker.renew(order.id, fixture.account, null).qr)
                assertEquals(OrderStatus.REVIEW_REQUIRED, checkout.get(order.id, fixture.account, null).status)
            }
        }
    }

    private fun assertPendingReservation(app: org.springframework.context.ConfigurableApplicationContext, fixture: Fixture, order: OrderResponse) {
        assertEquals(OrderStatus.AWAITING_PAYMENT, app.getBean(OrderService::class.java).get(order.id, fixture.account, null).status)
        assertEquals(1, app.getBean(InventoryRepository::class.java).get(fixture.variant)!!.reserved)
    }

    private fun fixture(app: org.springframework.context.ConfigurableApplicationContext): Fixture {
        val catalog = app.getBean(CatalogService::class.java)
        val user = app.getBean(UserService::class.java)
        val account = app.getBean(AuthService::class.java).register(Credentials("payment@example.com", "a strong password")).id
        verifyCheckoutFixture(app, account, "+85512345678")
        val size = catalog.saveTerm(TermKind.SIZE, null, TermInput("m", "M", "M")).id
        val color = catalog.saveTerm(TermKind.COLOR, null, TermInput("black", "Black", "ខ្មៅ")).id
        val product = catalog.saveProduct(null, ProductInput("tee", "T-shirt", "អាវយឺត", "Cotton", "កប្បាស", active = true)).id
        val variant = catalog.saveVariant(product, null, VariantInput(size, color, "TEE-M-BLK", BigDecimal("12.51"))).id
        app.getBean(InventoryService::class.java).adjust(variant, 10, account, "Payment fixture")
        val province = user.addLocation(LocationCreate(null, LocationLevel.PROVINCE, "12", "Phnom Penh", "ភ្នំពេញ")).id
        val district = user.addLocation(LocationCreate(province, LocationLevel.DISTRICT, "1201", "Chamkar Mon", "ចំការមន")).id
        val commune = user.addLocation(LocationCreate(district, LocationLevel.COMMUNE, "120101", "Tonle Bassac", "ទន្លេបាសាក់")).id
        return Fixture(account, variant, AddressRequest(province, district, commune, "សុភា", "+85512345678", "Street 12"))
    }

    private fun place(app: org.springframework.context.ConfigurableApplicationContext, fixture: Fixture,
                      currency: Currency = Currency.USD): OrderResponse {
        app.getBean(CartService::class.java).put(fixture.account, null, fixture.variant, 1)
        return app.getBean(OrderService::class.java).place(fixture.account, null, UUID.randomUUID().toString(),
            PlaceOrderRequest(QuoteRequest(currency, address = fixture.address), PaymentMethod.KHQR)).order
    }
}
