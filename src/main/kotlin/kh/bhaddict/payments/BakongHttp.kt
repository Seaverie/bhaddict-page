package kh.bhaddict.payments

import org.springframework.stereotype.Component
import tools.jackson.core.JacksonException
import tools.jackson.databind.DeserializationFeature
import tools.jackson.databind.JsonNode
import tools.jackson.databind.ObjectMapper
import java.io.IOException
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.ByteBuffer
import java.time.Duration
import java.util.concurrent.ExecutionException
import java.util.concurrent.Flow
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

internal data class BakongReply(val status: Int, val body: JsonNode)

@Component
class BakongHttp(
    private val settings: BakongSettings, private val mapper: ObjectMapper, private val budget: BakongBudget? = null
) {
    private val client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build()

    internal fun check(md5: String, token: String): BakongReply? =
        post("/v1/check_transaction_by_md5", mapOf("md5" to md5), token)

    internal fun checkList(md5s: List<String>, token: String): BakongReply? {
        require(md5s.size in 1..50)
        return post("/v1/check_transaction_by_md5_list", md5s, token)
    }

    internal fun renew(): String? {
        if (settings.email.isBlank()) return null
        val reply = post("/v1/renew_token", mapOf("email" to settings.email), null) ?: return null
        return reply.body["data"]?.get("token")?.asString("")?.takeIf {
            reply.status == 200 && reply.body["responseCode"]?.asInt(-1) == 0 && it.isNotBlank()
        }
    }

    private fun post(path: String, body: Any, token: String?): BakongReply? {
        val uri = URI.create(settings.baseUrl.trimEnd('/') + path)
        require(uri.scheme == "https") { "Bakong API must use HTTPS" }
        val request = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(10))
            .header("Content-Type", "application/json").header("Accept", "application/json")
        if (token != null) request.header("Authorization", "Bearer $token")
        val message = request.POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(body))).build()
        budget?.reserve()
        val pending = client.sendAsync(
            message,
            HttpResponse.BodyHandler { LimitedBody() }
        )
        return try {
            val reply = pending.get(10, TimeUnit.SECONDS)
            val parsed = try {
                mapper.reader().with(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS).readTree(reply.body())
            } catch (_: JacksonException) {
                mapper.createObjectNode()
            }
            if (budget != null && parsed["errorCode"]?.asInt(-1) == 17) {
                throw BakongQuotaExceeded(budget.rejected())
            }
            BakongReply(reply.statusCode(), parsed)
        } catch (_: ExecutionException) {
            null
        } catch (_: TimeoutException) {
            pending.cancel(true)
            null
        } catch (_: InterruptedException) {
            pending.cancel(true)
            Thread.currentThread().interrupt()
            null
        }
    }

    private class LimitedBody(
        private val delegate: HttpResponse.BodySubscriber<ByteArray> = HttpResponse.BodySubscribers.ofByteArray()
    ) : HttpResponse.BodySubscriber<ByteArray> by delegate {
        private lateinit var subscription: Flow.Subscription
        private var received = 0L

        override fun onSubscribe(subscription: Flow.Subscription) {
            this.subscription = subscription
            delegate.onSubscribe(subscription)
        }

        override fun onNext(items: List<ByteBuffer>) {
            received += items.sumOf { it.remaining().toLong() }
            if (received > 131_072) {
                delegate.onError(IOException("Bakong response exceeds size limit"))
                subscription.cancel()
            } else {
                delegate.onNext(items)
            }
        }
    }
}
