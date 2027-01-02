package io.github.hiyuuna.trendtaker.trend

import com.github.benmanes.caffeine.cache.Caffeine
import org.springframework.cache.Cache
import org.springframework.cache.CacheManager
import org.springframework.cache.annotation.EnableCaching
import org.springframework.cache.caffeine.CaffeineCacheManager
import org.springframework.context.annotation.Configuration
import org.springframework.stereotype.Component
import java.time.Duration
import java.util.concurrent.Callable

@Configuration
@EnableCaching
class CacheConfig

@Component
class TrendCache(private val cacheManager: CacheManager) {

    init {
        // 순위 계산 결과(후보 수천 개)는 한 항목이 커서, 다른 캐시(최대 500개)와 따로 작게 잡는다.
        // 같은 매니저에 등록해 두면 수집이 끝날 때 evictAll()이 같이 비운다.
        (cacheManager as? CaffeineCacheManager)?.registerCustomCache(
            RANKING,
            Caffeine.newBuilder().maximumSize(RANKING_MAX).expireAfterWrite(Duration.ofHours(6)).build(),
        )
        // 순위 응답은 날짜, 기간, 정렬, 개수 조합이 많다. 응답 수로만 묶으면 100개짜리 응답 500개가 힙을 40MB 넘게 차지할 수 있어서,
        // 담긴 리포 수를 합쳐서 묶는다.
        (cacheManager as? CaffeineCacheManager)?.registerCustomCache(
            TRENDING,
            Caffeine.newBuilder()
                .maximumWeight(TRENDING_MAX_ITEMS)
                .weigher<Any, Any> { _, value -> 1 + ((value as? TrendResponse)?.items?.size ?: 0) }
                .expireAfterWrite(Duration.ofHours(6))
                .recordStats()
                .build(),
        )
    }

    /** 캐시 매니저에 이 캐시가 없으면 null이고, 그때는 매번 계산한다. */
    fun ranking(): Cache? = cacheManager.getCache(RANKING)

    /** 리포에 실제로 쓰인 언어 이름(소문자). 수집이 끝나 캐시가 비워진 뒤 한 번만 읽는다. */
    fun languageNames(load: () -> Set<String>): Set<String> =
        cacheManager.getCache(LANGUAGE_NAMES)?.get(LANGUAGE_NAMES, Callable { load() }) ?: load()

    /**
     * 순위 후보를 거를 때 쓰는 리포별 값. 순위를 하나 계산할 때마다 리포 수천 개를 다시 읽던 것을 수집 한 번에 한 번만 읽는다.
     * 어느 기간, 정렬, 언어를 물어도 같은 값을 쓴다.
     */
    fun repoFilters(load: () -> Map<Long, RepoFilter>): Map<Long, RepoFilter> =
        cacheManager.getCache(REPO_FILTERS)?.get(REPO_FILTERS, Callable { load() }) ?: load()

    fun evictAll() {
        cacheManager.cacheNames.forEach { cacheManager.getCache(it)?.clear() }
    }

    /** 오늘의 리포가 바뀌면 그 목록만 다시 읽으면 된다. 켜질 때 미리 계산해 둔 순위까지 비우지 않는다. */
    fun evictPicks() {
        cacheManager.getCache(PICKS)?.clear()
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
        const val TOP_RANKS = "topRanks"
        const val UNTRACKED = "untracked"
        const val LANGUAGE_NAMES = "languageNames"
        const val DAY_STATS = "dayStats"
        const val DAY_COUNTS = "dayCounts"
        const val REPO_FILTERS = "repoFilters"
        const val RANKING = "ranking"
        const val RANKING_MAX = 16L
        const val TRENDING_MAX_ITEMS = 10_000L
    }
}
