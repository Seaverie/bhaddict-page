package kh.bhaddict.notifications

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.context.annotation.Configuration
import org.springframework.http.HttpStatus
import org.springframework.scheduling.annotation.EnableScheduling
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.*
import java.util.UUID

@Configuration
@EnableScheduling
@ConditionalOnProperty(prefix = "bhaddict.notifications", name = ["jobs-enabled"], havingValue = "true", matchIfMissing = true)
class NotificationJobs(private val notifications: NotificationService) {
    @Scheduled(fixedDelayString = "\${bhaddict.notifications.delay-ms:5000}")
    fun drain() {
        for (index in 1..25) if (!notifications.materializeOne()) break
        repeat(25) { if (!notifications.dispatchOne()) return }
    }
}

@RestController
@RequestMapping("/api/v1/admin/notifications")
@PreAuthorize("hasRole('ADMIN')")
class NotificationController(private val notifications: NotificationService) {
    @GetMapping
    fun list() = notifications.list()

    @PostMapping("/{id}/retry")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun retry(@PathVariable id: UUID) = notifications.retry(id)
}
