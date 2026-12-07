package io.github.hiyuuna.trendtaker.trend

import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import kotlin.test.assertNotSame
import kotlin.test.assertSame

@SpringBootTest(properties = ["spring.cache.type=caffeine"])
class TrendCacheTest {

    @Autowired
    lateinit var trendService: TrendService

    @Autowired
    lateinit var trendCache: TrendCache

    @Test
    fun trendingIsCachedUntilEvicted() {
        trendCache.evictAll()
        val first = trendService.trending(10)

        assertSame(first, trendService.trending(10))

        trendCache.evictAll()
        assertNotSame(first, trendService.trending(10))
    }
}
