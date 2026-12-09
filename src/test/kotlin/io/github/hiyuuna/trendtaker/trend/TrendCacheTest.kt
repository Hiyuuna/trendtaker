package io.github.hiyuuna.trendtaker.trend

import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.cache.CacheManager
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertSame

@SpringBootTest(properties = ["spring.cache.type=caffeine"])
class TrendCacheTest {

    @Autowired
    lateinit var trendService: TrendService

    @Autowired
    lateinit var trendCache: TrendCache

    @Autowired
    lateinit var cacheManager: CacheManager

    @Autowired
    lateinit var repoDetailService: RepoDetailService

    @Test
    fun trendingIsCachedUntilEvicted() {
        trendCache.evictAll()
        val first = trendService.trending(10)

        assertSame(first, trendService.trending(10))

        trendCache.evictAll()
        assertNotSame(first, trendService.trending(10))
    }

    @Test
    fun unknownRepoDetailIsNotCached() {
        trendCache.evictAll()

        assertNull(repoDetailService.detail("nobody/not-tracked-repo"))

        assertNull(cacheManager.getCache(TrendCache.REPO_DETAIL)!!.get("nobody/not-tracked-repo"))
    }
}
