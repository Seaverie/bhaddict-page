package kh.bhaddict.orders

import jakarta.persistence.EntityManager
import kh.bhaddict.auth.Account
import kh.bhaddict.common.ApiFailure
import kh.bhaddict.common.DataProtection
import org.springframework.data.jpa.domain.Specification
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Repository
import java.time.Instant
import java.util.Locale
import java.util.UUID

data class AdminOrderFilter(
    val status: OrderStatus? = null, val createdFrom: Instant? = null,
    val createdBefore: Instant? = null, val search: String? = null
)

data class OrderStatusCounts(val total: Long, val counts: Map<OrderStatus, Long>)

@Repository
class AdminOrderFilters(private val entityManager: EntityManager, private val protection: DataProtection) {
    fun specification(filter: AdminOrderFilter): Specification<StoreOrder> {
        val term = filter.search?.trim()?.takeIf(String::isNotEmpty)?.lowercase(Locale.ROOT)
        if ((term?.length ?: 0) > 254 || (filter.createdFrom != null && filter.createdBefore != null &&
                !filter.createdFrom.isBefore(filter.createdBefore))) {
            throw ApiFailure(HttpStatus.BAD_REQUEST, "INVALID_ORDER_FILTER", "Provide a valid search and ordered date range.")
        }
        return Specification { order, query, cb ->
            val predicates = mutableListOf<jakarta.persistence.criteria.Predicate>()
            filter.status?.let { predicates += cb.equal(order.get<OrderStatus>("status"), it) }
            filter.createdFrom?.let { predicates += cb.greaterThanOrEqualTo(order.get("createdAt"), it) }
            filter.createdBefore?.let { predicates += cb.lessThan(order.get("createdAt"), it) }
            if (term != null) {
                val matches = mutableListOf(cb.gt(cb.locate(cb.lower(order.get("number")), term), 0))
                runCatching { UUID.fromString(term) }.getOrNull()?.let { matches += cb.equal(order.get<UUID>("id"), it) }
                if ('@' in term && query != null) {
                    val account = query.subquery(UUID::class.java)
                    val row = account.from(Account::class.java)
                    account.select(row.get("id")).where(cb.equal(row.get<String>("emailLookup"), protection.lookup("email", term)))
                    matches += order.get<UUID>("accountId").`in`(account)
                }
                predicates += cb.or(*matches.toTypedArray())
            }
            cb.and(*predicates.toTypedArray())
        }
    }

    fun counts(filter: AdminOrderFilter): OrderStatusCounts {
        val cb = entityManager.criteriaBuilder
        val query = cb.createTupleQuery()
        val order = query.from(StoreOrder::class.java)
        val status = order.get<OrderStatus>("status")
        query.multiselect(status, cb.count(order))
        query.where(checkNotNull(specification(filter.copy(status = null)).toPredicate(order, query, cb)))
        query.groupBy(status)
        val existing = entityManager.createQuery(query).resultList.associate {
            it.get(0, OrderStatus::class.java) to it.get(1, Long::class.javaObjectType)
        }
        val counts = OrderStatus.entries.associateWith { existing[it] ?: 0L }
        return OrderStatusCounts(counts.values.sum(), counts)
    }
}
