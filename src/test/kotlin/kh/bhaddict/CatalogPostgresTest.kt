package kh.bhaddict

import kh.bhaddict.catalog.CatalogMedia
import kh.bhaddict.common.ApiFailure
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.springframework.boot.web.server.context.WebServerApplicationContext
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.mock.web.MockMultipartFile
import tools.jackson.databind.ObjectMapper
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.math.BigDecimal
import java.net.http.HttpClient
import java.util.UUID
import javax.imageio.ImageIO

class CatalogPostgresTest {
    @Test
    fun `catalog supports bilingual taxonomy SKUs validated media and archival`() {
        TestPostgres.start().use { database ->
            authTestApp(database.url, database.user, database.password).use { app ->
                HttpClient.newHttpClient().use { client ->
                    val port = checkNotNull((app as WebServerApplicationContext).webServer).port
                    val api = UsersTestHttp(client, port, app.getBean(ObjectMapper::class.java))
                    val owner = api.register("catalog-admin@example.com")
                    app.getBean(JdbcTemplate::class.java).update(
                        "update account set role = 'ADMIN' where id = ?", UUID.fromString(owner["id"].asString())
                    )
                    val token = api.login("catalog-admin@example.com")

                    fun term(route: String, slug: String, en: String, km: String) =
                        api.request("POST", "/admin/$route", 201, token, mapOf("slug" to slug, "nameEn" to en, "nameKm" to km))
                            .get("id").asString()

                    val category = term("categories", "tops", "Tops", "អាវ")
                    val size = term("sizes", "m", "M", "M")
                    val color = term("colors", "black", "Black", "ខ្មៅ")
                    val brand = term("brands", "bhaddict", "Bhaddict", "Bhaddict")
                    val collection = term("collections", "daily", "Daily", "ប្រចាំថ្ងៃ")
                    val sizeGuide = term("size-guides", "basic", "Size guide", "តារាងទំហំ")
                    assertEquals("អាវ", api.request("GET", "/categories/$category", 200)["nameKm"].asString())
                    val input = mapOf("slug" to "black-shirt", "nameEn" to "Black T-shirt", "nameKm" to "អាវយឺតពណ៌ខ្មៅ",
                        "descriptionEn" to "Cotton", "descriptionKm" to "កប្បាស", "categoryIds" to listOf(category),
                        "collectionIds" to listOf(collection), "brandId" to brand, "sizeGuideId" to sizeGuide, "active" to true)
                    val product = api.request("POST", "/admin/products", 201, token, input)["id"].asString()
                    val variant = mapOf("sizeId" to size, "colorId" to color, "sku" to "SHIRT-M-BLK", "priceUsd" to BigDecimal("12.50"))
                    val savedVariant = api.request("POST", "/admin/products/$product/variants", 201, token, variant)
                    api.request("POST", "/admin/products/$product/variants", 409, token, variant + ("sku" to "OTHER-SKU"))
                    val storefront = api.request("GET", "/products/black-shirt", 200)
                    assertEquals(0, BigDecimal("12.50").compareTo(storefront["variants"].first()["priceUsd"].decimalValue()))
                    assertEquals(1, api.request("GET", "/products?sizePerPage=1", 200)["items"].size())
                    assertEquals(0, BigDecimal("50000").compareTo(storefront["variants"].first()["priceKhr"].decimalValue()))
                    api.request("POST", "/admin/exchange-rates", 201, token, mapOf("khrPerUsd" to "4004.0000"))
                    val converted = api.request("GET", "/products?sizePerPage=1", 200)["items"].first()
                    assertEquals(0, BigDecimal("50100").compareTo(converted["minPriceKhr"].decimalValue()))
                    assertEquals(0, BigDecimal("12.50").compareTo(converted["minPriceUsd"].decimalValue()))
                    val detail = api.request("GET", "/products/black-shirt", 200)["variants"].first()
                    assertEquals(0, BigDecimal("50100").compareTo(detail["priceKhr"].decimalValue()))
                    val variantId = UUID.fromString(savedVariant["id"].asString())
                    app.getBean(kh.bhaddict.inventory.InventoryService::class.java).adjust(
                        variantId, 3, UUID.fromString(owner["id"].asString()), "Catalog cache fixture")
                    assertEquals(3, api.request("GET", "/products/black-shirt", 200)["variants"].first()["availableStock"].asInt())
                    api.request("PATCH", "/admin/products/$product", 200, token, mapOf("nameEn" to "Updated black T-shirt"))
                    assertEquals("Updated black T-shirt", api.request("GET", "/products/black-shirt", 200)["nameEn"].asString())
                    assertEquals("Updated black T-shirt", api.request("GET", "/products", 200)["items"].first()["nameEn"].asString())

                    val media = app.getBean(CatalogMedia::class.java)
                    val bad = MockMultipartFile("file", "pretend.png", "image/png", byteArrayOf(1, 2, 3))
                    assertThrows(ApiFailure::class.java) { media.upload(UUID.fromString(product), bad, "Front", "ខាងមុខ") }
                    val png = ByteArrayOutputStream().apply { ImageIO.write(BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB), "png", this) }
                    val wide = ByteArrayOutputStream().apply { ImageIO.write(BufferedImage(4001, 1, BufferedImage.TYPE_INT_RGB), "png", this) }
                    val oversize = MockMultipartFile("file", "large.png", "image/png", ByteArray(5 * 1024 * 1024 + 1))
                    val dimensions = MockMultipartFile("file", "wide.png", "image/png", wide.toByteArray())
                    listOf(oversize, dimensions).forEach {
                        assertThrows(ApiFailure::class.java) { media.upload(UUID.fromString(product), it, "Front", "Front") }
                    }
                    val file = MockMultipartFile("file", "../shirt.exe", "image/png", png.toByteArray())
                    val image = media.upload(UUID.fromString(product), file, "Front", "ខាងមុខ")
                    assertEquals(image.url, api.request("GET", "/products/black-shirt", 200)["images"].first()["url"].asString())
                    assertTrue(image.url.endsWith(".png") && !image.url.contains("shirt.exe"))
                    assertEquals(1, app.getBean(AuthTestDelivery::class.java).images.size)
                    api.request("DELETE", "/admin/products/$product/images/${image.id}", 204, token)
                    assertEquals(0, app.getBean(AuthTestDelivery::class.java).images.size)

                    val storage = app.getBean(AuthTestDelivery::class.java)
                    val clock = app.getBean(AdjustableClock::class.java)
                    val productId = UUID.fromString(product)
                    storage.failImageUpload.set(true)
                    assertThrows(IllegalStateException::class.java) { media.upload(productId, file, "Front", "Front") }
                    assertTrue(media.list(productId).isEmpty())
                    assertEquals(1, storage.images.size)
                    media.recover()
                    assertTrue(storage.images.isEmpty())

                    val failedDelete = media.upload(productId, file, "Front", "Front")
                    storage.failImageDelete.set(true)
                    assertThrows(IllegalStateException::class.java) { media.remove(productId, failedDelete.id) }
                    assertTrue(media.list(productId).isEmpty())
                    clock.advance(java.time.Duration.ofSeconds(61))
                    media.recover()
                    assertTrue(storage.images.isEmpty())

                    val abandoned = media.upload(productId, file, "Front", "Front")
                    app.getBean(JdbcTemplate::class.java).update(
                        "UPDATE product_image SET status = 'PENDING', created_at = now() - interval '16 minutes' WHERE id = ?", abandoned.id
                    )
                    media.recover()
                    media.recover()
                    assertTrue(storage.images.isEmpty())

                    api.request("DELETE", "/admin/products/$product/variants/${savedVariant["id"].asString()}", 204, token)
                    assertEquals(0, api.request("GET", "/products/black-shirt", 200)["variants"].size())
                    api.request("DELETE", "/admin/products/$product", 204, token)
                    api.request("GET", "/products/black-shirt", 404)
                }
            }
        }
    }
}
