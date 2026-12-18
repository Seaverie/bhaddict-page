package kh.bhaddict

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test
import org.springframework.boot.web.server.context.WebServerApplicationContext
import org.springframework.jdbc.core.JdbcTemplate
import tools.jackson.databind.JsonNode
import tools.jackson.databind.ObjectMapper
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.util.UUID

class UsersPostgresTest {
    @Test
    fun `profiles and address ownership are enforced on the public API`() {
        TestPostgres.start().use { database ->
            authTestApp(database.url, database.user, database.password).use { app ->
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build().use { client ->
                    val port = checkNotNull((app as WebServerApplicationContext).webServer).port
                    val api = UsersTestHttp(client, port, app.getBean(ObjectMapper::class.java))
                    val administrator = api.register("admin@example.com")
                    app.getBean(JdbcTemplate::class.java).update(
                        "update account set role = 'ADMIN' where id = ?", UUID.fromString(administrator["id"].asString())
                    )
                    val admin = api.login("admin@example.com")
                    api.register("owner@example.com")
                    api.register("another@example.com")
                    val owner = api.login("owner@example.com")
                    val other = api.login("another@example.com")

                    api.request("GET", "/me", 401)
                    val profile = api.request("PATCH", "/me", 200, owner, mapOf("displayName" to "សុភា", "language" to "km"))
                    assertEquals("សុភា", profile["displayName"].asString())
                    assertEquals("km", api.request("GET", "/me", 200, owner)["language"].asString())
                    assertEquals("en", api.request("GET", "/me", 200, other)["language"].asString())

                    val provinceInput = mapOf("level" to "PROVINCE", "code" to "12", "nameEn" to "Phnom Penh", "nameKm" to "ភ្នំពេញ")
                    api.request("POST", "/admin/locations", 403, owner, provinceInput)
                    val province = api.request("POST", "/admin/locations", 201, admin, provinceInput)["id"].asString()
                    val district = api.request("POST", "/admin/locations", 201, admin, mapOf(
                        "parentId" to province, "level" to "DISTRICT", "code" to "1201",
                        "nameEn" to "Chamkar Mon", "nameKm" to "ចំការមន"
                    ))["id"].asString()
                    val commune = api.request("POST", "/admin/locations", 201, admin, mapOf(
                        "parentId" to district, "level" to "COMMUNE", "code" to "120101",
                        "nameEn" to "Tonle Bassac", "nameKm" to "ទន្លេបាសាក់"
                    ))["id"].asString()
                    val child = api.request("GET", "/locations?parentId=$district", 200).first()
                    assertEquals(commune, child["id"].asString())

                    val address = mapOf(
                        "provinceId" to province, "districtId" to district, "communeId" to commune,
                        "recipientName" to "សុភា", "recipientPhone" to "+85512345678", "addressLine" to "Street 21"
                    )
                    api.request("POST", "/me/addresses", 400, owner, address + ("districtId" to province))
                    val first = api.request("POST", "/me/addresses", 201, owner, address)["id"].asString()
                    val second = api.request("POST", "/me/addresses", 201, owner,
                        address + ("addressLine" to "Street 23"))["id"].asString()
                    assertEquals(2, api.request("GET", "/me/addresses", 200, owner).size())
                    assertEquals(0, api.request("GET", "/me/addresses", 200, other).size())

                    api.request("GET", "/me/addresses/$first", 404, other)
                    api.request("PATCH", "/me/addresses/$first", 404, other, address)
                    api.request("DELETE", "/me/addresses/$first", 404, other)
                    val updated = api.request("PATCH", "/me/addresses/$first", 200, owner,
                        address + ("addressLine" to "Street 25"))
                    assertEquals("Street 25", updated["addressLine"].asString())
                    api.request("DELETE", "/me/addresses/$first", 204, owner)
                    val remaining = api.request("GET", "/me/addresses", 200, owner)
                    assertEquals(1, remaining.size())
                    assertEquals(second, remaining.first()["id"].asString())
                    assertFalse(profile.has("passwordHash"))
                }
            }
        }
    }
}

class UsersTestHttp(private val client: HttpClient, private val port: Int, private val mapper: ObjectMapper) {
    private val password = "a strong users password"

    fun register(email: String) = request("POST", "/auth/register", 201, body = mapOf("email" to email, "password" to password))

    fun login(email: String): String = request("POST", "/auth/login", 200,
        body = mapOf("email" to email, "password" to password))["accessToken"].asString()

    fun request(
        method: String, path: String, status: Int, access: String? = null,
        body: Map<String, Any?>? = null, guestCart: String? = null
    ): JsonNode {
        val builder = HttpRequest.newBuilder(URI.create("http://127.0.0.1:$port/api/v1$path"))
            .timeout(Duration.ofSeconds(10))
        if (access != null) builder.header("Authorization", "Bearer $access")
        if (guestCart != null) builder.header("X-Guest-Cart", guestCart)
        val publisher = if (body == null) HttpRequest.BodyPublishers.noBody() else {
            builder.header("Content-Type", "application/json")
            HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(body))
        }
        val response = client.send(builder.method(method, publisher).build(), HttpResponse.BodyHandlers.ofString())
        assertEquals(status, response.statusCode(), response.body())
        return mapper.readTree(response.body().ifBlank { "{}" })
    }
}
