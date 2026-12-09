package io.github.hiyuuna.trendtaker.web

import io.github.hiyuuna.trendtaker.trend.TopicGroupService
import io.github.hiyuuna.trendtaker.trend.TrendCache
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.http.CacheControl
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

// 테스트 설정은 캐시를 꺼 두므로(spring.cache.type=none) 이 테스트만 Caffeine 캐시를 켠다.
@SpringBootTest(properties = ["spring.cache.type=caffeine"])
class CacheStatsControllerTest {

    @Autowired
    lateinit var controller: CacheStatsController

    @Autowired
    lateinit var topicGroupService: TopicGroupService

    @Autowired
    lateinit var trendCache: TrendCache

    private fun topics() = controller.caches().body!!.single { it.name == TrendCache.TOPICS }

    @Test
    fun repeatedRequestIsCountedAsCacheHit() {
        trendCache.evictAll()
        val before = topics()

        topicGroupService.weekly()
        topicGroupService.weekly()

        val after = topics()
        assertEquals(before.misses + 1, after.misses)
        assertEquals(before.hits + 1, after.hits)
        assertNotNull(after.hitRate)
        assertTrue(controller.caches().headers.cacheControl == CacheControl.noStore().headerValue)
    }
}
