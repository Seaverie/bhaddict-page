package kh.bhaddict.notifications

import kh.bhaddict.common.ApiFailure
import kh.bhaddict.common.DatabaseSql
import kh.bhaddict.orders.OrderStatus
import kh.bhaddict.orders.ShippingAddress
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.core.RowMapper
import org.springframework.stereotype.Service
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import tools.jackson.databind.ObjectMapper
import java.time.Clock
import java.time.Instant
import java.util.UUID

data class NotificationView(
    val id: UUID, val channel: NotificationChannel, val state: NotificationState,
    val attempts: Int, val nextAttemptAt: Instant, val sentAt: Instant?
)

@Service
class NotificationService(
    private val jdbc: JdbcTemplate, private val db: DatabaseSql, private val mapper: ObjectMapper,
    private val transport: NotificationTransport, private val clock: Clock, manager: PlatformTransactionManager,
    private val protection: kh.bhaddict.common.DataProtection,
    @param:Value("\${bhaddict.notifications.telegram-chat:}") private val telegramChat: String
) {
    private val tx = TransactionTemplate(manager)
    private val logger = LoggerFactory.getLogger(javaClass)

    fun materializeOne(): Boolean = tx.execute {
        val source = jdbc.query(
            """
            SELECT id,kind,source_id FROM notification_source
            WHERE NOT materialized AND (kind = 'order_status_event' OR ?)
            ORDER BY id LIMIT 1${db.skipLocked}
            """.trimIndent(),
            RowMapper { row, _ -> Source(row.getLong(1), row.getString(2), row.getLong(3)) },
            telegramChat.isNotBlank()
        ).singleOrNull() ?: return@execute false
        val messages = when (source.kind) {
            "order_status_event" -> orderMessages(source.event)
            "operational_alert" -> operatorMessage(source.event)
            "low_stock_event" -> stockMessage(source.event)
            else -> error("Unexpected notification source")
        }
        for (message in messages) {
            jdbc.update("""
                INSERT INTO notification_delivery(id,source_id,channel,recipient,subject,message,state,next_attempt_at)
                VALUES (?,?,?,?,?,?,'PENDING',?) ON CONFLICT DO NOTHING
            """.trimIndent(), db.uuid(UUID.randomUUID()), source.id, message.channel.name, protection.encrypt(message.recipient), message.subject,
                message.message, db.timestamp(clock.instant()))
        }
        jdbc.update("UPDATE notification_source SET materialized = true WHERE id = ?", source.id)
        true
    }

    fun dispatchOne(): Boolean {
        val now = clock.instant()
        val lease = UUID.randomUUID()
        val job = tx.execute {
            val row = jdbc.query("""
                SELECT id,channel,recipient,subject,message,attempts FROM notification_delivery
                WHERE state = 'PENDING' AND next_attempt_at <= ? AND (lease_until IS NULL OR lease_until <= ?)
                ORDER BY next_attempt_at,id LIMIT 1${db.skipLocked}
            """.trimIndent(), RowMapper { result, _ ->
                Job(UUID.fromString(result.getString("id")), result.getInt("attempts"),
                    OutboundNotification(NotificationChannel.valueOf(result.getString("channel")),
                        protection.decrypt(result.getString("recipient")), result.getString("subject"), result.getString("message")))
            }, db.timestamp(now), db.timestamp(now)).singleOrNull() ?: return@execute null
            jdbc.update("UPDATE notification_delivery SET lease_id = ?, lease_until = ? WHERE id = ?",
                db.uuid(lease), db.timestamp(now.plusSeconds(60)), db.uuid(row.id))
            row
        } ?: return false
        val sent = try {
            transport.send(job.message)
            true
        } catch (exception: Exception) {
            if (exception is InterruptedException) Thread.currentThread().interrupt()
            logger.warn("Notification delivery failed for job {} ({})", job.id, exception.javaClass.simpleName)
            false
        }
        val finished = clock.instant()
        val attempts = job.attempts + 1
        val state = when {
            sent -> NotificationState.SENT
            attempts >= 8 -> NotificationState.FAILED
            else -> NotificationState.PENDING
        }
        val delay = (30L shl job.attempts.coerceIn(0, 7)).coerceAtMost(3600)
        jdbc.update("""
            UPDATE notification_delivery SET state = ?, attempts = ?, next_attempt_at = ?, sent_at = ?,
                lease_id = NULL, lease_until = NULL WHERE id = ? AND lease_id = ?
        """.trimIndent(), state.name, attempts, db.timestamp(if (sent) finished else finished.plusSeconds(delay)),
            db.timestamp(finished.takeIf { sent }), db.uuid(job.id), db.uuid(lease))
        return true
    }

    fun list(): List<NotificationView> = jdbc.query("""
        SELECT id,channel,state,attempts,next_attempt_at,sent_at FROM notification_delivery
        ORDER BY next_attempt_at DESC,id LIMIT 100
    """.trimIndent(), RowMapper { row, _ ->
        NotificationView(UUID.fromString(row.getString("id")), NotificationChannel.valueOf(row.getString("channel")),
            NotificationState.valueOf(row.getString("state")), row.getInt("attempts"),
            checkNotNull(db.instant(row, "next_attempt_at")), db.instant(row, "sent_at"))
    })

    fun retry(id: UUID) {
        val updated = jdbc.update("""
            UPDATE notification_delivery SET state = 'PENDING', attempts = 0, next_attempt_at = ?
            WHERE id = ? AND state = 'FAILED'
        """.trimIndent(), db.timestamp(clock.instant()), db.uuid(id))
        if (updated != 1) throw ApiFailure(HttpStatus.CONFLICT, "NOTIFICATION_RETRY_CONFLICT", "Only a failed delivery can be retried.")
    }

    private fun orderMessages(id: Long): List<OutboundNotification> {
        val order = jdbc.query("""
            SELECT e.status,o.number,o.shipping_address,a.email,p.language,
                (SELECT before.status FROM order_status_event before WHERE before.order_id = e.order_id AND before.id < e.id
                    ORDER BY before.id DESC LIMIT 1) AS previous_status
            FROM order_status_event e JOIN store_order o ON o.id = e.order_id
            LEFT JOIN account a ON a.id = o.account_id
            LEFT JOIN customer_profile p ON p.account_id = o.account_id
            WHERE e.id = ?
        """.trimIndent(), RowMapper { row, _ ->
            OrderNotice(row.getString("status"), row.getString("previous_status"), row.getString("number"),
                row.getString("shipping_address"), row.getString("email"), row.getString("language"))
        }, id).single()
        if (order.status == order.previous) return emptyList()
        val translation = when (OrderStatus.valueOf(order.status)) {
            OrderStatus.CONFIRMED -> "confirmed" to "បានបញ្ជាក់"
            OrderStatus.SHIPPED -> "dispatched" to "បានដឹកចេញ"
            OrderStatus.DELIVERED -> "delivered" to "បានប្រគល់"
            OrderStatus.CANCELLED -> "cancelled" to "បានបោះបង់"
            OrderStatus.EXPIRED -> "expired" to "បានផុតកំណត់"
            else -> return emptyList()
        }
        val message = if (order.language == "km") "ការបញ្ជាទិញ Bhaddict ${order.number} ${translation.second}។"
            else "Bhaddict order ${order.number} has been ${translation.first}."
        val phone = mapper.readValue(protection.decrypt(order.address), ShippingAddress::class.java).recipientPhone
        val subject = "Bhaddict ${order.number}"
        return buildList {
            add(OutboundNotification(NotificationChannel.SMS, phone, subject, message))
            order.email?.let { add(OutboundNotification(NotificationChannel.EMAIL, protection.decrypt(it), subject, message)) }
        }
    }

    private fun operatorMessage(id: Long): List<OutboundNotification> {
        if (telegramChat.isBlank()) return emptyList()
        val message = jdbc.queryForObject("SELECT message FROM operational_alert WHERE id = ?", String::class.java, id)
        return listOf(telegram(checkNotNull(message)))
    }

    private fun stockMessage(id: Long): List<OutboundNotification> {
        if (telegramChat.isBlank()) return emptyList()
        val message = jdbc.query("""
            SELECT v.sku,e.available,e.threshold FROM low_stock_event e JOIN product_variant v ON v.id = e.variant_id WHERE e.id = ?
        """.trimIndent(), RowMapper { row, _ ->
            "Low stock for ${row.getString("sku")}. Available ${row.getInt("available")}, threshold ${row.getInt("threshold")}."
        }, id).single()
        return listOf(telegram(message))
    }

    private fun telegram(message: String) = OutboundNotification(NotificationChannel.TELEGRAM, telegramChat, "Bhaddict alert", message)
    private data class Source(val id: Long, val kind: String, val event: Long)
    private data class Job(val id: UUID, val attempts: Int, val message: OutboundNotification)
    private data class OrderNotice(val status: String, val previous: String?, val number: String, val address: String,
        val email: String?, val language: String?)
}
