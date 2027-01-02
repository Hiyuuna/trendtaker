package io.github.hiyuuna.trendtaker.auth

import com.github.benmanes.caffeine.cache.Cache
import com.github.benmanes.caffeine.cache.Caffeine
import java.time.Duration
import java.util.concurrent.atomic.AtomicInteger

/**
 * 정해진 시간 안의 시도 횟수를 센다. 처음 시도한 때부터 window가 지나면 0부터 다시 센다.
 * 개인 기록이 DB에 남지 않게 메모리에만 두고, 서버를 다시 켜면 초기화된다.
 */
class AttemptLimiter(private val limit: Int, window: Duration, maxKeys: Long = 20_000) {
    private val counts: Cache<String, AtomicInteger> = Caffeine.newBuilder()
        .expireAfterWrite(window)
        .maximumSize(maxKeys)
        .build()

    fun isBlocked(key: String): Boolean = (counts.getIfPresent(key)?.get() ?: 0) >= limit

    /**
     * 한 번을 미리 쓰고, 남은 횟수가 있었으면 true. 확인과 기록을 따로 하면 그 사이에 들어온 요청이 모두 통과해서,
     * 동시에 보낸 요청은 제한을 넘겨도 막히지 않는다.
     */
    fun tryTake(key: String): Boolean = counts.get(key) { AtomicInteger() }.incrementAndGet() <= limit

    /** 미리 쓴 한 번을 돌려준다. 실패만 세는 곳에서 시도가 성공했을 때 부른다. */
    fun giveBack(key: String) {
        counts.getIfPresent(key)?.updateAndGet { maxOf(it - 1, 0) }
    }

    fun reset(key: String) {
        counts.invalidate(key)
    }
}
