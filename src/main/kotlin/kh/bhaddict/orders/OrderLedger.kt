package kh.bhaddict.orders

import kh.bhaddict.common.DatabaseSql
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.core.RowMapper
import org.springframework.stereotype.Repository
import java.math.BigDecimal
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import java.util.UUID

@Repository
class OrderLedger(
    private val jdbc: JdbcTemplate, private val db: DatabaseSql,
    private val protection: kh.bhaddict.common.DataProtection,
    private val catalogCache: kh.bhaddict.catalog.CatalogReadCache
) {
    fun rate(): RateResponse = jdbc.query(
        "SELECT id,khr_per_usd,created_at FROM exchange_rate ORDER BY id DESC LIMIT 1", rateMapper
    ).single()

    fun rates(): List<RateResponse> =
        jdbc.query("SELECT id,khr_per_usd,created_at FROM exchange_rate ORDER BY id DESC LIMIT 100", rateMapper)

    fun changeRate(amount: BigDecimal, actor: UUID): RateResponse = jdbc.query(
        "INSERT INTO exchange_rate(khr_per_usd,actor_id) VALUES (?,?) RETURNING id,khr_per_usd,created_at", rateMapper, amount, db.uuid(actor)
    ).single().also { catalogCache.invalidateAfterCommit() }

    fun deliveries(): List<DeliveryRateResponse> = jdbc.query("SELECT zone,amount_usd FROM delivery_rate ORDER BY zone") { row, _ ->
        DeliveryRateResponse(DeliveryZone.valueOf(row.getString("zone")), row.getBigDecimal("amount_usd"))
    }

    fun delivery(zone: DeliveryZone): BigDecimal =
        checkNotNull(jdbc.queryForObject("SELECT amount_usd FROM delivery_rate WHERE zone = ?", BigDecimal::class.java, zone.name))

    fun changeDelivery(zone: DeliveryZone, amount: BigDecimal): DeliveryRateResponse {
        jdbc.update("UPDATE delivery_rate SET amount_usd = ? WHERE zone = ?", amount, zone.name)
        return DeliveryRateResponse(zone, amount)
    }

    fun number(now: Instant): String {
        val next = checkNotNull(jdbc.queryForObject(if (db.sqlite) "UPDATE order_number_seq SET value = value + 1 RETURNING value" else "SELECT nextval('order_number_seq')", Long::class.java))
        return String.format(Locale.ROOT, "BO-%04d-%08d", year(now), next)
    }

    fun allocateInvoice(order: StoreOrder, now: Instant) {
        if (order.invoiceNumber != null) return
        val year = year(now)
        val next = jdbc.queryForObject("""
            INSERT INTO invoice_counter(year,last_value) VALUES (?,1)
            ON CONFLICT(year) DO UPDATE SET last_value = invoice_counter.last_value + 1
            RETURNING last_value
        """.trimIndent(), Int::class.java, year)
        order.invoiceNumber = String.format(Locale.ROOT, "BH-%04d-%06d", year, next)
        order.invoiceIssuedAt = now
    }

    fun status(order: StoreOrder, status: OrderStatus, reason: String, actor: UUID?, now: Instant) {
        order.status = status
        jdbc.update("INSERT INTO order_status_event(order_id,status,actor_id,reason,created_at) VALUES (?,?,?,?,?)",
            db.uuid(order.id), status.name, db.uuid(actor), protection.encrypt(reason), db.timestamp(now))
    }

    fun history(order: UUID): List<OrderEvent> = jdbc.query(
        "SELECT status,reason,created_at FROM order_status_event WHERE order_id = ? ORDER BY id",
        RowMapper { row, _ ->
            OrderEvent(OrderStatus.valueOf(row.getString("status")), protection.decrypt(row.getString("reason")),
                checkNotNull(db.instant(row, "created_at")))
        }, db.uuid(order)
    )

    data class ReceivedFunds(val amount: BigDecimal, val currency: Currency)

    fun receivedFunds(order: StoreOrder, includeReview: Boolean = false): ReceivedFunds? {
        val query = if (order.paymentMethod == PaymentMethod.COD) {
            "SELECT amount,currency FROM cod_collection WHERE order_id = ?"
        } else {
            "SELECT amount,currency FROM payment_receipt WHERE order_id = ?" +
                (if (includeReview) "" else " AND disposition = 'ACCEPTED'") +
                " ORDER BY CASE disposition WHEN 'ACCEPTED' THEN 0 ELSE 1 END, observed_at LIMIT 1"
        }
        return jdbc.query(query, RowMapper { row, _ -> ReceivedFunds(row.getBigDecimal(1), Currency.valueOf(row.getString(2))) },
            db.uuid(order.id)).singleOrNull()
    }

    fun requestRefund(order: StoreOrder, reason: String, now: Instant, maximum: BigDecimal? = null, currency: Currency? = null) {
        jdbc.update("""
            INSERT INTO order_refund_request(order_id,reason,created_at,max_amount,currency) VALUES (?,?,?,?,?)
            ON CONFLICT(order_id) DO NOTHING
        """.trimIndent(), db.uuid(order.id), protection.encrypt(reason), db.timestamp(now), maximum, currency?.name)
    }

    private val rateMapper = RowMapper { row, _ ->
        RateResponse(row.getLong("id"), row.getBigDecimal("khr_per_usd"), checkNotNull(db.instant(row, "created_at")))
    }

    private fun year(instant: Instant) = instant.atZone(ZoneId.of("Asia/Phnom_Penh")).year
}
