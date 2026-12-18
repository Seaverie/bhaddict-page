package kh.bhaddict.common

import io.swagger.v3.oas.models.Components
import io.swagger.v3.oas.models.OpenAPI
import kh.bhaddict.auth.RouteAccess
import kh.bhaddict.auth.RouteAccessPolicy
import io.swagger.v3.oas.models.info.Info
import io.swagger.v3.oas.models.security.SecurityRequirement
import io.swagger.v3.oas.models.security.SecurityScheme
import org.springdoc.core.customizers.OpenApiCustomizer
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

@Configuration
class ApiDocumentation {
    @Bean
    fun bhaddictApi(): OpenAPI = OpenAPI()
        .info(Info().title("Bhaddict API").version("v1"))
        .components(Components().addSecuritySchemes("bearerAuth",
            SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT")))
        .addSecurityItem(SecurityRequirement().addList("bearerAuth"))

    @Bean
    fun routeApiOperations(policy: RouteAccessPolicy) = OpenApiCustomizer { api ->
        val rules = policy.rules.associateBy { it.method to it.openApiPath }
        api.paths?.forEach { (path, operations) ->
            operations.readOperationsMap().forEach { (method, operation) ->
                val access = rules[method.name to path]?.access
                if (access != null) {
                    operation.addExtension("x-bhaddict-access", access.name.lowercase())
                    operation.security = when (access) {
                        RouteAccess.PUBLIC -> if (path.startsWith("/api/v1/auth/otp/") ||
                            path.startsWith("/api/v1/cart") || path == "/api/v1/checkout/quote" || path == "/api/v1/orders"
                        ) listOf(SecurityRequirement(), SecurityRequirement().addList("bearerAuth")) else emptyList()
                        RouteAccess.OWNER -> listOf(SecurityRequirement(), SecurityRequirement().addList("bearerAuth"))
                        else -> null
                    }
                }
            }
        }
    }
}
