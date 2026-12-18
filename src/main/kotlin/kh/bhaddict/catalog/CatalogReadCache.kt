package kh.bhaddict.catalog

import kh.bhaddict.common.EphemeralStore
import org.springframework.stereotype.Component
import org.springframework.transaction.support.TransactionSynchronization
import org.springframework.transaction.support.TransactionSynchronizationManager
import tools.jackson.core.type.TypeReference
import tools.jackson.databind.ObjectMapper
import java.security.MessageDigest
import java.time.Duration
import java.util.HexFormat
import java.util.UUID

@Component
class CatalogReadCache(private val store: EphemeralStore, private val mapper: ObjectMapper) {
    fun <T : Any> read(scope: String, input: Any, type: TypeReference<T>, load: () -> T): T {
        val key = try {
            val revision = store.get(REVISION) ?: "initial"
            val digest = MessageDigest.getInstance("SHA-256").digest(mapper.writeValueAsBytes(input))
            "catalog:public:$revision:$scope:${HexFormat.of().formatHex(digest)}"
        } catch (_: RuntimeException) {
            return load()
        }
        try {
            store.get(key)?.let { return mapper.readValue(it, type) }
        } catch (_: RuntimeException) {
            // A stale or unavailable cache entry can be rebuilt from the catalog.
        }
        val result = load()
        runCatching { store.put(key, mapper.writeValueAsString(result), Duration.ofSeconds(30)) }
        return result
    }

    fun invalidateAfterCommit() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(object : TransactionSynchronization {
                override fun afterCommit() = advanceRevision()
            })
        } else {
            advanceRevision()
        }
    }

    private fun advanceRevision() {
        runCatching { store.put(REVISION, UUID.randomUUID().toString(), Duration.ofDays(1)) }
    }

    private companion object { const val REVISION = "catalog:public-revision" }
}
