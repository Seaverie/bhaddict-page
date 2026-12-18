package kh.bhaddict.common

import org.springframework.context.annotation.Profile
import org.springframework.stereotype.Component
import java.time.Clock
import java.time.Duration
import java.time.Instant

interface EphemeralStore {
    fun get(key: String): String?
    fun put(key: String, value: String, ttl: Duration)
    fun remove(key: String)
    fun permit(key: String, limit: Int, window: Duration): Boolean
    fun resetRate(key: String)
}

@Component
@Profile("!prod")
class InMemoryEphemeralStore(private val clock: Clock) : EphemeralStore {
    private data class Entry(val value: String, val expiresAt: Instant)
    private val cache = linkedMapOf<String, Entry>()
    private val counts = mutableMapOf<String, Entry>()

    @Synchronized
    override fun get(key: String): String? {
        val entry = cache[key] ?: return null
        if (entry.expiresAt.isAfter(clock.instant())) return entry.value
        cache.remove(key)
        return null
    }

    @Synchronized
    override fun put(key: String, value: String, ttl: Duration) {
        cache.remove(key)
        if (cache.size >= CAPACITY) cache.remove(cache.keys.first())
        cache[key] = Entry(value, clock.instant().plus(ttl))
    }

    @Synchronized
    override fun remove(key: String) {
        cache.remove(key)
    }

    @Synchronized
    override fun resetRate(key: String) {
        counts.remove(key)
    }

    @Synchronized
    override fun permit(key: String, limit: Int, window: Duration): Boolean {
        val now = clock.instant()
        val current = counts[key]?.takeIf { it.expiresAt.isAfter(now) }
        if (current == null && counts.size >= CAPACITY) {
            counts.values.removeIf { !it.expiresAt.isAfter(now) }
            if (counts.size >= CAPACITY) return false
        }
        val count = current?.value?.toInt() ?: 0
        if (count >= limit) return false
        counts[key] = Entry((count + 1).toString(), current?.expiresAt ?: now.plus(window))
        return true
    }

    private companion object { const val CAPACITY = 10_000 }
}
