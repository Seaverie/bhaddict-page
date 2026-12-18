package kh.bhaddict.orders

import kh.bhaddict.common.DataProtection
import kh.bhaddict.common.DatabaseSql
import kh.bhaddict.common.EphemeralStore
import org.springframework.beans.factory.annotation.Value
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Component
import java.time.Clock

@Component
class CheckoutPhoneRisk(
    private val jdbc: JdbcTemplate, private val db: DatabaseSql, private val clock: Clock,
    private val protection: DataProtection, private val limiter: EphemeralStore,
    @Value("\${bhaddict.checkout.phone-orders-per-hour:8}") private val phoneLimit: Int,
    @Value("\${bhaddict.checkout.ip-orders-per-hour:20}") private val ipLimit: Int
) {
    init { require(phoneLimit > 0 && ipLimit > 0) }

    fun ipLookup(address: String?): String? = address?.let { protection.lookup("checkout-ip", it) }

    fun lock(phone: String, ip: String?) {
        listOfNotNull("p:$phone", ip?.let { "i:$it" }).sorted().forEach { scope ->
            jdbc.update("INSERT INTO checkout_phone_guard(scope) VALUES (?) ON CONFLICT DO NOTHING", scope)
            jdbc.queryForObject("SELECT scope FROM checkout_phone_guard WHERE scope = ?${db.lock}", String::class.java, scope)
        }
    }

    fun requiresFreshProof(phone: String, ip: String?): Boolean {
        val since = db.timestamp(clock.instant().minusSeconds(3600))
        val phoneOrders = jdbc.queryForObject(
            "SELECT count(*) FROM store_order WHERE checkout_phone_lookup = ? AND created_at >= ?",
            Long::class.java, phone, since
        ) ?: 0
        if (phoneOrders >= phoneLimit) return true
        if (ip == null) return false
        if (limiter.get("checkout:step-up:$ip") != null) return true
        val ipOrders = jdbc.queryForObject(
            "SELECT count(*) FROM store_order WHERE checkout_ip_lookup = ? AND created_at >= ?",
            Long::class.java, ip, since
        ) ?: 0
        return ipOrders >= ipLimit
    }
}
