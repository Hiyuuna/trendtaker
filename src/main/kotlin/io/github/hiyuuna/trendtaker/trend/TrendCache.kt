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

    companion object {
        const val TRENDING = "trending"
        const val RISING = "rising"
        const val TOPICS = "topics"
        const val LANGUAGES = "languages"
        const val LANGUAGE_TREND = "languageTrend"
        const val PICKS = "picks"
        const val REPO_DETAIL = "repoDetail"
        const val INSIGHTS = "insights"
    }
}
