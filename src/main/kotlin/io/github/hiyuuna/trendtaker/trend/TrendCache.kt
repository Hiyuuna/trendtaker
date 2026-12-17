package io.github.hiyuuna.trendtaker.trend

import org.springframework.cache.CacheManager
import org.springframework.cache.annotation.EnableCaching
import org.springframework.context.annotation.Configuration
import org.springframework.stereotype.Component

@Configuration
@EnableCaching
class CacheConfig

@Component
class TrendCache(private val cacheManager: CacheManager) {

    fun evictAll() {
        cacheManager.cacheNames.forEach { cacheManager.getCache(it)?.clear() }
    }

    /** 과거 별 추이를 채운 뒤에는 리포 상세만 다시 만들면 된다. 순위 캐시는 그대로 둔다. */
    fun evictDetail() {
        cacheManager.getCache(REPO_DETAIL)?.clear()
    }

    companion object {
        const val TRENDING = "trending"
        const val RISING = "rising"
        const val STREAKS = "streaks"
        const val TOPICS = "topics"
        const val OWNERS = "owners"
        const val LANGUAGES = "languages"
        const val LANGUAGE_TREND = "languageTrend"
        const val PICKS = "picks"
        const val REPO_DETAIL = "repoDetail"
        const val INSIGHTS = "insights"
        const val CATALOG = "repoCatalog"
        const val RANK_TABLE = "rankTable"
    }
}
