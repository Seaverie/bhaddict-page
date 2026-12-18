package kh.bhaddict.payments

import io.micrometer.core.instrument.MeterRegistry
import kh.bhaddict.common.DatabaseSql
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Component
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import java.time.Clock
import java.time.Instant
import java.time.ZoneId

class BakongQuotaExceeded(val retryAt: Instant) : RuntimeException("Bakong request budget unavailable")

data class BakongBudgetView(val requestsToday: Int, val budgetRemaining: Int, val dailyBudget: Int, val retryAt: Instant?)

@Component
class BakongBudget(
    private val jdbc: JdbcTemplate, private val db: DatabaseSql, private val clock: Clock,
    private val settings: BakongSettings, manager: PlatformTransactionManager, metrics: MeterRegistry
) {
    private val tx = TransactionTemplate(manager)
    private val zone = ZoneId.of("Asia/Phnom_Penh")

    init {
        metrics.gauge("bakong.requests.today", this) { it.view().requestsToday.toDouble() }
        metrics.gauge("bakong.budget.remaining", this) { it.view().budgetRemaining.toDouble() }
    }

    fun view(): BakongBudgetView {
        val now = clock.instant()
        val used = jdbc.query("SELECT requests FROM bakong_request_budget WHERE budget_day = ?", { r, _ ->
            r.getInt(1)
        }, day(now)).singleOrNull() ?: 0
        val blocked = blockedUntil(now)
        val remaining = if (blocked == null) (settings.dailyRequestBudget - used).coerceAtLeast(0) else 0
        return BakongBudgetView(used, remaining, settings.dailyRequestBudget,
            blocked ?: reset(now).takeIf { remaining == 0 })
    }

    fun reserve() {
        val now = clock.instant()
        val retryAt = tx.execute {
            initialize(now)
            val blocked = blockedUntil(now)
            if (blocked != null) return@execute blocked
            val used = jdbc.query("UPDATE bakong_request_budget SET requests = requests + 1 " +
                "WHERE budget_day = ? AND requests < ? AND NOT EXISTS " +
                "(SELECT 1 FROM bakong_request_budget WHERE blocked_until > ?) RETURNING requests",
                { r, _ -> r.getInt(1) }, day(now), settings.dailyRequestBudget, now.epochSecond).singleOrNull()
            if (used == null || used == settings.dailyRequestBudget) {
                alert(now, "Bhaddict reached its Bakong daily request budget. Payments remain pending.")
            }
            if (used == null) blockedUntil(now) ?: reset(now) else null
        }
        if (retryAt != null) throw BakongQuotaExceeded(retryAt)
    }

    fun rejected(): Instant {
        val now = clock.instant()
        val retryAt = now.plusSeconds(86_400)
        tx.executeWithoutResult {
            initialize(now)
            jdbc.update("UPDATE bakong_request_budget SET blocked_until = ? WHERE budget_day = ? AND blocked_until < ?",
                retryAt.epochSecond, day(now), retryAt.epochSecond)
            alert(now, "Bakong returned daily limit error 17. Payments remain pending.")
        }
        return retryAt
    }

    fun deferIfBlocked(): Instant? = view().retryAt?.also {
        val now = clock.instant()
        if (blockedUntil(now) == null) tx.executeWithoutResult {
            initialize(now)
            alert(now, "Bhaddict reached its Bakong daily request budget. Payments remain pending.")
        }
    }

    private fun initialize(now: Instant) {
        jdbc.update("INSERT INTO bakong_request_budget(budget_day) VALUES (?) ON CONFLICT DO NOTHING", day(now))
    }

    private fun alert(now: Instant, message: String) {
        if (jdbc.update("UPDATE bakong_request_budget SET alerted = 1 WHERE budget_day = ? AND alerted = 0", day(now)) == 1) {
            jdbc.update("INSERT INTO operational_alert(kind,message,created_at) VALUES (?,?,?)",
                "BAKONG_QUOTA_EXHAUSTED", message, db.timestamp(now))
        }
    }

    private fun blockedUntil(now: Instant) = jdbc.query(
        "SELECT MAX(blocked_until) FROM bakong_request_budget WHERE blocked_until > ?",
        { r, _ -> r.getLong(1) }, now.epochSecond
    ).single().takeIf { it > 0 }?.let(Instant::ofEpochSecond)

    private fun day(now: Instant) = now.atZone(zone).toLocalDate().toString()
    private fun reset(now: Instant) = now.atZone(zone).toLocalDate().plusDays(1).atStartOfDay(zone).toInstant()
}
