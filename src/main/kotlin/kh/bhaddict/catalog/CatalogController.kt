package kh.bhaddict.catalog

import jakarta.validation.Valid
import kh.bhaddict.common.ApiFailure
import org.springframework.http.HttpStatus
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.*
import org.springframework.web.multipart.MultipartFile
import java.math.BigDecimal
import tools.jackson.databind.node.ObjectNode
import java.util.UUID

@RestController
@RequestMapping("/api/v1")
class CatalogController(
    private val catalog: CatalogService,
    private val media: CatalogMedia,
    private val search: ProductSearch
) {
    @PatchMapping("/admin/{kind:categories|brands|collections|sizes|colors|size-guides}/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    fun patchTerm(@PathVariable kind: String, @PathVariable id: UUID, @RequestBody changes: ObjectNode) =
        catalog.patchTerm(kind.termKind(), id, changes)

    @PatchMapping("/admin/products/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    fun patchProduct(@PathVariable id: UUID, @RequestBody changes: ObjectNode) = catalog.patchProduct(id, changes)

    @PatchMapping("/admin/products/{id}/variants/{variantId}")
    @PreAuthorize("hasRole('ADMIN')")
    fun patchVariant(@PathVariable id: UUID, @PathVariable variantId: UUID, @RequestBody changes: ObjectNode) =
        catalog.patchVariant(id, variantId, changes)
    @GetMapping("/{kind:categories|brands|collections|sizes|colors|size-guides}")
    fun terms(@PathVariable kind: String): List<TermResponse> = catalog.terms(kind.termKind(), false)

    @GetMapping("/{kind:categories|brands|collections|sizes|colors|size-guides}/{id}")
    fun term(@PathVariable kind: String, @PathVariable id: UUID): TermResponse = catalog.term(kind.termKind(), id, false)

    @GetMapping("/products")
    fun browse(
        @RequestParam q: String?,
        @RequestParam category: UUID?,
        @RequestParam size: UUID?,
        @RequestParam color: UUID?,
        @RequestParam minPrice: BigDecimal?,
        @RequestParam maxPrice: BigDecimal?,
        @RequestParam(defaultValue = "relevance") sort: String,
        @RequestParam(defaultValue = "0") page: Int,
        @RequestParam(defaultValue = "20") sizePerPage: Int
    ) = search.search(ProductSearchQuery(q, category, size, color, minPrice, maxPrice, sort, page, sizePerPage))

    @GetMapping("/products/{slug}")
    fun product(@PathVariable slug: String): ProductResponse = catalog.bySlug(slug)

    @GetMapping("/admin/{kind:categories|brands|collections|sizes|colors|size-guides}")
    fun adminTerms(@PathVariable kind: String) = catalog.terms(kind.termKind(), true)

    @GetMapping("/admin/{kind:categories|brands|collections|sizes|colors|size-guides}/{id}")
    fun adminTerm(@PathVariable kind: String, @PathVariable id: UUID) = catalog.term(kind.termKind(), id, true)

    @PostMapping("/admin/{kind:categories|brands|collections|sizes|colors|size-guides}")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.CREATED)
    fun createTerm(@PathVariable kind: String, @Valid @RequestBody input: TermInput) = catalog.saveTerm(kind.termKind(), null, input)

    @PutMapping("/admin/{kind:categories|brands|collections|sizes|colors|size-guides}/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    fun updateTerm(@PathVariable kind: String, @PathVariable id: UUID, @Valid @RequestBody input: TermInput) =
        catalog.saveTerm(kind.termKind(), id, input)

    @DeleteMapping("/admin/{kind:categories|brands|collections|sizes|colors|size-guides}/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun removeTerm(@PathVariable kind: String, @PathVariable id: UUID) = catalog.archiveTerm(kind.termKind(), id)

    @GetMapping("/admin/products")
    fun adminProducts(@RequestParam(defaultValue = "0") page: Int, @RequestParam(defaultValue = "20") sizePerPage: Int) =
        catalog.browse(page, sizePerPage, true)

    @GetMapping("/admin/products/{id}")
    fun adminProduct(@PathVariable id: UUID): ProductResponse = catalog.byAdminId(id)

    @PostMapping("/admin/products")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.CREATED)
    fun createProduct(@Valid @RequestBody input: ProductInput) = catalog.saveProduct(null, input)

    @PutMapping("/admin/products/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    fun updateProduct(@PathVariable id: UUID, @Valid @RequestBody input: ProductInput) = catalog.saveProduct(id, input)

    @DeleteMapping("/admin/products/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun removeProduct(@PathVariable id: UUID) = catalog.archiveProduct(id)

    @GetMapping("/admin/products/{id}/variants")
    fun variants(@PathVariable id: UUID) = catalog.adminVariants(id)

    @GetMapping("/admin/products/{id}/variants/{variantId}")
    fun variant(@PathVariable id: UUID, @PathVariable variantId: UUID) = catalog.adminVariant(id, variantId)

    @GetMapping("/admin/products/{id}/images")
    fun images(@PathVariable id: UUID) = media.list(id)

    @GetMapping("/admin/products/{id}/images/{imageId}")
    fun image(@PathVariable id: UUID, @PathVariable imageId: UUID) = media.get(id, imageId)

    @PatchMapping("/admin/products/{id}/images/{imageId}")
    @PreAuthorize("hasRole('ADMIN')")
    fun updateImage(@PathVariable id: UUID, @PathVariable imageId: UUID, @Valid @RequestBody input: ImageAltText) =
        media.updateAlt(id, imageId, input)

    @PostMapping("/admin/products/{id}/variants")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.CREATED)
    fun createVariant(@PathVariable id: UUID, @Valid @RequestBody input: VariantInput) = catalog.saveVariant(id, null, input)

    @PutMapping("/admin/products/{id}/variants/{variantId}")
    @PreAuthorize("hasRole('ADMIN')")
    fun updateVariant(@PathVariable id: UUID, @PathVariable variantId: UUID, @Valid @RequestBody input: VariantInput) =
        catalog.saveVariant(id, variantId, input)

    @DeleteMapping("/admin/products/{id}/variants/{variantId}")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun removeVariant(@PathVariable id: UUID, @PathVariable variantId: UUID) = catalog.archiveVariant(id, variantId)

    @PostMapping("/admin/products/{id}/images", consumes = ["multipart/form-data"])
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.CREATED)
    fun addImage(@PathVariable id: UUID, @RequestPart file: MultipartFile, @RequestParam altEn: String, @RequestParam altKm: String) =
        media.upload(id, file, altEn, altKm)

    @DeleteMapping("/admin/products/{id}/images/{imageId}")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun removeImage(@PathVariable id: UUID, @PathVariable imageId: UUID) = media.remove(id, imageId)

    private fun String.termKind() = TermKind.entries.firstOrNull { it.route == this }
        ?: throw ApiFailure(HttpStatus.NOT_FOUND, "CATALOG_NOT_FOUND", "Unknown catalog group.")
}
