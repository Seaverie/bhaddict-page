package kh.bhaddict.catalog

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.scheduling.annotation.EnableScheduling
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component

@Component
@EnableScheduling
@ConditionalOnProperty(name = ["bhaddict.images.recovery-enabled"], matchIfMissing = true)
class ImageRecoveryJob(private val media: CatalogMedia) {
    @Scheduled(fixedDelay = 60_000)
    fun recover() = media.recover()
}
