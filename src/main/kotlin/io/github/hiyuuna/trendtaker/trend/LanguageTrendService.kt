package io.github.hiyuuna.trendtaker.trend

import io.github.hiyuuna.trendtaker.repo.RepoRepository
import org.springframework.cache.annotation.Cacheable
import org.springframework.stereotype.Service
import java.time.LocalDate

data class LanguageTrend(
    val language: String,
    val count: Int,
    val previousCount: Int?,
)

data class LanguageTrendResponse(
    val from: LocalDate?,
    val to: LocalDate?,
    val previousFrom: LocalDate?,
    val previousTo: LocalDate?,
    val languages: List<LanguageTrend>,
)

@Service
class LanguageTrendService(
    private val trendService: TrendService,
    private val repoRepository: RepoRepository,
) {

    // 이번 주와 지난주 주간 상위 100개를 언어별로 세서 비교한다.
    @Cacheable(TrendCache.LANGUAGE_TREND, sync = true)
    fun weekly(): LanguageTrendResponse {
        val top = trendService.topRepoIds(TrendService.MAX_LIMIT, TrendPeriod.WEEK)
        val previous = top.from
            ?.let { trendService.topRepoIdsBefore(TrendService.MAX_LIMIT, TrendPeriod.WEEK, it) }
            ?.takeIf { it.from != null }
        val current = languageCounts(top.repoIds)
        val before = previous?.let { languageCounts(it.repoIds) }
        val languages = current
            .map { (language, count) -> LanguageTrend(language, count, before?.let { it[language] ?: 0 }) }
            .sortedWith(compareByDescending<LanguageTrend> { it.count }.thenBy { it.language })
        return LanguageTrendResponse(top.from, top.to, previous?.from, previous?.to, languages)
    }

    private fun languageCounts(repoIds: List<Long>): Map<String, Int> =
        repoRepository.findFilterRows(repoIds)
            .mapNotNull { it.language }
            .groupingBy { it }
            .eachCount()
}
