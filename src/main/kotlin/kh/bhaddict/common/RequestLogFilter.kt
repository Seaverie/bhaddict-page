package kh.bhaddict.common

import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.slf4j.LoggerFactory
import org.springframework.http.HttpStatus
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.web.filter.OncePerRequestFilter
import org.springframework.web.servlet.HandlerMapping
import java.util.concurrent.TimeUnit

class RequestLogFilter(private val enabled: Boolean, private val detailed: Boolean) : OncePerRequestFilter() {
    private val log = LoggerFactory.getLogger(javaClass)

    override fun doFilterInternal(request: HttpServletRequest, response: HttpServletResponse, chain: FilterChain) {
        val id = ApiErrors.requestId(request)
        response.setHeader("X-Request-ID", id)
        if (!enabled) {
            chain.doFilter(request, response)
            return
        }
        request.setAttribute(ENABLED, true)
        val start = System.nanoTime()
        try {
            chain.doFilter(request, response)
        } finally {
            val diagnostic = request.getAttribute(ApiErrors.DIAGNOSTIC) as? ApiErrors.Companion.Diagnostic
            val path = (request.getAttribute(ROUTE) ?: request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE))
                ?.toString() ?: "<unmapped>"
            val role = SecurityContextHolder.getContext().authentication?.authorities
                ?.firstOrNull { it.authority in ROLES }?.authority?.removePrefix("ROLE_") ?: "ANONYMOUS"
            val status = response.status
            val code = diagnostic?.code ?: HttpStatus.resolve(status)?.name?.takeIf { status >= 400 } ?: "-"
            val elapsed = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start)
            val base = "requestId=$id method=${request.method} path=$path status=$status durationMs=$elapsed role=$role code=$code"
            if (status >= 400 && detailed) {
                val fields = diagnostic?.fields.orEmpty().map { it.substringBefore('[') }.filter(FIELD::matches).distinct()
                val message = diagnostic?.message ?: HttpStatus.resolve(status)?.reasonPhrase ?: "Request failed."
                log.info("{} exception={} message={} fields={}", base, diagnostic?.type ?: "-", message, fields)
            } else {
                log.info(base)
            }
        }
    }

    companion object {
        internal const val ENABLED = "bhaddict.requestLogEnabled"
        internal const val ROUTE = "bhaddict.requestLogRoute"
        private val ROLES = setOf("ROLE_ADMIN", "ROLE_STAFF", "ROLE_CUSTOMER")
        private val FIELD = Regex("[A-Za-z][A-Za-z0-9_.]{0,100}")
        private val PRIVATE = Regex("(?i)\\b[^\\s@]+@[^\\s@]+\\.[^\\s@]+|(?:\\+?855|0)?[0-9]{8,}|\\b[0-9]{6}\\b|[A-Za-z0-9_-]{32,}(?:\\.[A-Za-z0-9_-]+)*")
        internal fun redact(message: String): String = PRIVATE.replace(message, "[redacted]").replace(Regex("[\\r\\n\\t]"), " ")
    }
}
