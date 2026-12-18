package kh.bhaddict

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.springframework.boot.web.server.context.WebServerApplicationContext
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration

class ApplicationHealthTest {
    @Test
    fun `application serves readiness and liveness probes`() {
        TestPostgres.start().use { database ->
            authTestApp(database.url, database.user, database.password).use { context ->
                val server = checkNotNull((context as WebServerApplicationContext).webServer)
                val port = server.port

                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build().use { client ->
                    for (probe in listOf("readiness", "liveness")) {
                        val request = HttpRequest.newBuilder(
                            URI.create("http://127.0.0.1:$port/actuator/health/$probe")
                        ).timeout(Duration.ofSeconds(5)).GET().build()
                        val response = client.send(request, HttpResponse.BodyHandlers.ofString())
                        assertEquals(200, response.statusCode(), response.body())
                        assertEquals("""{"status":"UP"}""", response.body())
                    }
                }
            }
        }
    }
}
