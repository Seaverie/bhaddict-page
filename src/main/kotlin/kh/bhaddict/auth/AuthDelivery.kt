package kh.bhaddict.auth

import org.springframework.context.annotation.Profile
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Component
import java.nio.file.Files
import java.nio.file.Path
import java.util.UUID

fun interface SmsSender {
    fun send(phone: String, message: String)
}

fun interface ResetEmailSender {
    fun send(email: String, challenge: UUID, token: String, emailCode: String?)
}

class EmailDeliveryException(cause: Throwable? = null) : RuntimeException("Password reset email delivery failed", cause)

@Component
@Profile("(dev | postgres) & !prod")
class DevelopmentSmsSender(@Value("\${bhaddict.sms.dev-directory:build/dev-sms}") directory: String) : SmsSender {
    private val output = Path.of(directory).toAbsolutePath().normalize()

    override fun send(phone: String, message: String) {
        Files.createDirectories(output)
        Files.writeString(Files.createTempFile(output, "sms-", ".txt"), "$phone\n$message\n")
    }
}
