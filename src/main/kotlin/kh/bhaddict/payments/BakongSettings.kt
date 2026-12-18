package kh.bhaddict.payments

import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Configuration
import java.time.Duration

@Configuration
@EnableConfigurationProperties(BakongSettings::class)
class BakongConfiguration

enum class BakongAccountType { INDIVIDUAL, MERCHANT }

@ConfigurationProperties("bhaddict.bakong")
class BakongSettings(
    val baseUrl: String = "https://api-bakong.nbc.gov.kh",
    val token: String = "",
    val email: String = "",
    val accountId: String = "",
    val accountType: BakongAccountType? = null,
    val merchantName: String = "Bhaddict",
    val merchantCity: String = "PHNOM PENH",
    val merchantId: String = "",
    val acquiringBank: String = "",
    val credentialKey: String = "",
    val autoConfirmLate: Boolean = false,
    val clockTolerance: Duration = Duration.ofSeconds(2),
    val dailyRequestBudget: Int = 80,
    val bulkLookupEnabled: Boolean = true
) {
    init {
        require(!clockTolerance.isNegative && clockTolerance <= Duration.ofSeconds(5))
        require(dailyRequestBudget in 1..100)
    }
}
