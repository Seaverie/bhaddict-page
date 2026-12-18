package kh.bhaddict

import kh.bhaddict.auth.AuthService
import kh.bhaddict.auth.Credentials
import kh.bhaddict.auth.LoginRequest
import kh.bhaddict.cart.CartService
import kh.bhaddict.users.UserService
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.springframework.boot.web.server.context.WebServerApplicationContext
import org.springframework.context.ConfigurableApplicationContext
import tools.jackson.databind.ObjectMapper
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Path
import java.util.Locale
import java.util.UUID

class CatalogPerformanceTest {
    @Test
    fun `warm checkout reads on SQLite dev`(@TempDir directory: Path) {
        val url = "jdbc:sqlite:${directory.resolve("performance.sqlite")}?foreign_keys=on&journal_mode=WAL&transaction_mode=IMMEDIATE"
        authTestApp(url, "", "", "--spring.profiles.active=dev,test").use { measure(it, "SQLite") }
    }

    @Test
    fun `warm checkout reads on PostgreSQL`() {
        TestPostgres.start().use { database ->
            authTestApp(database.url, database.user, database.password, "--spring.profiles.active=postgres,test")
                .use { measure(it, "PostgreSQL") }
        }
    }

    private fun measure(app: ConfigurableApplicationContext, database: String) {
        val port = checkNotNull((app as WebServerApplicationContext).webServer).port
        val auth = app.getBean(AuthService::class.java)
        val input = Credentials("performance@example.invalid", "a strong fixture password")
        val account = auth.register(input).id
        val access = auth.login(LoginRequest(input.email, input.password)).accessToken
        app.getBean(CartService::class.java).put(account, null, UUID.fromString("b0030000-0000-4000-8000-000000000001"), 1)
        val users = app.getBean(UserService::class.java)
        val province = users.locations(null).single { it.code == "12" }
        val district = users.locations(province.id).single { it.code == "1201" }
        val commune = users.locations(district.id).single { it.code == "120101" }
        val quote = app.getBean(ObjectMapper::class.java).writeValueAsString(mapOf(
            "currency" to "USD", "address" to mapOf(
                "provinceId" to province.id, "districtId" to district.id, "communeId" to commune.id,
                "recipientName" to "Fixture", "recipientPhone" to "+85512345678", "addressLine" to "Street 21"
            )
        ))
        HttpClient.newHttpClient().use { client ->
            for (path in listOf("/products", "/products/black-cotton-t-shirt", "/cart", "/checkout/quote")) {
                val request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:$port/api/v1$path")).apply {
                    if (!path.startsWith("/products")) header("Authorization", "Bearer $access")
                    if (path == "/checkout/quote") header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(quote))
                }.build()
                fun sample(): Double {
                    val started = System.nanoTime()
                    val response = client.send(request, HttpResponse.BodyHandlers.discarding())
                    val elapsed = (System.nanoTime() - started) / 1_000_000.0
                    assertEquals(200, response.statusCode(), path)
                    return elapsed
                }
                repeat(12) { sample() }
                val sorted = List(if (path == "/checkout/quote") 18 else 30) { sample() }.sorted()
                val median = (sorted[sorted.size / 2 - 1] + sorted[sorted.size / 2]) / 2
                val p95 = sorted[kotlin.math.ceil(sorted.size * 0.95).toInt() - 1]
                println(String.format(Locale.ROOT, "PERF %s %s p50=%.2fms p95=%.2fms", database, path, median, p95))
                if (path.startsWith("/products")) {
                    assertTrue(p95 < 100, "$database $path warm p95 was $p95 ms (limit 100 ms)")
                }
            }
        }
    }
}
