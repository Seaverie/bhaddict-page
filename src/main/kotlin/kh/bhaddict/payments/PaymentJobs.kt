package kh.bhaddict.payments

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.context.annotation.Configuration
import org.springframework.scheduling.annotation.EnableScheduling
import org.springframework.scheduling.annotation.Scheduled

@Configuration
@EnableScheduling
@ConditionalOnProperty(prefix = "bhaddict.payments", name = ["jobs-enabled"], havingValue = "true", matchIfMissing = true)
class PaymentJobs(private val payments: PaymentService, private val credentials: BakongCredentials) {
    @Scheduled(fixedDelayString = "\${bhaddict.payments.poll-delay-ms:3000}")
    fun poll() {
        repeat(12) { if (!payments.pollBatch()) return }
    }

    @Scheduled(fixedDelayString = "\${bhaddict.payments.renew-delay-ms:60000}")
    fun renew() {
        credentials.rotateStoredToken()
        credentials.renewIfNeeded()
    }
}
