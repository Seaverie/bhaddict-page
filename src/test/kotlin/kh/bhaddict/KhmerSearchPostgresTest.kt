package kh.bhaddict

import kh.bhaddict.catalog.CatalogService
import kh.bhaddict.catalog.ProductInput
import kh.bhaddict.catalog.ProductSearch
import kh.bhaddict.catalog.ProductSearchQuery
import kh.bhaddict.catalog.TermInput
import kh.bhaddict.catalog.TermKind
import kh.bhaddict.catalog.VariantInput
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import java.math.BigDecimal

class KhmerSearchPostgresTest {
    @Test
    fun `Khmer literals relevance and filters use matching variants in PostgreSQL`() {
        TestPostgres.start().use { database ->
            authTestApp(database.url, database.user, database.password).use { app ->
                val catalog = app.getBean(CatalogService::class.java)
                val search = app.getBean(ProductSearch::class.java)
                val category = catalog.saveTerm(TermKind.CATEGORY, null, TermInput("tops", "Tops", "អាវ")).id
                val sizeM = catalog.saveTerm(TermKind.SIZE, null, TermInput("m", "M", "M")).id
                val sizeL = catalog.saveTerm(TermKind.SIZE, null, TermInput("l", "L", "L")).id
                val black = catalog.saveTerm(TermKind.COLOR, null, TermInput("black", "Black", "ខ្មៅ")).id
                val white = catalog.saveTerm(TermKind.COLOR, null, TermInput("white", "White", "ស")).id
                fun product(slug: String, en: String, km: String, active: Boolean = true) =
                    catalog.saveProduct(null, ProductInput(slug, en, km, en, km, categoryIds = setOf(category), active = active)).id

                val tshirt = product("black-t-shirt", "Black T-shirt", "អាវយឺតពណ៌ខ្មៅ")
                val exact = product("basic-t-shirt", "Plain T-shirt", "អាវយឺត")
                product("long-sleeves", "Long-sleeved shirt", "អាវដៃវែង")
                product("trousers", "Long trousers", "ខោជើងវែង")
                product("hidden-shirt", "Hidden shirt", "អាវយឺតពណ៌ខ្មៅ", false)
                catalog.saveVariant(tshirt, null, VariantInput(sizeM, white, "TS-M-WHITE", BigDecimal("13.00")))
                catalog.saveVariant(tshirt, null, VariantInput(sizeL, black, "TS-L-BLACK", BigDecimal("14.00")))
                catalog.saveVariant(exact, null, VariantInput(sizeM, black, "PLAIN-M-BLACK", BigDecimal("11.00")))

                val base = ProductSearchQuery("អាវយឺត", null, null, null, null, null, "relevance", 0, 20)
                assertEquals(listOf(exact, tshirt), search.search(base).items.map { it.id })
                assertEquals(listOf(tshirt), search.search(base.copy(text = "ខ្មៅ")).items.map { it.id })
                assertTrue(search.search(base.copy(text = "អា")).items.size >= 3)
                assertEquals(listOf(tshirt), search.search(base.copy(text = "BLACK")).items.map { it.id })
                assertEquals(listOf(tshirt), search.search(base.copy(text = "ខ្មៅ", size = sizeL, color = black,
                    category = category, minPrice = BigDecimal("14.00"), maxPrice = BigDecimal("14.00"))).items.map { it.id })
                assertTrue(search.search(base.copy(text = "ខ្មៅ", size = sizeM, color = black)).items.isEmpty())
                assertTrue(search.search(base.copy(text = "%")).items.isEmpty())

                val first = search.search(base.copy(pageSize = 1, sort = "price-asc"))
                val second = search.search(base.copy(page = 1, pageSize = 1, sort = "price-asc"))
                assertEquals(2L, first.total)
                assertEquals(exact, first.items.single().id)
                assertEquals(tshirt, second.items.single().id)

                val jdbc = app.getBean(JdbcTemplate::class.java)
                val tx = TransactionTemplate(app.getBean(PlatformTransactionManager::class.java))
                tx.executeWithoutResult {
                    jdbc.update(
                        """
                        INSERT INTO product (id, slug, name_en, name_km, description_en, description_km, active, created_at)
                        SELECT md5('search-fixture-' || n)::uuid, 'search-fixture-' || n, 'Other garment',
                               'ខោជើងវែង', 'Other garment', 'ខោជើងវែង', true, now()
                        FROM generate_series(1, 3000) g(n)
                        """.trimIndent()
                    )
                    jdbc.execute("ANALYZE product")
                    jdbc.execute("SET LOCAL enable_seqscan = off")
                    val plan = jdbc.queryForList(
                        "EXPLAIN SELECT id FROM product WHERE active AND catalog_name_grams(name_en || ' ' || name_km) @> catalog_name_grams(?)",
                        String::class.java, "អាវយឺត"
                    ).joinToString("\n")
                    assertTrue(plan.contains("product_name_km_grams_idx"), plan)
                }
            }
        }
    }
}
