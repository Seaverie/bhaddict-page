package kh.bhaddict.inventory

import kh.bhaddict.common.DatabaseSql
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.core.RowMapper
import org.springframework.stereotype.Repository
import java.sql.ResultSet
import java.time.Instant
import java.util.UUID

data class StockBalance(val variantId: UUID, val onHand: Int, val reserved: Int, val lowThreshold: Int) {
    val available: Int get() = onHand - reserved
}

data class StockMovement(
    val id: Long, val variantId: UUID, val holdId: UUID?, val actorId: UUID?, val kind: MovementKind,
    val onHandDelta: Int, val reservedDelta: Int, val reason: String, val createdAt: Instant
)

enum class HoldStatus { OPEN, COMMITTED, RELEASED, RESTOCKED }
enum class MovementKind { ADJUST, RESERVE, COMMIT, RELEASE, RESTOCK }
internal data class Hold(val status: HoldStatus, val expiresAt: Instant)

@Repository
class InventoryRepository(private val jdbc: JdbcTemplate, private val db: DatabaseSql) {
    fun get(id: UUID): StockBalance? = jdbc.query(
        "SELECT variant_id, on_hand, reserved, low_threshold FROM inventory_balance WHERE variant_id = ?", balanceMapper, db.uuid(id)
    ).singleOrNull()

    fun availability(ids: Collection<UUID>): Map<UUID, Int> = ids.distinct().chunked(500).flatMap { batch ->
        val parameters = batch.joinToString(",") { "?" }
        jdbc.query("SELECT variant_id, on_hand - reserved AS available FROM inventory_balance WHERE variant_id IN ($parameters)",
            RowMapper { row, _ -> UUID.fromString(row.getString("variant_id")) to row.getInt("available") },
            *batch.map(db::uuid).toTypedArray())
    }.toMap()

    fun list(after: UUID?, limit: Int): List<StockBalance> = if (after == null) {
        jdbc.query("SELECT * FROM inventory_balance ORDER BY variant_id LIMIT ?", balanceMapper, limit)
    } else {
        jdbc.query("SELECT * FROM inventory_balance WHERE variant_id > ? ORDER BY variant_id LIMIT ?", balanceMapper, db.uuid(after), limit)
    }

    fun lock(id: UUID): StockBalance? =
        jdbc.query("SELECT * FROM inventory_balance WHERE variant_id = ?${db.lock}", balanceMapper, db.uuid(id)).singleOrNull()

    fun save(balance: StockBalance) {
        jdbc.update("UPDATE inventory_balance SET on_hand = ?, reserved = ?, low_threshold = ? WHERE variant_id = ?",
            balance.onHand, balance.reserved, balance.lowThreshold, db.uuid(balance.variantId))
    }

    internal fun createHold(id: UUID, expiry: Instant): Boolean =
        jdbc.update("INSERT INTO stock_hold(id,status,expires_at) VALUES (?, 'OPEN', ?) ON CONFLICT DO NOTHING", db.uuid(id), db.timestamp(expiry)) == 1

    internal fun lockHold(id: UUID): Hold? = jdbc.query(
        "SELECT status,expires_at FROM stock_hold WHERE id = ?${db.lock}",
        RowMapper { row, _ -> Hold(HoldStatus.valueOf(row.getString("status")), row.instant("expires_at")) }, db.uuid(id)
    ).singleOrNull()

    internal fun status(id: UUID, state: HoldStatus) {
        jdbc.update("UPDATE stock_hold SET status = ? WHERE id = ?", state.name, db.uuid(id))
    }

    internal fun extendHold(id: UUID, expiry: Instant) {
        jdbc.update("UPDATE stock_hold SET expires_at = ? WHERE id = ?", db.timestamp(expiry), db.uuid(id))
    }

    internal fun addHoldItem(id: UUID, variant: UUID, quantity: Int) {
        jdbc.update("INSERT INTO stock_hold_item(hold_id,variant_id,quantity) VALUES (?,?,?)", db.uuid(id), db.uuid(variant), quantity)
    }

    internal fun quantities(id: UUID): Map<UUID, Int> = jdbc.query(
        "SELECT variant_id,quantity FROM stock_hold_item WHERE hold_id = ?",
        RowMapper { row, _ -> UUID.fromString(row.getString("variant_id")) to row.getInt("quantity") }, db.uuid(id)
    ).toMap()

    internal fun movement(
        variant: UUID, hold: UUID?, actor: UUID?, kind: MovementKind,
        onHand: Int, reserved: Int, reason: String, now: Instant
    ) {
        jdbc.update("""
            INSERT INTO inventory_movement(variant_id,hold_id,actor_id,kind,on_hand_delta,reserved_delta,reason,created_at)
            VALUES (?,?,?,?,?,?,?,?)
        """.trimIndent(), db.uuid(variant), db.uuid(hold), db.uuid(actor), kind.name, onHand, reserved, reason, db.timestamp(now))
    }

    fun history(variant: UUID, before: Long, limit: Int): List<StockMovement> = jdbc.query(
        "SELECT * FROM inventory_movement WHERE variant_id = ? AND id < ? ORDER BY id DESC LIMIT ?",
        RowMapper { row, _ ->
            StockMovement(row.getLong("id"), variant, row.getString("hold_id")?.let(UUID::fromString),
                row.getString("actor_id")?.let(UUID::fromString), MovementKind.valueOf(row.getString("kind")),
                row.getInt("on_hand_delta"), row.getInt("reserved_delta"), row.getString("reason"), row.instant("created_at"))
        }, db.uuid(variant), before, limit
    )

    internal fun lowStock(balance: StockBalance, now: Instant) {
        jdbc.update("INSERT INTO low_stock_event(variant_id,available,threshold,created_at) VALUES (?,?,?,?)",
            db.uuid(balance.variantId), balance.available, balance.lowThreshold, db.timestamp(now))
    }

    private val balanceMapper = RowMapper { row, _ ->
        StockBalance(UUID.fromString(row.getString("variant_id")), row.getInt("on_hand"), row.getInt("reserved"), row.getInt("low_threshold"))
    }

    private fun ResultSet.instant(name: String) = checkNotNull(db.instant(this, name))
}
