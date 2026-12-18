package kh.bhaddict

import kh.bhaddict.catalog.CatalogService
import kh.bhaddict.catalog.ProductInput
import kh.bhaddict.catalog.TermInput
import kh.bhaddict.catalog.TermKind
import kh.bhaddict.catalog.VariantInput
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.springframework.boot.web.server.context.WebServerApplicationContext
import tools.jackson.databind.ObjectMapper
import java.math.BigDecimal
import java.net.http.HttpClient

class CartPostgresTest {
    @Test
    fun `guest cart merges only once and the wishlist is scoped to its owner`() {
        TestPostgres.start().use { pg ->
            authTestApp(pg.url, pg.user, pg.password).use { app ->
                val catalog = app.getBean(CatalogService::class.java)
                val size = catalog.saveTerm(TermKind.SIZE, null, TermInput("m", "M", "M")).id
                val color = catalog.saveTerm(TermKind.COLOR, null, TermInput("black", "Black", "ខ្មៅ")).id
                val product = catalog.saveProduct(null, ProductInput("tee", "T-shirt", "អាវយឺត", "Cotton", "កប្បាស", active = true)).id
                val variant = catalog.saveVariant(product, null, VariantInput(size, color, "TEE-M-BLK", BigDecimal("12.50"))).id
                val server = checkNotNull((app as WebServerApplicationContext).webServer)
                HttpClient.newHttpClient().use { client ->
                    val api = UsersTestHttp(client, server.port, app.getBean(ObjectMapper::class.java))
                    api.register("owner@example.com")
                    api.register("other@example.com")
                    val access = api.login("owner@example.com")
                    val other = api.login("other@example.com")
                    val guest = api.request("GET", "/cart", 200)["guestCartToken"].asString()
                    api.request("PUT", "/cart/items/$variant", 200, body = mapOf("quantity" to 60), guestCart = guest)
                    api.request("PUT", "/cart/items/$variant", 200, access, mapOf("quantity" to 40))
                    val credentials = mapOf("email" to "owner@example.com", "password" to "a strong users password", "guestCartToken" to guest)
                    val loggedIn = api.request("POST", "/auth/login", 200, body = credentials)
                    assertEquals("QUANTITY_LIMIT", loggedIn["cartMergeIssues"].first()["code"].asString())
                    api.request("POST", "/auth/login", 200, body = credentials)
                    api.request("GET", "/cart", 404, guestCart = guest)
                    assertEquals(99, api.request("GET", "/cart", 200, access)["items"].first()["quantity"].asInt())
                    assertEquals(0, api.request("GET", "/cart", 200, other)["items"].size())
                    api.request("DELETE", "/cart/items/$variant", 200, access)
                    assertEquals(0, api.request("GET", "/cart", 200, access)["items"].size())

                    api.request("PUT", "/me/wishlist/$product", 204, access)
                    api.request("PUT", "/me/wishlist/$product", 204, access)
                    assertEquals(1, api.request("GET", "/me/wishlist", 200, access).size())
                    assertEquals(0, api.request("GET", "/me/wishlist", 200, other).size())
                    api.request("DELETE", "/me/wishlist/$product", 204, other)
                    assertEquals(1, api.request("GET", "/me/wishlist", 200, access).size())
                    api.request("DELETE", "/me/wishlist/$product", 204, access)
                    assertEquals(0, api.request("GET", "/me/wishlist", 200, access).size())
                }
            }
        }
    }
}
