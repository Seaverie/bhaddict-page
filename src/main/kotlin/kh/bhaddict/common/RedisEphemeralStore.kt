package kh.bhaddict.common

import org.springframework.context.annotation.Profile
import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.data.redis.core.script.DefaultRedisScript
import org.springframework.stereotype.Component
import java.time.Duration

@Component
@Profile("prod")
class RedisEphemeralStore(private val redis: StringRedisTemplate) : EphemeralStore {
    override fun get(key: String): String? = redis.opsForValue().get("bhaddict:cache:$key")
    override fun put(key: String, value: String, ttl: Duration) {
        redis.opsForValue().set("bhaddict:cache:$key", value, ttl)
    }
    override fun remove(key: String) {
        redis.delete("bhaddict:cache:$key")
    }
    override fun resetRate(key: String) {
        redis.delete("bhaddict:rate:$key")
    }
    override fun permit(key: String, limit: Int, window: Duration): Boolean =
        redis.execute(INCREMENT, listOf("bhaddict:rate:$key"), limit.toString(), window.toMillis().toString()) == 1L

    private companion object {
        val INCREMENT = DefaultRedisScript(
            """
            local count = tonumber(redis.call('GET', KEYS[1]) or '0')
            if count >= tonumber(ARGV[1]) then return 0 end
            if count == 0 then
                redis.call('SET', KEYS[1], '1', 'PX', ARGV[2])
            else
                redis.call('INCR', KEYS[1])
            end
            return 1
            """.trimIndent(),
            Long::class.javaObjectType
        )
    }
}
