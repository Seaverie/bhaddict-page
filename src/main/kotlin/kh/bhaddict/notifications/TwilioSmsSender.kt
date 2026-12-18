package kh.bhaddict.notifications

import kh.bhaddict.auth.SmsSender
import kh.bhaddict.common.ApiFailure
import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Profile
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Component
import java.io.IOException
import java.net.URI
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.charset.StandardCharsets.UTF_8
import java.time.Duration
import java.util.Base64

@Component
@Profile("prod")
class TwilioSmsSender(
    @param:Value("\${bhaddict.notifications.twilio-account:}") private val account: String,
    @param:Value("\${bhaddict.notifications.twilio-token:}") private val token: String,
    @param:Value("\${bhaddict.notifications.twilio-service:}") private val service: String
) : SmsSender {
    private val client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build()

    override fun send(phone: String, message: String) {
        val request = request(phone, message)
        try {
            val response = client.send(request, HttpResponse.BodyHandlers.discarding())
            if (response.statusCode() != 201) throw unavailable()
        } catch (_: IOException) {
            throw unavailable()
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            throw unavailable()
        }
    }

    internal fun request(phone: String, message: String): HttpRequest {
        if (!ACCOUNT.matches(account) || !SERVICE.matches(service) || token.isBlank()) throw unavailable()
        val credential = Base64.getEncoder().encodeToString("$account:$token".toByteArray(UTF_8))
        val form = mapOf("To" to phone, "Body" to message, "MessagingServiceSid" to service)
            .entries.joinToString("&") { (key, value) -> "$key=${URLEncoder.encode(value, UTF_8)}" }
        return HttpRequest.newBuilder(URI.create("https://api.twilio.com/2010-04-01/Accounts/$account/Messages.json"))
            .timeout(Duration.ofSeconds(10))
            .header("Authorization", "Basic $credential")
            .header("Content-Type", "application/x-www-form-urlencoded")
            .POST(HttpRequest.BodyPublishers.ofString(form))
            .build()
    }

    private fun unavailable() =
        ApiFailure(HttpStatus.SERVICE_UNAVAILABLE, "SMS_UNAVAILABLE", "SMS delivery is temporarily unavailable.")

    private companion object {
        val ACCOUNT = Regex("AC[0-9a-fA-F]{32}")
        val SERVICE = Regex("MG[0-9a-fA-F]{32}")
    }
}
