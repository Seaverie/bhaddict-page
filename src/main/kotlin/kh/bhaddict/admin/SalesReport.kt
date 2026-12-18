package kh.bhaddict.admin

import kh.bhaddict.common.ApiFailure
import kh.bhaddict.common.DatabaseSql
import kh.bhaddict.orders.Currency
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.core.RowCallbackHandler
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.math.BigDecimal
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

enum class SalesGrouping { DAY, MONTH, TOTAL }

data class SalesRow(val period: String, val currency: Currency, val orders: Long,
    val gross: BigDecimal, val refunds: BigDecimal, val net: BigDecimal)

@Service
class SalesReport(private val jdbc: JdbcTemplate, private val db: DatabaseSql) {
    @Transactional(readOnly = true)
    fun report(from: LocalDate, to: LocalDate, grouping: SalesGrouping): List<SalesRow> {
        val days = ChronoUnit.DAYS.between(from, to)
        if (days !in 0..366) throw ApiFailure(HttpStatus.BAD_REQUEST, "INVALID_REPORT_RANGE", "Select a range of up to 367 calendar days.")
        val start = db.timestamp(from.atStartOfDay(ZONE).toInstant())
        val end = db.timestamp(to.plusDays(1).atStartOfDay(ZONE).toInstant())
        val totals = mutableMapOf<Pair<String, Currency>, Total>()
        jdbc.query("""
            SELECT amount,currency,observed_at AS occurred_at,'SALE' AS category FROM payment_receipt
            WHERE disposition = 'ACCEPTED' AND observed_at >= ? AND observed_at < ?
            UNION ALL
            SELECT amount,currency,collected_at,'SALE' FROM cod_collection WHERE collected_at >= ? AND collected_at < ?
            UNION ALL
            SELECT amount,currency,settled_at,'REFUND' FROM refund WHERE settled_at >= ? AND settled_at < ?
        """.trimIndent(), RowCallbackHandler { row ->
            val date = checkNotNull(db.instant(row, "occurred_at")).atZone(ZONE).toLocalDate()
            val period = when (grouping) {
                SalesGrouping.DAY -> date.toString()
                SalesGrouping.MONTH -> date.withDayOfMonth(1).toString().take(7)
                SalesGrouping.TOTAL -> "TOTAL"
            }
            val currency = Currency.valueOf(row.getString("currency"))
            val entry = totals.getOrPut(period to currency) { Total() }
            val amount = row.getBigDecimal("amount")
            if (row.getString("category") == "SALE") {
                entry.orders += 1
                entry.gross = entry.gross.add(amount)
            } else entry.refunds = entry.refunds.add(amount)
        }, start, end, start, end, start, end)
        return totals.map { (key, value) ->
            SalesRow(key.first, key.second, value.orders, value.gross, value.refunds, value.gross.subtract(value.refunds))
        }.sortedWith(compareBy(SalesRow::period, SalesRow::currency))
    }

    private data class Total(var orders: Long = 0, var gross: BigDecimal = BigDecimal.ZERO, var refunds: BigDecimal = BigDecimal.ZERO)

    private companion object { val ZONE: ZoneId = ZoneId.of("Asia/Phnom_Penh") }
}
