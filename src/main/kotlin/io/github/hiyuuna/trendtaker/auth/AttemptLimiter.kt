package io.github.hiyuuna.trendtaker.auth

import com.github.benmanes.caffeine.cache.Cache
import com.github.benmanes.caffeine.cache.Caffeine
import java.time.Duration
import java.util.concurrent.atomic.AtomicInteger

/**
 * 정해진 시간 안의 시도 횟수를 센다. 처음 시도한 때부터 window가 지나면 0부터 다시 센다.
 * 개인 기록이 DB에 남지 않게 메모리에만 두고, 서버를 다시 켜면 초기화된다.
 */
class AttemptLimiter(private val limit: Int, window: Duration, maxKeys: Long = 100_000) {
    private val counts: Cache<String, AtomicInteger> = Caffeine.newBuilder()
        .expireAfterWrite(window)
        .maximumSize(maxKeys)
        .build()

    fun isBlocked(key: String): Boolean = (counts.getIfPresent(key)?.get() ?: 0) >= limit

    fun record(key: String) {
        counts.get(key) { AtomicInteger() }.incrementAndGet()
    }

    fun reset(key: String) {
        counts.invalidate(key)
    }
}
