package kh.bhaddict.catalog

import kh.bhaddict.common.ApiFailure
import org.springframework.beans.factory.annotation.Value
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Component
import software.amazon.awssdk.core.exception.SdkException
import software.amazon.awssdk.core.sync.RequestBody
import software.amazon.awssdk.regions.Region
import software.amazon.awssdk.services.s3.S3Client
import java.net.URI
import java.time.Duration

@Component
class S3ImageStorage(
    @Value("\${bhaddict.images.bucket:}") bucketName: String,
    @Value("\${bhaddict.images.region:us-east-1}") region: String,
    @Value("\${bhaddict.images.endpoint:}") endpoint: String
) : ImageStorage, AutoCloseable {
    private val bucket = bucketName
    private val client = S3Client.builder().region(Region.of(region)).apply {
        overrideConfiguration { it.apiCallTimeout(Duration.ofSeconds(30)) }
        if (endpoint.isNotBlank()) {
            endpointOverride(URI.create(endpoint))
            forcePathStyle(true)
        }
    }.build()

    override fun upload(key: String, bytes: ByteArray) = withStorage {
        client.putObject({
            it.bucket(bucket).key(key).contentType("image/png").cacheControl("public, max-age=86400")
        }, RequestBody.fromBytes(bytes))
    }

    override fun delete(key: String) = withStorage {
        client.deleteObject { it.bucket(bucket).key(key) }
    }

    override fun close() = client.close()

    private fun withStorage(action: () -> Unit) {
        if (bucket.isBlank()) throw unavailable()
        try {
            action()
        } catch (_: SdkException) {
            throw unavailable()
        }
    }

    private fun unavailable() = ApiFailure(HttpStatus.SERVICE_UNAVAILABLE, "IMAGE_STORAGE_UNAVAILABLE", "Image storage is unavailable.")
}
