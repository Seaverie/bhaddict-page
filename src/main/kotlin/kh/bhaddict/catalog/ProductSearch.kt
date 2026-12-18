package kh.bhaddict.catalog

import kh.bhaddict.common.ApiFailure
import kh.bhaddict.common.DatabaseSql
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate
import org.springframework.stereotype.Repository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.math.BigDecimal
import java.text.Normalizer
import java.util.UUID

data class ProductSearchQuery(
    val text: String?, val category: UUID?, val size: UUID?, val color: UUID?,
    val minPrice: BigDecimal?, val maxPrice: BigDecimal?, val sort: String,
    val page: Int, val pageSize: Int
)

data class ProductSummary(
    val id: UUID, val slug: String, val nameEn: String, val nameKm: String,
    val minPriceUsd: BigDecimal?, val minPriceKhr: BigDecimal?
)

@Service
class ProductSearch(
    private val repository: ProductSearchRepository, private val ledger: kh.bhaddict.orders.OrderLedger,
    private val cache: CatalogReadCache
) {
    @Transactional(readOnly = true)
    fun search(request: ProductSearchQuery): PageResponse<ProductSummary> {
        if (request.page !in 0..10000 || request.pageSize !in 1..100) throw invalid("Invalid page or page size.")
        val text = request.text?.trim()?.takeIf(String::isNotEmpty)?.let { Normalizer.normalize(it, Normalizer.Form.NFC) }
        if (text != null && text.length > 100) throw invalid("Search text must have at most 100 characters.")
        val min = request.minPrice
        val max = request.maxPrice
        if (listOfNotNull(min, max).any { it.signum() < 0 || it.scale() > 2 || it > BigDecimal("9999999999.99") } ||
            (min != null && max != null && min > max)
        ) throw invalid("Provide an ordered USD price range with up to two decimal places.")
        val sort = when (request.sort) {
            "relevance" -> if (text == null) "p.created_at DESC" else "rank ASC, p.created_at DESC"
            "newest" -> "p.created_at DESC"
            "price-asc" -> "offer.price ASC NULLS LAST"
            "price-desc" -> "offer.price DESC NULLS LAST"
            else -> throw invalid("Unknown product sort.")
        }
        return cache.read("search", request.copy(text = text), SEARCH_PAGE) {
            repository.search(request, text, sort, ledger.rate().khrPerUsd)
        }
    }

    private fun invalid(message: String) = ApiFailure(HttpStatus.BAD_REQUEST, "INVALID_SEARCH", message)

    private companion object {
        val SEARCH_PAGE = object : tools.jackson.core.type.TypeReference<PageResponse<ProductSummary>>() {}
    }
}

@Repository
class ProductSearchRepository(private val jdbc: NamedParameterJdbcTemplate, private val db: DatabaseSql) {
    internal fun search(request: ProductSearchQuery, text: String?, orderBy: String, rate: BigDecimal): PageResponse<ProductSummary> {
        val params = MapSqlParameterSource().addValue("limit", request.pageSize)
            .addValue("offset", request.page.toLong() * request.pageSize)
        val filters = mutableListOf("p.active")
        val variants = mutableListOf("v.active")
        val price = if (db.sqlite) "CAST(v.price_usd AS NUMERIC)" else "v.price_usd"
        addFilter(db.uuid(request.size), "size", "v.size_id = :size", params, variants)
        addFilter(db.uuid(request.color), "color", "v.color_id = :color", params, variants)
        addFilter(request.minPrice, "minimum", "$price >= CAST(:minimum AS NUMERIC)", params, variants)
        addFilter(request.maxPrice, "maximum", "$price <= CAST(:maximum AS NUMERIC)", params, variants)
        addFilter(db.uuid(request.category), "category",
            "EXISTS (SELECT 1 FROM product_category c WHERE c.product_id = p.id AND c.term_id = :category)", params, filters)
        val rank = if (text == null) "0" else {
            params.addValue("text", text)
            params.addValue("substring", "%${text.replace("!", "!!").replace("%", "!%").replace("_", "!_")}%")
            val nameEn = if (db.sqlite) "lower(p.name_en)" else "lower(normalize(p.name_en, NFC))"
            val nameKm = if (db.sqlite) "lower(p.name_km)" else "lower(normalize(p.name_km, NFC))"
            filters += "($nameEn LIKE lower(:substring) ESCAPE '!' OR $nameKm LIKE lower(:substring) ESCAPE '!')"
            if (!db.sqlite && text.codePointCount(0, text.length) >= 3 && text.any { it in '\u1780'..'\u17ff' }) {
                filters += "catalog_name_grams(p.name_en || ' ' || p.name_km) @> catalog_name_grams(:text)"
            }
            "CASE WHEN $nameEn = lower(:text) OR $nameKm = lower(:text) THEN 0 ELSE 1 END"
        }
        if (variants.size > 1) filters += "offer.price IS NOT NULL"

        val from = """
            FROM product p
            LEFT JOIN (
                SELECT v.product_id, min($price) AS price
                FROM product_variant v
                WHERE ${variants.joinToString(" AND ")}
                GROUP BY v.product_id
            ) offer ON offer.product_id = p.id
            WHERE ${filters.joinToString(" AND ")}
        """.trimIndent()

        val total = jdbc.queryForObject("SELECT count(*) $from", params, Long::class.java) ?: 0L
        val rows = jdbc.query(
            """
            SELECT p.id, p.slug, p.name_en, p.name_km, offer.price, $rank AS rank
            $from
            ORDER BY $orderBy, p.id
            LIMIT :limit OFFSET :offset
            """.trimIndent(), params
        ) { row, _ ->
            val price = row.getBigDecimal("price")?.setScale(2)
            ProductSummary(UUID.fromString(row.getString("id")), row.getString("slug"),
                row.getString("name_en"), row.getString("name_km"), price,
                price?.let { kh.bhaddict.orders.roundKhr(it.multiply(rate)) })
        }
        return PageResponse(rows, request.page, request.pageSize, total)
    }

    private fun addFilter(
        value: Any?, parameter: String, predicate: String, params: MapSqlParameterSource, predicates: MutableList<String>
    ) {
        if (value != null) {
            params.addValue(parameter, value)
            predicates += predicate
        }
    }
}
