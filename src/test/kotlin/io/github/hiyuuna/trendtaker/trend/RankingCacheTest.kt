package io.github.hiyuuna.trendtaker.trend

import org.junit.jupiter.api.Test
import org.springframework.cache.caffeine.CaffeineCacheManager
import org.springframework.cache.support.NoOpCacheManager
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class RankingCacheTest {

    @Test
    fun rankingCacheIsRegisteredAndClearedAfterCollection() {
        val manager = CaffeineCacheManager()
        manager.setCacheNames(listOf(TrendCache.TRENDING))
        val trendCache = TrendCache(manager)

        val cache = assertNotNull(trendCache.ranking())
        var computed = 0
        repeat(2) { cache.get("key") { computed++; "value" } }
        assertEquals(1, computed)

        trendCache.evictAll()
        assertNull(cache.get("key"))
    }

    @Test
    fun withoutCaffeineRankingIsComputedEveryTime() {
        // 테스트 설정(spring.cache.type=none)처럼 캐시를 끄면 아무것도 저장하지 않는 캐시가 돌아온다.
        val cache = assertNotNull(TrendCache(NoOpCacheManager()).ranking())
        var computed = 0
        repeat(2) { cache.get("key") { computed++; "value" } }
        assertEquals(2, computed)
    }

    @Test
    fun languageNamesAreReadOnceUntilEvicted() {
        val trendCache = TrendCache(CaffeineCacheManager())
        var read = 0
        val load = { read++; setOf("kotlin") }

        repeat(3) { assertEquals(setOf("kotlin"), trendCache.languageNames(load)) }
        assertEquals(1, read)

        trendCache.evictAll()
        trendCache.languageNames(load)
        assertEquals(2, read)
    }
}
