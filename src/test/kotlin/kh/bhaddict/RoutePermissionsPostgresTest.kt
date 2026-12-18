package kh.bhaddict

import kh.bhaddict.auth.AccountRepository
import kh.bhaddict.auth.AuthService
import kh.bhaddict.auth.AuthTokens
import kh.bhaddict.auth.Credentials
import kh.bhaddict.auth.Role
import kh.bhaddict.auth.RouteAccess
import kh.bhaddict.auth.RouteAccessPolicy
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.springframework.boot.web.server.context.WebServerApplicationContext
import tools.jackson.databind.ObjectMapper
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.util.UUID

class RoutePermissionsPostgresTest {
    @Test
    fun `every OpenAPI operation has a rule and enforces it for all four callers`() {
        TestPostgres.start().use { pg ->
            authTestApp(pg.url, pg.user, pg.password).use { app ->
                val port = checkNotNull((app as WebServerApplicationContext).webServer).port
                val policy = app.getBean(RouteAccessPolicy::class.java)
                val accounts = app.getBean(AccountRepository::class.java)
                val auth = app.getBean(AuthService::class.java)
                val tokens = app.getBean(AuthTokens::class.java)
                val callers = Role.entries.associateWith { role ->
                    val id = auth.register(Credentials("${role.name.lowercase()}-route@example.invalid", "a strong password")).id
                    val account = accounts.findById(id).orElseThrow()
                    account.role = role
                    tokens.access(accounts.saveAndFlush(account))
                }
                HttpClient.newHttpClient().use { client ->
                    fun request(method: String, path: String, token: String?): HttpResponse<String> {
                        val builder = HttpRequest.newBuilder(URI.create("http://127.0.0.1:$port$path"))
                            .timeout(Duration.ofSeconds(10))
                        if (token != null) builder.header("Authorization", "Bearer $token")
                        val body = if (method in setOf("POST", "PUT", "PATCH")) {
                            builder.header("Content-Type", "application/json")
                            HttpRequest.BodyPublishers.ofString("{}")
                        } else HttpRequest.BodyPublishers.noBody()
                        return client.send(builder.method(method, body).build(), HttpResponse.BodyHandlers.ofString())
                    }

                    val spec = request("GET", "/v3/api-docs", null)
                    assertEquals(200, spec.statusCode())
                    val paths = app.getBean(ObjectMapper::class.java).readTree(spec.body())["paths"]
                    val declared = policy.rules.associateBy { it.method to it.openApiPath }
                    val documented = paths.properties().flatMap { (path, operations) ->
                        operations.properties().filter { it.key in HTTP_METHODS }.map { (method, _) -> method.uppercase() to path }
                    }.toSet()
                    assertEquals(emptySet<Pair<String, String>>(), documented - declared.keys, "OpenAPI operations missing access rules")
                    assertEquals(emptySet<Pair<String, String>>(), declared.keys - documented, "Access rules without OpenAPI operations")

                    val missing = UUID.randomUUID().toString()
                    val roles = listOf(null, Role.CUSTOMER, Role.STAFF, Role.ADMIN)
                    for ((method, pattern) in documented) {
                        val access = declared.getValue(method to pattern).access
                        assertEquals(access.name.lowercase(), paths[pattern][method.lowercase()]["x-bhaddict-access"].asString())
                        val path = Regex("\\{([^}]+)}").replace(pattern) { match ->
                            when (match.groupValues[1]) {
                                "kind" -> "categories"
                                "zone" -> "PHNOM_PENH"
                                else -> missing
                            }
                        }
                        for (role in roles) {
                            val allowed = when (access) {
                                RouteAccess.PUBLIC, RouteAccess.OWNER -> true
                                RouteAccess.ACCOUNT -> role != null
                                RouteAccess.STAFF -> role in listOf(Role.STAFF, Role.ADMIN)
                                RouteAccess.ADMIN -> role == Role.ADMIN
                            }
                            val status = request(method, path, role?.let(callers::getValue)).statusCode()
                            val label = "$method $pattern as ${role ?: "anonymous"}"
                            if (allowed) assertFalse(status in listOf(401, 403, 405) || status >= 500, "$label returned $status")
                            else assertEquals(if (role == null) 401 else 403, status, label)
                        }
                    }
                    assertEquals(200, request("GET", "/actuator/health/readiness", null).statusCode())
                    assertTrue(request("GET", "/actuator/health", null).statusCode() in setOf(200, 503))
                    for (role in roles) {
                        val token = role?.let(callers::getValue)
                        val denied = if (role == null) 401 else 403
                        assertEquals(if (role == Role.ADMIN) 200 else denied, request("GET", "/actuator/metrics", token).statusCode())
                        assertEquals(denied, request("GET", "/actuator/env", token).statusCode())
                    }
                }
            }
        }
    }

    private companion object {
        val HTTP_METHODS = setOf("get", "post", "put", "patch", "delete", "head", "options", "trace")
    }
}
