package kh.bhaddict.catalog

import jakarta.validation.constraints.DecimalMin
import jakarta.validation.constraints.Digits
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Pattern
import jakarta.validation.constraints.Size
import java.math.BigDecimal
import java.time.Instant
import java.util.UUID

data class TermInput(
    @field:Pattern(regexp = "[a-z0-9]+(?:-[a-z0-9]+)*") @field:Size(max = 100) val slug: String,
    @field:NotBlank @field:Size(max = 160) val nameEn: String,
    @field:NotBlank @field:Size(max = 160) val nameKm: String,
    @field:Size(max = 10_000) val detailsEn: String? = null,
    @field:Size(max = 10_000) val detailsKm: String? = null,
    val active: Boolean = true
)

data class TermResponse(
    val id: UUID, val kind: TermKind, val slug: String, val nameEn: String,
    val nameKm: String, val detailsEn: String?, val detailsKm: String?, val active: Boolean
)

data class ProductInput(
    @field:Pattern(regexp = "[a-z0-9]+(?:-[a-z0-9]+)*") @field:Size(max = 100) val slug: String,
    @field:NotBlank @field:Size(max = 160) val nameEn: String,
    @field:NotBlank @field:Size(max = 160) val nameKm: String,
    @field:NotBlank @field:Size(max = 10_000) val descriptionEn: String,
    @field:NotBlank @field:Size(max = 10_000) val descriptionKm: String,
    val brandId: UUID? = null,
    val sizeGuideId: UUID? = null,
    @field:Size(max = 25) val categoryIds: Set<UUID> = emptySet(),
    @field:Size(max = 25) val collectionIds: Set<UUID> = emptySet(),
    val active: Boolean = false
)

data class VariantInput(
    val sizeId: UUID,
    val colorId: UUID,
    @field:Pattern(regexp = "[A-Z0-9][A-Z0-9_-]{0,63}") val sku: String,
    @field:DecimalMin("0.01") @field:Digits(integer = 10, fraction = 2) val priceUsd: BigDecimal,
    val active: Boolean = true
)

data class VariantResponse(
    val id: UUID, val sizeId: UUID, val colorId: UUID, val sku: String,
    val priceUsd: BigDecimal, val active: Boolean, val availableStock: Int, val priceKhr: BigDecimal
)
data class ImageResponse(val id: UUID, val url: String, val altEn: String, val altKm: String)
data class ProductResponse(
    val id: UUID, val slug: String, val nameEn: String, val nameKm: String,
    val descriptionEn: String, val descriptionKm: String, val brandId: UUID?, val sizeGuideId: UUID?,
    val categoryIds: Set<UUID>, val collectionIds: Set<UUID>, val active: Boolean,
    val createdAt: Instant, val variants: List<VariantResponse>, val images: List<ImageResponse>
)

data class PageResponse<T>(val items: List<T>, val page: Int, val pageSize: Int, val total: Long)
