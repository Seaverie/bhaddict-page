package kh.bhaddict.common

import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Component
import java.sql.ResultSet
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import java.util.UUID

@Component
class DatabaseSql(@param:Value("\${bhaddict.database.sqlite:false}") val sqlite: Boolean) {
    fun uuid(id: UUID?): Any? = if (sqlite) id?.toString() else id
    fun timestamp(instant: Instant?): Any? =
        if (sqlite) instant?.toEpochMilli() else instant?.atOffset(ZoneOffset.UTC)
    fun instant(row: ResultSet, name: String): Instant? =
        if (sqlite) (row.getObject(name) as? Number)?.let { Instant.ofEpochMilli(it.toLong()) }
        else row.getObject(name, OffsetDateTime::class.java)?.toInstant()
    fun precision(instant: Instant): Instant = instant.truncatedTo(if (sqlite) ChronoUnit.MILLIS else ChronoUnit.MICROS)
    val lock: String get() = if (sqlite) "" else " FOR UPDATE"
    val skipLocked: String get() = if (sqlite) "" else " FOR UPDATE SKIP LOCKED"
}
