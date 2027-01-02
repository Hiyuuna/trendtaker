package io.github.hiyuuna.trendtaker.trend

import org.junit.jupiter.api.Test
import org.springframework.cache.caffeine.CaffeineCache
import org.springframework.cache.caffeine.CaffeineCacheManager
import org.springframework.cache.support.NoOpCacheManager
import java.time.Instant
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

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

    @Test
    fun trendingCacheIsBoundedByReposNotResponses() {
        val manager = CaffeineCacheManager()
        manager.setCacheNames(listOf(TrendCache.TRENDING))
        TrendCache(manager)
        val cache = manager.getCache(TrendCache.TRENDING) as CaffeineCache
        val items = List(100) { TrendItem(it + 1, "octocat/hello-$it", "https://github.com/octocat/hello-$it", 100, 10) }

        repeat(500) { cache.put("key-$it", TrendResponse("day", null, null, items)) }
        cache.nativeCache.cleanUp()

        // 100개짜리 응답 500개를 넣어도 담긴 리포 수는 정한 만큼을 넘지 않는다.
        val held = cache.nativeCache.asMap().values.sumOf { (it as TrendResponse).items.size }
        assertTrue(held in 1..TrendCache.TRENDING_MAX_ITEMS.toInt())
    }

    @Test
    fun repoFiltersAreReadOnceUntilEvicted() {
        val trendCache = TrendCache(CaffeineCacheManager())
        var read = 0
        val load = { read++; mapOf(1L to RepoFilter("Kotlin", Instant.EPOCH, null)) }

        repeat(3) { assertEquals("Kotlin", trendCache.repoFilters(load).getValue(1L).language) }
        assertEquals(1, read)

        trendCache.evictAll()
        trendCache.repoFilters(load)
        assertEquals(2, read)
    }
}
