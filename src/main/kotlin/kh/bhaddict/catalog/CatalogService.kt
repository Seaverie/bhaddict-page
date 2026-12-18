package kh.bhaddict.catalog

import kh.bhaddict.common.ApiFailure
import kh.bhaddict.common.AdminPatch
import kh.bhaddict.common.EphemeralStore
import kh.bhaddict.inventory.InventoryRepository
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.dao.DataAccessException
import org.springframework.data.domain.PageRequest
import org.springframework.data.domain.Sort
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionSynchronization
import org.springframework.transaction.support.TransactionSynchronizationManager
import tools.jackson.databind.ObjectMapper
import tools.jackson.databind.node.ObjectNode
import java.time.Clock
import java.time.Duration
import java.text.Normalizer
import java.util.UUID

@Service
class CatalogService(
    private val terms: CatalogTermRepository,
    private val products: ProductRepository,
    private val variants: VariantRepository,
    private val images: ProductImageRepository,
    private val imageUrls: ProductImageUrls,
    private val inventory: InventoryRepository,
    private val ledger: kh.bhaddict.orders.OrderLedger,
    private val cache: EphemeralStore,
    private val publicCache: CatalogReadCache,
    private val mapper: ObjectMapper,
    private val patch: AdminPatch,
    private val clock: Clock
) {
    @Transactional
    fun patchTerm(kind: TermKind, id: UUID, changes: ObjectNode): TermResponse {
        val row = terms.lockTerm(id, kind) ?: throw missing()
        return saveTerm(kind, id, patch.apply(
            TermInput(row.slug, row.nameEn, row.nameKm, row.detailsEn, row.detailsKm, row.active),
            changes, setOf("detailsEn", "detailsKm")
        ))
    }

    @Transactional
    fun patchProduct(id: UUID, changes: ObjectNode): ProductResponse {
        val row = products.lockById(id) ?: throw missing()
        return saveProduct(id, patch.apply(
            ProductInput(row.slug, row.nameEn, row.nameKm, row.descriptionEn, row.descriptionKm,
                row.brandId, row.sizeGuideId, row.categoryIds.toSet(), row.collectionIds.toSet(), row.active),
            changes, setOf("brandId", "sizeGuideId")
        ))
    }

    @Transactional
    fun patchVariant(productId: UUID, id: UUID, changes: ObjectNode): VariantResponse {
        products.lockById(productId) ?: throw missing()
        val row = variants.findByIdAndProductId(id, productId) ?: throw missing()
        return saveVariant(productId, id, patch.apply(
            VariantInput(row.sizeId, row.colorId, row.sku, row.priceUsd, row.active), changes
        ))
    }
    @Transactional(readOnly = true)
    fun terms(kind: TermKind, admin: Boolean): List<TermResponse> {
        if (admin) return terms.findByKindOrderBySlug(kind).map { it.response() }
        val version = try {
            cache.get(versionKey(kind)) ?: "initial"
        } catch (_: DataAccessException) {
            return publicTerms(kind)
        }
        val key = "catalog:terms:${kind.name}:$version"
        val cached = try {
            cache.get(key)?.let { mapper.readValue(it, Array<TermResponse>::class.java).toList() }
        } catch (_: DataAccessException) {
            null
        }
        if (cached != null) return cached
        return publicTerms(kind).also {
            try {
                cache.put(key, mapper.writeValueAsString(it), Duration.ofSeconds(30))
            } catch (_: DataAccessException) {
                // The database remains available for catalog reads.
            }
        }
    }

    @Transactional(readOnly = true)
    fun term(kind: TermKind, id: UUID, admin: Boolean): TermResponse =
        findTerm(kind, id).takeIf { admin || it.active }?.response() ?: throw missing()

    @Transactional
    fun saveTerm(kind: TermKind, id: UUID?, input: TermInput): TermResponse {
        val term = id?.let { terms.lockTerm(it, kind) ?: throw missing() }
            ?: CatalogTerm(UUID.randomUUID(), kind, input.slug, input.nameEn, input.nameKm, null, null)
        term.slug = input.slug
        term.nameEn = input.nameEn.trim()
        term.nameKm = input.nameKm.trim()
        term.detailsEn = input.detailsEn?.trim()
        term.detailsKm = input.detailsKm?.trim()
        term.active = input.active
        val response = unique("TERM_SLUG_IN_USE") { terms.saveAndFlush(term) }.response()
        invalidateAfterCommit(kind)
        return response
    }

    @Transactional
    fun archiveTerm(kind: TermKind, id: UUID) {
        (terms.lockTerm(id, kind) ?: throw missing()).active = false
        invalidateAfterCommit(kind)
    }

    @Transactional(readOnly = true)
    fun browse(page: Int, size: Int, admin: Boolean): PageResponse<ProductResponse> {
        if (page !in 0..10000 || size !in 1..100) throw ApiFailure(HttpStatus.BAD_REQUEST, "INVALID_PAGE", "Invalid page or page size.")
        val pageable = PageRequest.of(page, size, Sort.by(Sort.Order.desc("createdAt"), Sort.Order.asc("id")))
        val result = if (admin) products.findAll(pageable) else products.findByActiveTrue(pageable)
        val rate = ledger.rate().khrPerUsd
        return PageResponse(result.content.map { productResponse(it, admin, rate) }, page, size, result.totalElements)
    }

    @Transactional(readOnly = true)
    fun bySlug(slug: String): ProductResponse {
        val product = publicCache.read("detail", slug, PRODUCT_DETAIL) {
            val row = products.findBySlugAndActiveTrue(slug) ?: throw missing()
            productResponse(row, false, includeStock = false)
        }
        val available = inventory.availability(product.variants.map { it.id })
        return product.copy(variants = product.variants.map { it.copy(availableStock = available[it.id] ?: 0) })
    }

    @Transactional(readOnly = true)
    fun byAdminId(id: UUID): ProductResponse = productResponse(products.findById(id).orElseThrow { missing() }, true)

    @Transactional(readOnly = true)
    fun adminVariants(productId: UUID): List<VariantResponse> {
        if (!products.existsById(productId)) throw missing()
        val rate = ledger.rate().khrPerUsd
        return variants.findByProductIdOrderBySku(productId).map { it.response(rate) }
    }

    @Transactional(readOnly = true)
    fun adminVariant(productId: UUID, variantId: UUID): VariantResponse =
        variants.findByIdAndProductId(variantId, productId)?.response() ?: throw missing()

    @Transactional
    fun saveProduct(id: UUID?, input: ProductInput): ProductResponse {
        input.brandId?.let { activeTerm(TermKind.BRAND, it) }
        input.sizeGuideId?.let { activeTerm(TermKind.SIZE_GUIDE, it) }
        input.categoryIds.forEach { activeTerm(TermKind.CATEGORY, it) }
        input.collectionIds.forEach { activeTerm(TermKind.COLLECTION, it) }
        val product = id?.let { products.lockById(it) ?: throw missing() }
            ?: Product(UUID.randomUUID(), input.slug, input.nameEn, input.nameKm, input.descriptionEn, input.descriptionKm,
                input.brandId, input.sizeGuideId, input.active, clock.instant())
        product.slug = input.slug
        product.nameEn = Normalizer.normalize(input.nameEn.trim(), Normalizer.Form.NFC)
        product.nameKm = Normalizer.normalize(input.nameKm.trim(), Normalizer.Form.NFC)
        product.descriptionEn = input.descriptionEn.trim()
        product.descriptionKm = input.descriptionKm.trim()
        product.brandId = input.brandId
        product.sizeGuideId = input.sizeGuideId
        product.active = input.active
        product.categoryIds.retainAll(input.categoryIds)
        product.categoryIds.addAll(input.categoryIds)
        product.collectionIds.retainAll(input.collectionIds)
        product.collectionIds.addAll(input.collectionIds)
        publicCache.invalidateAfterCommit()
        return productResponse(unique("PRODUCT_SLUG_IN_USE") { products.saveAndFlush(product) }, true)
    }

    @Transactional
    fun archiveProduct(id: UUID) {
        (products.lockById(id) ?: throw missing()).active = false
        publicCache.invalidateAfterCommit()
    }

    @Transactional
    fun saveVariant(productId: UUID, id: UUID?, input: VariantInput): VariantResponse {
        products.lockById(productId) ?: throw missing()
        activeTerm(TermKind.SIZE, input.sizeId)
        activeTerm(TermKind.COLOR, input.colorId)
        val variant = id?.let { variants.findByIdAndProductId(it, productId) ?: throw missing() }
            ?: ProductVariant(UUID.randomUUID(), productId, input.sizeId, input.colorId, input.sku, input.priceUsd, input.active)
        variant.sizeId = input.sizeId
        variant.colorId = input.colorId
        variant.sku = input.sku
        variant.priceUsd = input.priceUsd
        variant.active = input.active
        publicCache.invalidateAfterCommit()
        return unique("VARIANT_IN_USE") { variants.saveAndFlush(variant) }.response()
    }

    @Transactional
    fun archiveVariant(productId: UUID, id: UUID) {
        products.lockById(productId) ?: throw missing()
        (variants.findByIdAndProductId(id, productId) ?: throw missing()).active = false
        publicCache.invalidateAfterCommit()
    }

    private fun findTerm(kind: TermKind, id: UUID) = terms.findByIdAndKind(id, kind) ?: throw missing()

    private fun publicTerms(kind: TermKind) = terms.findByKindAndActiveTrueOrderBySlug(kind).map { it.response() }

    private fun versionKey(kind: TermKind) = "catalog:terms-version:${kind.name}"

    private fun invalidateAfterCommit(kind: TermKind) {
        TransactionSynchronizationManager.registerSynchronization(object : TransactionSynchronization {
            override fun afterCommit() {
                try {
                    cache.put(versionKey(kind), UUID.randomUUID().toString(), Duration.ofDays(1))
                } catch (_: DataAccessException) {
                    // Existing entries expire after 30 seconds.
                }
            }
        })
    }

    private fun activeTerm(kind: TermKind, id: UUID) {
        if (!findTerm(kind, id).active) throw ApiFailure(HttpStatus.BAD_REQUEST, "INACTIVE_CATALOG_TERM", "The selected catalog value is archived.")
    }

    internal fun productResponse(
        product: Product, admin: Boolean, rate: java.math.BigDecimal = ledger.rate().khrPerUsd, includeStock: Boolean = true
    ): ProductResponse {
        val rows = variants.findByProductIdOrderBySku(product.id).filter { admin || it.active }
        val available = if (includeStock) inventory.availability(rows.map { it.id }) else emptyMap()
        val models = rows.map { it.response(rate, available[it.id] ?: 0) }
        val pictures = images.findByProductIdAndStatusOrderByCreatedAtAscIdAsc(product.id, ImageStatus.READY)
            .map { ImageResponse(it.id, imageUrls.publicUrl(it.objectKey), it.altEn, it.altKm) }
        return ProductResponse(
            product.id, product.slug, product.nameEn, product.nameKm, product.descriptionEn, product.descriptionKm,
            product.brandId, product.sizeGuideId, product.categoryIds.toSet(), product.collectionIds.toSet(),
            product.active, product.createdAt, models, pictures
        )
    }

    private fun ProductVariant.response(
        rate: java.math.BigDecimal = ledger.rate().khrPerUsd, stock: Int = inventory.get(id)?.available ?: 0
    ) =
        VariantResponse(id, sizeId, colorId, sku, priceUsd, active, stock,
            kh.bhaddict.orders.roundKhr(priceUsd.multiply(rate)))

    private companion object {
        val PRODUCT_DETAIL = object : tools.jackson.core.type.TypeReference<ProductResponse>() {}
    }

    private fun CatalogTerm.response() = TermResponse(id, kind, slug, nameEn, nameKm, detailsEn, detailsKm, active)

    private fun <T> unique(code: String, operation: () -> T): T = try {
        operation()
    } catch (_: DataIntegrityViolationException) {
        throw ApiFailure(HttpStatus.CONFLICT, code, "A conflicting catalog record already exists.")
    }

    private fun missing() = ApiFailure(HttpStatus.NOT_FOUND, "CATALOG_NOT_FOUND", "The requested catalog record was not found.")
}
