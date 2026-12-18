package kh.bhaddict.admin

import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import kh.bhaddict.common.ApiErrors
import kh.bhaddict.common.DatabaseSql
import org.slf4j.LoggerFactory
import org.springframework.context.annotation.Configuration
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.core.RowMapper
import org.springframework.stereotype.Component
import org.springframework.web.servlet.HandlerInterceptor
import org.springframework.web.servlet.HandlerMapping
import org.springframework.web.servlet.config.annotation.InterceptorRegistry
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer
import java.time.Clock
import java.time.Instant
import java.util.UUID

data class AuditRecord(
    val id: Long, val actorId: UUID, val requestId: String, val method: String,
    val route: String, val phase: String, val httpStatus: Int?, val createdAt: Instant
)

@Component
class AdminAudit(private val jdbc: JdbcTemplate, private val db: DatabaseSql, private val clock: Clock) : HandlerInterceptor {
    private val logger = LoggerFactory.getLogger(javaClass)

    override fun preHandle(request: HttpServletRequest, response: HttpServletResponse, handler: Any): Boolean {
        if (request.method in MUTATIONS && request.userPrincipal != null) {
            write(request, "STARTED", null)
            request.setAttribute(AUDITED, true)
        }
        return true
    }

    override fun afterCompletion(request: HttpServletRequest, response: HttpServletResponse, handler: Any, ex: Exception?) {
        if (request.getAttribute(AUDITED) != true) return
        try {
            write(request, "COMPLETED", if (ex == null) response.status else 500)
        } catch (failure: RuntimeException) {
            logger.error("Could not record audit completion for request {}", ApiErrors.requestId(request))
        }
    }

    fun list(before: Long): List<AuditRecord> = jdbc.query("""
        SELECT id,actor_id,request_id,method,route,phase,http_status,created_at FROM admin_audit
        WHERE id < ? ORDER BY id DESC LIMIT 100
    """.trimIndent(), RowMapper { row, _ ->
        AuditRecord(row.getLong("id"), UUID.fromString(row.getString("actor_id")), row.getString("request_id"),
            row.getString("method"), row.getString("route"), row.getString("phase"), (row.getObject("http_status") as? Number)?.toInt(),
            checkNotNull(db.instant(row, "created_at")))
    }, before)

    private fun write(request: HttpServletRequest, phase: String, status: Int?) {
        val actor = UUID.fromString(request.userPrincipal.name)
        val route = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE)?.toString() ?: "/api/v1/admin/**"
        jdbc.update("""
            INSERT INTO admin_audit(actor_id,request_id,method,route,phase,http_status,created_at) VALUES (?,?,?,?,?,?,?)
        """.trimIndent(), db.uuid(actor), ApiErrors.requestId(request), request.method, route.take(250), phase, status,
            db.timestamp(clock.instant()))
    }

    private companion object {
        const val AUDITED = "bhaddict.adminAudited"
        val MUTATIONS = setOf("POST", "PUT", "PATCH", "DELETE")
    }
}

@Configuration
class AuditMvcConfiguration(private val audit: AdminAudit) : WebMvcConfigurer {
    override fun addInterceptors(registry: InterceptorRegistry) {
        registry.addInterceptor(audit).addPathPatterns("/api/v1/admin/**")
    }
}
