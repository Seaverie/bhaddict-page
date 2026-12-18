package kh.bhaddict.common

import org.springframework.beans.factory.config.BeanFactoryPostProcessor
import org.springframework.boot.ApplicationRunner
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.context.annotation.Profile
import org.springframework.core.env.Environment
import org.springframework.jdbc.core.JdbcTemplate
import java.net.URI

@Configuration(proxyBeanMethods = false)
@Profile("prod")
class ProductionSecurity {
    companion object {
        @JvmStatic
        @Bean
        fun productionTransport(env: Environment) = BeanFactoryPostProcessor { validateTransport(env) }
    }

    @Bean
    fun productionDatabaseRole(jdbc: JdbcTemplate) = ApplicationRunner {
        val safe = jdbc.queryForObject("""
            SELECT NOT (rolsuper OR rolcreatedb OR rolcreaterole OR rolreplication OR rolbypassrls)
                AND NOT has_schema_privilege(current_user, current_schema(), 'CREATE')
            FROM pg_roles WHERE rolname = current_user
        """.trimIndent(), Boolean::class.java)
        check(safe == true) { "Production runtime database role has elevated privileges." }
    }
}

internal fun validateTransport(env: Environment) {
    val postgres = env.getRequiredProperty("spring.datasource.url")
    val parameters = postgres.substringAfter('?', "").split('&')
    require(postgres.startsWith("jdbc:postgresql://") &&
        parameters.filter { it.startsWith("sslmode=", ignoreCase = true) } == listOf("sslmode=verify-full") &&
        parameters.none { it.startsWith("sslfactory", ignoreCase = true) || it.startsWith("sslhostnameverifier", ignoreCase = true) }) {
        "Production PostgreSQL requires sslmode=verify-full and the default TLS verifier."
    }
    val redis = runCatching { URI.create(env.getRequiredProperty("spring.data.redis.url")) }.getOrNull()
    require(redis?.scheme == "rediss" && redis.host != null) { "Production Redis requires a rediss URL." }
    val origins = env.getProperty("bhaddict.auth.cors-origins").orEmpty().split(',').map(String::trim).filter(String::isNotEmpty)
    require(origins.all { origin ->
        val uri = runCatching { URI.create(origin) }.getOrNull()
        uri?.scheme == "https" && uri.host != null && uri.rawUserInfo == null && uri.rawPath.isNullOrEmpty() &&
            uri.rawQuery == null && uri.rawFragment == null
    }) { "Production CORS requires exact HTTPS origins." }
    require(env.getProperty("server.ssl.enabled", Boolean::class.java, false)) { "Production HTTPS is required." }
    require(listOf("starttls.enable", "starttls.required", "ssl.checkserveridentity").all {
        env.getProperty("spring.mail.properties.mail.smtp.$it", Boolean::class.java, false)
    }) { "Production SMTP requires STARTTLS and hostname verification." }
    require(env.getRequiredProperty("spring.datasource.username") != env.getRequiredProperty("spring.flyway.user")) {
        "Use separate application and migration database roles."
    }
}
