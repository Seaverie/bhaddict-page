package kh.bhaddict.auth

import org.springframework.beans.factory.annotation.Value
import org.springframework.mail.MailException
import org.springframework.mail.SimpleMailMessage
import org.springframework.mail.javamail.JavaMailSender
import org.springframework.stereotype.Component
import java.util.UUID

@Component
class SmtpResetEmailSender(
    private val mail: JavaMailSender,
    @param:Value("\${bhaddict.auth.smtp-from:}") private val from: String
) : ResetEmailSender {
    override fun send(email: String, challenge: UUID, token: String, emailCode: String?) {
        if (from.isBlank()) throw EmailDeliveryException()
        val message = SimpleMailMessage().apply {
            setFrom(from)
            setTo(email)
            subject = "Bhaddict password reset"
            val codeInstructions = emailCode?.let { "Verification code: $it" } ?: "Enter the verification code sent to your verified phone."
            text = "Use this challenge, token and verification code in the Bhaddict password reset form.\n\n" +
                "Challenge: $challenge\nToken: $token\n$codeInstructions\n\nThe request expires in 20 minutes."
        }
        try {
            mail.send(message)
        } catch (exception: MailException) {
            throw EmailDeliveryException(exception)
        }
    }
}
