package kh.bhaddict

import kh.bhaddict.auth.AuthService
import kh.bhaddict.auth.Credentials
import kh.bhaddict.catalog.*
import kh.bhaddict.common.ApiFailure
import kh.bhaddict.inventory.InventoryRepository
import kh.bhaddict.inventory.InventoryService
import kh.bhaddict.inventory.MovementKind
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.springframework.jdbc.core.JdbcTemplate
import java.math.BigDecimal
import java.time.Instant
import java.util.UUID
import java.util.concurrent.Callable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class InventoryPostgresTest {
    @Test
    fun `concurrent holds never oversell and release commit and restock are idempotent`() {
        TestPostgres.start().use { pg ->
            authTestApp(pg.url, pg.user, pg.password).use { app ->
                val catalog = app.getBean(CatalogService::class.java)
                val inventory = app.getBean(InventoryService::class.java)
                val repository = app.getBean(InventoryRepository::class.java)
                val jdbc = app.getBean(JdbcTemplate::class.java)
                val actor = app.getBean(AuthService::class.java).register(Credentials("inventory@example.com", "a strong password")).id
                val size = catalog.saveTerm(TermKind.SIZE, null, TermInput("m", "M", "M")).id
                val color = catalog.saveTerm(TermKind.COLOR, null, TermInput("black", "Black", "ខ្មៅ")).id
                val product = catalog.saveProduct(null, ProductInput("tee", "T-shirt", "អាវយឺត", "Cotton", "កប្បាស", active = true)).id
                val line = catalog.saveVariant(product, null, VariantInput(size, color, "TEE-M-BLK", BigDecimal("12.50"))).id
                inventory.adjust(line, 1, actor, "Initial inventory")
                inventory.setThreshold(line, 0)

                val ids = listOf(UUID.randomUUID(), UUID.randomUUID())
                val expiry = Instant.now().plusSeconds(600)
                val quantities = mapOf(line to 1)
                val winning = Executors.newFixedThreadPool(2).use { executor ->
                    val barrier = CountDownLatch(2)
                    val attempts = ids.map { hold ->
                        executor.submit(Callable {
                            barrier.countDown()
                            check(barrier.await(5, TimeUnit.SECONDS))
                            try {
                                inventory.reserve(hold, quantities, expiry)
                                hold
                            } catch (failure: ApiFailure) {
                                assertEquals("INSUFFICIENT_STOCK", failure.code)
                                null
                            }
                        })
                    }
                    attempts.mapNotNull { it.get(10, TimeUnit.SECONDS) }.single()
                }
                assertEquals(0, repository.get(line)!!.available)
                inventory.reserve(winning, quantities, expiry)
                assertThrows(ApiFailure::class.java) { inventory.adjust(line, -1, actor, "Cannot remove held item") }
                assertEquals(1L, jdbc.queryForObject("SELECT count(*) FROM low_stock_event WHERE variant_id = ?", Long::class.java, line))
                assertFalse(inventory.releaseExpired(winning))
                jdbc.update("UPDATE stock_hold SET expires_at = now() - interval '1 second' WHERE id = ?", winning)
                assertTrue(inventory.releaseExpired(winning))
                assertFalse(inventory.releaseExpired(winning))
                assertEquals(1, repository.get(line)!!.available)
                val next = UUID.randomUUID()
                inventory.reserve(next, quantities, expiry)
                inventory.commit(next)
                inventory.commit(next)
                assertEquals(0, repository.get(line)!!.onHand)
                inventory.restoreUnshipped(next)
                inventory.restoreUnshipped(next)
                assertEquals(1, repository.get(line)!!.available)
                val movements = repository.history(line, Long.MAX_VALUE, 20)
                assertEquals(1, movements.count { it.kind == MovementKind.COMMIT })
                assertEquals(1, movements.count { it.kind == MovementKind.RELEASE })
                assertEquals(1, movements.count { it.kind == MovementKind.RESTOCK })
            }
        }
    }
}
