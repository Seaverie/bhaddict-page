package kh.bhaddict.catalog

import jakarta.persistence.*
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Query
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import java.math.BigDecimal
import java.time.Instant
import java.util.UUID

enum class TermKind(val route: String) {
    CATEGORY("categories"), BRAND("brands"), COLLECTION("collections"), SIZE("sizes"), COLOR("colors"), SIZE_GUIDE("size-guides")
}

@Entity
@Table(name = "catalog_term")
class CatalogTerm(
    @Id var id: UUID,
    @Enumerated(EnumType.STRING) var kind: TermKind,
    var slug: String,
    var nameEn: String,
    var nameKm: String,
    var detailsEn: String?,
    var detailsKm: String?,
    var active: Boolean = true
)

@Entity
@Table(name = "product")
class Product(
    @Id var id: UUID,
    var slug: String,
    var nameEn: String,
    var nameKm: String,
    var descriptionEn: String,
    var descriptionKm: String,
    var brandId: UUID?,
    var sizeGuideId: UUID?,
    var active: Boolean,
    var createdAt: Instant
) {
    @ElementCollection
    @CollectionTable(name = "product_category", joinColumns = [JoinColumn(name = "product_id")])
    @Column(name = "term_id")
    var categoryIds: MutableSet<UUID> = mutableSetOf()

    @ElementCollection
    @CollectionTable(name = "product_collection", joinColumns = [JoinColumn(name = "product_id")])
    @Column(name = "term_id")
    var collectionIds: MutableSet<UUID> = mutableSetOf()
}

@Entity
@Table(name = "product_variant")
class ProductVariant(
    @Id var id: UUID,
    var productId: UUID,
    var sizeId: UUID,
    var colorId: UUID,
    var sku: String,
    @Column(precision = 12, scale = 2) var priceUsd: BigDecimal,
    var active: Boolean
)

enum class ImageStatus { PENDING, READY, REMOVED }

@Entity
@Table(name = "product_image")
class ProductImage(
    @Id var id: UUID,
    var productId: UUID,
    var objectKey: String,
    var contentType: String,
    var altEn: String,
    var altKm: String,
    @Enumerated(EnumType.STRING) var status: ImageStatus,
    var createdAt: Instant,
    var cleanupAfter: Instant? = null,
    var purgedAt: Instant? = null
)

interface CatalogTermRepository : JpaRepository<CatalogTerm, UUID> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from CatalogTerm t where t.id = :id and t.kind = :kind")
    fun lockTerm(id: UUID, kind: TermKind): CatalogTerm?
    fun findByKindOrderBySlug(kind: TermKind): List<CatalogTerm>
    fun findByKindAndActiveTrueOrderBySlug(kind: TermKind): List<CatalogTerm>
    fun findByIdAndKind(id: UUID, kind: TermKind): CatalogTerm?
}

interface ProductRepository : JpaRepository<Product, UUID> {
    fun findBySlugAndActiveTrue(slug: String): Product?
    fun findByActiveTrue(pageable: Pageable): Page<Product>

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Product p where p.id = :id")
    fun lockById(id: UUID): Product?
}

interface VariantRepository : JpaRepository<ProductVariant, UUID> {
    fun findByProductIdOrderBySku(productId: UUID): List<ProductVariant>
    fun findByIdAndProductId(id: UUID, productId: UUID): ProductVariant?
}

interface ProductImageRepository : JpaRepository<ProductImage, UUID> {
    @Query("""
        select i from ProductImage i where i.purgedAt is null and
        ((i.status = kh.bhaddict.catalog.ImageStatus.PENDING and i.createdAt <= :stale) or
        (i.status = kh.bhaddict.catalog.ImageStatus.REMOVED and (i.cleanupAfter is null or i.cleanupAfter <= :now)))
        order by i.createdAt, i.id
    """)
    fun cleanupCandidates(now: Instant, stale: Instant, page: Pageable): List<ProductImage>
    fun findByProductIdAndStatusOrderByCreatedAtAscIdAsc(productId: UUID, status: ImageStatus): List<ProductImage>
    fun findByIdAndProductId(id: UUID, productId: UUID): ProductImage?

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from ProductImage i where i.id = :id and i.productId = :productId")
    fun lockByIdAndProductId(id: UUID, productId: UUID): ProductImage?
}
