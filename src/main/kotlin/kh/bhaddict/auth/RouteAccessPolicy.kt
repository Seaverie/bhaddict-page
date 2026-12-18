package kh.bhaddict.auth

import org.springframework.core.io.ClassPathResource
import org.springframework.http.server.PathContainer
import org.springframework.security.authentication.AnonymousAuthenticationToken
import org.springframework.security.authorization.AuthorizationDecision
import org.springframework.security.authorization.AuthorizationManager
import org.springframework.security.web.access.intercept.RequestAuthorizationContext
import org.springframework.stereotype.Component
import org.springframework.web.util.pattern.PathPattern
import org.springframework.web.util.pattern.PathPatternParser

enum class RouteAccess {
    PUBLIC, OWNER, ACCOUNT, STAFF, ADMIN;

    fun allows(role: Role?): Boolean = when (this) {
        PUBLIC, OWNER -> true
        ACCOUNT -> role != null
        STAFF -> role == Role.STAFF || role == Role.ADMIN
        ADMIN -> role == Role.ADMIN
    }
}

@Component
class RouteAccessPolicy {
    data class Rule(val method: String, val path: String, val access: RouteAccess) {
        val openApiPath: String get() = CONSTRAINT.replace(path) { "{${it.groupValues[1]}}" }
        internal val pattern = PathPatternParser.defaultInstance.parse(path)
    }

    val rules = ClassPathResource("route-access.tsv").inputStream.bufferedReader().useLines { lines ->
        lines.filter { it.isNotBlank() && !it.startsWith('#') }.map {
            val (method, path, access) = it.split('\t')
            require(path.startsWith("/api/v1/")) { "Invalid route access rule." }
            Rule(method, path, RouteAccess.valueOf(access.uppercase()))
        }.toList()
    }.also { rules ->
        check(rules.distinctBy { it.method to it.openApiPath }.size == rules.size) { "Duplicate route access rule." }
    }.sortedWith(compareBy(PathPattern.SPECIFICITY_COMPARATOR) { it.pattern })

    fun authorization(): AuthorizationManager<RequestAuthorizationContext> = AuthorizationManager { authentication, context ->
        val request = context.request
        val path = PathContainer.parsePath(request.requestURI.removePrefix(request.contextPath))
        val method = if (request.method == "HEAD") "GET" else request.method
        val rule = rules.firstOrNull { it.method == method && it.pattern.matches(path) }
        if (rule != null) request.setAttribute(kh.bhaddict.common.RequestLogFilter.ROUTE, rule.openApiPath)
        val current = authentication.get().takeIf { it.isAuthenticated && it !is AnonymousAuthenticationToken }
        val role = Role.entries.firstOrNull { role -> current?.authorities?.any { it.authority == "ROLE_${role.name}" } == true }
        AuthorizationDecision(rule?.access?.allows(role) == true)
    }

    private companion object { val CONSTRAINT = Regex("\\{(\\w+):[^}]+}") }
}
