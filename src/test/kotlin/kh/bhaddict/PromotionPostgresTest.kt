package kh.bhaddict

import kh.bhaddict.common.ApiFailure
import kh.bhaddict.promotions.*
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.time.Instant
import java.util.UUID
import java.util.concurrent.Callable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class PromotionPostgresTest {
    @Test
    fun `coupon claims enforce limits under concurrency and release capacity`() {
        TestPostgres.start().use { pg ->
            authTestApp(pg.url, pg.user, pg.password).use { app ->
                val service = app.getBean(PromotionService::class.java)
                val now = Instant.now()
                val promotion = service.savePromotion(null, PromotionInput("Launch", DiscountKind.PERCENT,
                    BigDecimal("12.50"), BigDecimal("15.00"), now.minusSeconds(60), now.plusSeconds(600)))
                service.saveCoupon(null, CouponInput(promotion.id, "launch", totalLimit = 1, shopperLimit = 1))
                val amount = BigDecimal("19.99")
                val shop = "a".repeat(64)
                assertEquals(BigDecimal("2.50"), service.quote("launch", shop, amount))
                assertThrows(ApiFailure::class.java) { service.quote("launch", shop, BigDecimal("14.99")) }

                val ids = listOf(UUID.randomUUID(), UUID.randomUUID())
                val winner = Executors.newFixedThreadPool(2).use { executor ->
                    val barrier = CountDownLatch(2)
                    ids.map { order ->
                        executor.submit(Callable {
                            barrier.countDown()
                            check(barrier.await(5, TimeUnit.SECONDS))
                            try {
                                assertEquals(BigDecimal("2.50"), service.claim(order, "LAUNCH", shop, amount))
                                order
                            } catch (failure: ApiFailure) {
                                assertEquals("COUPON_UNAVAILABLE", failure.code)
                                null
                            }
                        })
                    }.mapNotNull { it.get(10, TimeUnit.SECONDS) }.single()
                }
                assertEquals(BigDecimal("2.50"), service.claim(winner, "launch", shop, amount))
                assertThrows(ApiFailure::class.java) { service.quote("launch", shop, amount) }
                service.release(winner)
                service.release(winner)
                val next = UUID.randomUUID()
                service.claim(next, "launch", shop, amount)
                service.consume(next)
                service.consume(next)
                assertThrows(ApiFailure::class.java) { service.quote("launch", "b".repeat(64), amount) }

                service.saveCoupon(null, CouponInput(promotion.id, "per-shopper", shopperLimit = 1))
                service.claim(UUID.randomUUID(), "per-shopper", shop, amount)
                assertThrows(ApiFailure::class.java) { service.claim(UUID.randomUUID(), "per-shopper", shop, amount) }
                assertEquals(BigDecimal("2.50"), service.claim(UUID.randomUUID(), "per-shopper", "b".repeat(64), amount))
            }
        }
    }
}
