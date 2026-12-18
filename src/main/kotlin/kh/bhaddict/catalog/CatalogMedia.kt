package kh.bhaddict.catalog

import kh.bhaddict.common.ApiFailure
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size
import org.springframework.beans.factory.annotation.Value
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Component
import org.springframework.stereotype.Service
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import org.springframework.web.multipart.MultipartFile
import org.springframework.data.domain.PageRequest
import org.slf4j.LoggerFactory
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.time.Clock
import java.util.UUID
import javax.imageio.ImageIO

data class ImageAltText(
    @field:NotBlank @field:Size(max = 160) val altEn: String,
    @field:NotBlank @field:Size(max = 160) val altKm: String
)

interface ImageStorage {
    fun upload(key: String, bytes: ByteArray)
    fun delete(key: String)
}

@Component
class ProductImageUrls(@Value("\${bhaddict.images.public-base-url:}") base: String) {
    private val publicBase = base.trimEnd('/')

    fun publicUrl(key: String): String {
        if (publicBase.isBlank()) throw ApiFailure(HttpStatus.SERVICE_UNAVAILABLE, "IMAGE_STORAGE_UNAVAILABLE", "Image storage is unavailable.")
        return "$publicBase/$key"
    }
}

@Service
class CatalogMedia(
    private val images: ProductImageRepository,
    private val products: ProductRepository,
    private val storage: ImageStorage,
    private val urls: ProductImageUrls,
    private val clock: Clock,
    private val publicCache: CatalogReadCache,
    manager: PlatformTransactionManager
) {
    private val tx = TransactionTemplate(manager)
    private val logger = LoggerFactory.getLogger(javaClass)

    fun upload(productId: UUID, file: MultipartFile, altEn: String, altKm: String): ImageResponse {
        if (altEn.isBlank() || altKm.isBlank() || altEn.length > 160 || altKm.length > 160) {
            throw ApiFailure(HttpStatus.BAD_REQUEST, "INVALID_IMAGE_ALT", "Provide English and Khmer descriptions of up to 160 characters.")
        }
        val imageBytes = normalize(file)
        val id = UUID.randomUUID()
        val key = "products/$productId/$id.png"
        val url = urls.publicUrl(key)
        tx.executeWithoutResult {
            products.lockById(productId) ?: throw missing()
            images.save(ProductImage(id, productId, key, "image/png", altEn.trim(), altKm.trim(), ImageStatus.PENDING, clock.instant()))
        }
        try {
            storage.upload(key, imageBytes)
        } catch (failure: RuntimeException) {
            tx.executeWithoutResult {
                images.lockByIdAndProductId(id, productId)?.takeIf { it.status == ImageStatus.PENDING }?.let {
                    it.status = ImageStatus.REMOVED
                }
            }
            throw failure
        }
        tx.executeWithoutResult {
            val image = images.lockByIdAndProductId(id, productId) ?: throw missing()
            check(image.status == ImageStatus.PENDING)
            image.status = ImageStatus.READY
            publicCache.invalidateAfterCommit()
        }
        return ImageResponse(id, url, altEn.trim(), altKm.trim())
    }

    fun remove(productId: UUID, id: UUID) {
        val key = tx.execute {
            val image = images.lockByIdAndProductId(id, productId) ?: throw missing()
            if (image.status == ImageStatus.PENDING) {
                throw ApiFailure(HttpStatus.CONFLICT, "IMAGE_UPLOAD_INCOMPLETE", "The image upload has not completed.")
            }
            if (image.purgedAt != null || image.cleanupAfter?.isAfter(clock.instant()) == true) return@execute null
            image.status = ImageStatus.REMOVED
            image.cleanupAfter = clock.instant().plusSeconds(60)
            publicCache.invalidateAfterCommit()
            image.objectKey
        } ?: return
        purge(productId, id, key)
    }

    fun recover() {
        val now = clock.instant()
        val stale = now.minusSeconds(900)
        for (candidate in images.cleanupCandidates(now, stale, PageRequest.of(0, 25))) {
            val key = tx.execute {
                val row = images.lockByIdAndProductId(candidate.id, candidate.productId) ?: return@execute null
                if (row.purgedAt != null || row.cleanupAfter?.isAfter(now) == true ||
                    row.status == ImageStatus.READY || (row.status == ImageStatus.PENDING && row.createdAt.isAfter(stale))
                ) return@execute null
                row.status = ImageStatus.REMOVED
                row.cleanupAfter = now.plusSeconds(60)
                row.objectKey
            } ?: continue
            try {
                purge(candidate.productId, candidate.id, key)
            } catch (failure: RuntimeException) {
                logger.warn("Image cleanup will retry for {} ({})", candidate.id, failure.javaClass.simpleName)
            }
        }
    }

    private fun purge(productId: UUID, id: UUID, key: String) {
        storage.delete(key)
        tx.executeWithoutResult {
            val image = images.lockByIdAndProductId(id, productId) ?: throw missing()
            image.purgedAt = clock.instant()
        }
    }

    fun list(productId: UUID): List<ImageResponse> {
        if (!products.existsById(productId)) throw missing()
        return images.findByProductIdAndStatusOrderByCreatedAtAscIdAsc(productId, ImageStatus.READY).map(::view)
    }

    fun get(productId: UUID, id: UUID): ImageResponse =
        images.findByIdAndProductId(id, productId)?.takeIf { it.status == ImageStatus.READY }?.let(::view) ?: throw missing()

    fun updateAlt(productId: UUID, id: UUID, alt: ImageAltText): ImageResponse = checkNotNull(tx.execute {
        val image = images.lockByIdAndProductId(id, productId)?.takeIf { it.status == ImageStatus.READY } ?: throw missing()
        image.altEn = alt.altEn.trim()
        image.altKm = alt.altKm.trim()
        publicCache.invalidateAfterCommit()
        view(image)
    })

    private fun view(image: ProductImage) =
        ImageResponse(image.id, urls.publicUrl(image.objectKey), image.altEn, image.altKm)

    private fun normalize(file: MultipartFile): ByteArray {
        if (file.size !in 1..MAX_UPLOAD_BYTES) throw invalidImage()
        try {
            return file.inputStream.use { raw ->
                val input = ImageIO.createImageInputStream(raw) ?: throw invalidImage()
                input.use {
                    val reader = ImageIO.getImageReaders(it).asSequence().firstOrNull() ?: throw invalidImage()
                    try {
                        if (reader.formatName.lowercase() !in setOf("jpeg", "png")) throw invalidImage()
                        reader.setInput(it, true, true)
                        val width = reader.getWidth(0)
                        val height = reader.getHeight(0)
                        if (width !in 1..4000 || height !in 1..4000 || width.toLong() * height > 8_000_000) throw invalidImage()
                        val decoded = reader.read(0) ?: throw invalidImage()
                        ByteArrayOutputStream().apply {
                            if (!ImageIO.write(decoded, "png", this) || size() > MAX_UPLOAD_BYTES * 4) throw invalidImage()
                        }.toByteArray()
                    } finally {
                        reader.dispose()
                    }
                }
            }
        } catch (_: IOException) {
            throw invalidImage()
        }
    }

    private fun missing() = ApiFailure(HttpStatus.NOT_FOUND, "CATALOG_NOT_FOUND", "The requested catalog record was not found.")
    private fun invalidImage() = ApiFailure(HttpStatus.BAD_REQUEST, "INVALID_IMAGE", "Upload a valid JPEG or PNG within the size limits.")

    private companion object { const val MAX_UPLOAD_BYTES = 5L * 1024 * 1024 }
}
