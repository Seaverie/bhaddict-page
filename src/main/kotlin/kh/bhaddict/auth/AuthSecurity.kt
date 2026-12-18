package kh.bhaddict.auth

import kh.bhaddict.common.ApiErrors
import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.http.HttpStatus
import org.springframework.security.authentication.AbstractAuthenticationToken
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity
import org.springframework.security.config.annotation.web.builders.HttpSecurity
import org.springframework.security.config.http.SessionCreationPolicy
import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.security.oauth2.core.OAuth2Error
import org.springframework.security.oauth2.core.OAuth2TokenValidator
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult
import org.springframework.security.oauth2.jose.jws.MacAlgorithm
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.security.oauth2.jwt.JwtDecoder
import org.springframework.security.oauth2.jwt.JwtIssuerValidator
import org.springframework.security.oauth2.jwt.JwtTypeValidator
import org.springframework.security.oauth2.jwt.JwtValidators
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken
import org.springframework.security.web.SecurityFilterChain
import org.springframework.web.cors.CorsConfiguration
import org.springframework.web.cors.UrlBasedCorsConfigurationSource
import tools.jackson.databind.ObjectMapper
import java.time.Clock
import java.util.UUID

@Configuration
@EnableMethodSecurity
class AuthSecurity {
    @Bean
    fun clock(): Clock = Clock.systemUTC()

    @Bean
    fun passwordEncoder(): PasswordEncoder = BCryptPasswordEncoder(12)

    @Bean
    fun jwtDecoder(tokens: AuthTokens): JwtDecoder =
        NimbusJwtDecoder.withSecretKey(tokens.signingKey).macAlgorithm(MacAlgorithm.HS256).validateType(false)
            .build().apply {
                setJwtValidator(JwtValidators.createDefaultWithValidators(
                    JwtTypeValidator("at+jwt"),
                    JwtIssuerValidator(AuthTokens.ISSUER),
                    OAuth2TokenValidator<Jwt> { jwt ->
                        if (jwt.audience?.contains(AuthTokens.AUDIENCE) == true &&
                            jwt.expiresAt != null && jwt.issuedAt != null
                        ) OAuth2TokenValidatorResult.success()
                        else OAuth2TokenValidatorResult.failure(OAuth2Error("invalid_token"))
                    }
                ))
            }

    @Bean
    fun security(
        http: HttpSecurity, mapper: ObjectMapper, accounts: AccountRepository,
        @Value("\${bhaddict.auth.cors-origins:}") origins: String,
        environment: org.springframework.core.env.Environment, routeAccess: RouteAccessPolicy
    ): SecurityFilterChain {
        val cors = UrlBasedCorsConfigurationSource()
        cors.registerCorsConfiguration("/api/**", CorsConfiguration().apply {
            allowedOrigins = origins.split(',').map(String::trim).filter(String::isNotEmpty)
            allowedMethods = listOf("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS")
            allowedHeaders = listOf("Authorization", "Content-Type", "Idempotency-Key", "Accept-Language", "X-Guest-Cart", "X-Guest-Order")
            exposedHeaders = listOf("X-Guest-Order")
            maxAge = 3600L
        })
        return http
            .addFilterBefore(kh.bhaddict.common.RequestLogFilter(
                environment.matchesProfiles("dev & !prod") && environment.getProperty("bhaddict.request-log.enabled", Boolean::class.java, false),
                environment.getProperty("bhaddict.request-log.detailed", Boolean::class.java, false)
            ), org.springframework.web.filter.CorsFilter::class.java)
            .csrf { it.disable() }
            .cors { it.configurationSource(cors) }
            .sessionManagement { it.sessionCreationPolicy(SessionCreationPolicy.STATELESS) }
            .authorizeHttpRequests {
                it.requestMatchers("/actuator/health", "/actuator/health/**", "/error").permitAll()
                it.requestMatchers("/actuator/metrics", "/actuator/metrics/**").hasRole("ADMIN")
                it.requestMatchers("/actuator", "/actuator/**").denyAll()
                val documentation = it.requestMatchers("/v3/api-docs", "/v3/api-docs/**", "/v3/api-docs.yaml",
                    "/swagger-ui.html", "/swagger-ui/**")
                if (environment.matchesProfiles("prod")) documentation.denyAll() else documentation.permitAll()
                it.requestMatchers("/api/v1/**").access(routeAccess.authorization())
                it.anyRequest().authenticated()
            }
            .exceptionHandling {
                it.authenticationEntryPoint { request, response, error ->
                    response.setHeader("WWW-Authenticate", "Bearer")
                    ApiErrors.write(mapper, request, response, HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "Authentication required.", error)
                }
                it.accessDeniedHandler { request, response, error ->
                    ApiErrors.write(mapper, request, response, HttpStatus.FORBIDDEN, "FORBIDDEN", "Access denied.", error)
                }
            }
            .oauth2ResourceServer {
                it.authenticationEntryPoint { request, response, error ->
                    response.setHeader("WWW-Authenticate", "Bearer")
                    ApiErrors.write(mapper, request, response, HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "Invalid access token.", error)
                }
                it.jwt { jwt -> jwt.jwtAuthenticationConverter { token -> authenticate(accounts, token) } }
            }
            .build()
    }

    private fun authenticate(accounts: AccountRepository, token: Jwt): AbstractAuthenticationToken {
        val id = runCatching { UUID.fromString(token.subject) }.getOrElse { throw InvalidBearerTokenException("Invalid subject") }
        val account = accounts.findById(id).orElseThrow { InvalidBearerTokenException("Unknown account") }
        if ((token.claims["ver"] as? Number)?.toLong() != account.tokenVersion) {
            throw InvalidBearerTokenException("Invalid access token version")
        }
        return JwtAuthenticationToken(token, listOf(SimpleGrantedAuthority("ROLE_${account.role.name}")), id.toString())
    }
}
