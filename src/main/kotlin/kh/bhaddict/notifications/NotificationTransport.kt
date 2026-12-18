package kh.bhaddict.notifications

import kh.bhaddict.auth.SmsSender
import org.springframework.beans.factory.annotation.Value
import org.springframework.mail.SimpleMailMessage
import org.springframework.mail.javamail.JavaMailSender
import org.springframework.stereotype.Component
import tools.jackson.databind.ObjectMapper
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration

enum class NotificationChannel { EMAIL, SMS, TELEGRAM }
enum class NotificationState { PENDING, SENT, FAILED }

data class OutboundNotification(
    val channel: NotificationChannel, val recipient: String, val subject: String, val message: String
)

fun interface NotificationTransport {
    fun send(notification: OutboundNotification)
}

@Component
class ConfiguredNotificationTransport(
    private val smtp: JavaMailSender, private val sms: SmsSender, private val mapper: ObjectMapper,
    @param:Value("\${bhaddict.auth.smtp-from:}") private val from: String,
    @param:Value("\${bhaddict.notifications.telegram-token:}") private val botToken: String,
    @param:Value("\${bhaddict.notifications.telegram-chat:}") private val chatId: String
) : NotificationTransport {
    private val client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build()

    override fun send(notification: OutboundNotification) {
        when (notification.channel) {
            NotificationChannel.EMAIL -> sendMail(notification)
            NotificationChannel.SMS -> sms.send(notification.recipient, notification.message)
            NotificationChannel.TELEGRAM -> sendTelegram(notification)
        }
    }

    private fun sendMail(notification: OutboundNotification) {
        check(from.isNotBlank())
        val message = SimpleMailMessage().apply {
            setFrom(from)
            setTo(notification.recipient)
            subject = notification.subject
            text = notification.message
        }
        smtp.send(message)
    }

    private fun sendTelegram(notification: OutboundNotification) {
        check(botToken.matches(Regex("[0-9]+:[A-Za-z0-9_-]+")) && chatId.isNotBlank())
        val payload = mapper.writeValueAsString(mapOf("chat_id" to chatId, "text" to notification.message))
        val request = HttpRequest.newBuilder(URI.create("https://api.telegram.org/bot$botToken/sendMessage"))
            .timeout(Duration.ofSeconds(10)).header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(payload)).build()
        val response = client.send(request, HttpResponse.BodyHandlers.ofString())
        check(response.statusCode() == 200 && mapper.readTree(response.body()).get("ok")?.asBoolean(false) == true)
    }
}
