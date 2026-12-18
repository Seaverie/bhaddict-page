package kh.bhaddict.common

import org.springframework.boot.ApplicationArguments
import org.springframework.boot.ApplicationRunner
import org.springframework.core.Ordered
import org.springframework.core.annotation.Order
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component
import tools.jackson.databind.ObjectMapper

@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
class PersonalDataRotation(
    private val jdbc: JdbcTemplate, private val protection: DataProtection, private val mapper: ObjectMapper
) : ApplicationRunner {
    override fun run(args: ApplicationArguments) {
        while (rotateBatch()) {
            // Finish migrating legacy fields before declaring the application ready.
        }
    }

    @Scheduled(fixedDelayString = "\${bhaddict.security.rotation-delay-ms:60000}")
    fun rotate() {
        rotateBatch()
    }

    internal fun rotateBatch(): Boolean {
        val prefix = "enc1.${protection.personal.active}."
        var pending = false
        for ((table, key, column, lookup) in fields) {
            val missingLookup = lookup?.let { " OR $it IS NULL" }.orEmpty()
            val rows = jdbc.query(
                "SELECT $key, $column FROM $table WHERE $column IS NOT NULL " +
                    "AND (substr($column, 1, ?) <> ?$missingLookup) LIMIT 100",
                { row, _ -> row.getObject(1) to row.getString(2) }, prefix.length, prefix
            )
            if (rows.size == 100) pending = true
            for ((id, stored) in rows) {
                val plain = protection.decrypt(stored)
                val encrypted = protection.encrypt(plain)
                if (lookup == null) {
                    jdbc.update("UPDATE $table SET $column = ? WHERE $key = ? AND $column = ?", encrypted, id, stored)
                } else {
                    val digest = protection.lookup(if (lookup == "email_lookup") "email" else "phone", plain)
                    jdbc.update("UPDATE $table SET $column = ?, $lookup = ? WHERE $key = ? AND $column = ?",
                        encrypted, digest, id, stored)
                }
            }
        }
        val claims = jdbc.query("""
            SELECT c.order_id, o.account_id, o.shipping_address
            FROM coupon_claim c JOIN store_order o ON o.id = c.order_id
            WHERE c.shopper_lookup_version = 0 LIMIT 100
        """.trimIndent(), { row, _ ->
            Triple(row.getObject(1), row.getObject(2), row.getString(3))
        })
        for ((order, account, shipping) in claims) {
            if (account != null) {
                jdbc.update("UPDATE coupon_claim SET shopper_lookup_version = 1 WHERE order_id = ?", order)
            } else {
                val phone = runCatching {
                    mapper.readTree(protection.decrypt(shipping))["recipientPhone"]?.asString()
                }.getOrNull() ?: error("Cannot backfill a guest coupon lookup from its delivery record.")
                jdbc.update("UPDATE coupon_claim SET shopper_lookup_version = 1, shopper_hash = ? " +
                    "WHERE order_id = ? AND shopper_lookup_version = 0", protection.lookup("coupon-phone", phone), order)
            }
        }
        return pending || claims.size == 100
    }

    private data class Field(val table: String, val key: String, val column: String, val lookup: String? = null)

    private companion object {
        val fields = listOf(
            Field("account", "id", "email", "email_lookup"),
            Field("account", "id", "verified_phone", "phone_lookup"),
            Field("auth_challenge", "id", "target"),
            Field("customer_profile", "account_id", "display_name"),
            Field("customer_address", "id", "recipient_name"),
            Field("customer_address", "id", "recipient_phone"),
            Field("customer_address", "id", "address_line"),
            Field("store_order", "id", "shipping_address"),
            Field("notification_delivery", "id", "recipient"),
            Field("merchandise_return", "id", "reason"),
            Field("merchandise_return", "id", "staff_note"),
            Field("merchandise_return", "id", "tracking_number"),
            Field("refund", "id", "reason"),
            Field("shipment", "id", "tracking_number"),
            Field("shipment_event", "id", "detail"),
            Field("order_status_event", "id", "reason"),
            Field("order_refund_request", "order_id", "reason"),
            Field("review", "id", "body"),
            Field("khqr_payment", "order_id", "qr_payload"),
            Field("khqr_payment", "order_id", "expected_account"),
            Field("payment_receipt", "transaction_hash", "recipient"),
            Field("payment_review", "id", "recipient"),
            Field("payment_review", "id", "resolution_reason")
        )
    }
}
