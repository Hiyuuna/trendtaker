package io.github.hiyuuna.trendtaker.trend

import io.github.hiyuuna.trendtaker.repo.RepoRepository
import io.github.hiyuuna.trendtaker.repo.RepoSnapshot
import io.github.hiyuuna.trendtaker.repo.RepoSnapshotRepository
import org.springframework.cache.annotation.Cacheable
import org.springframework.stereotype.Service
import java.time.LocalDate
import java.time.ZoneOffset

@Service
class TrendService(
    private val snapshotRepository: RepoSnapshotRepository,
    private val repoRepository: RepoRepository,
    rankingStrategies: List<RankingStrategy>,
    private val trendCache: TrendCache,
) {
    private val strategies = rankingStrategies.associateBy { it.sort }

    init {
        val missing = TrendSort.entries - strategies.keys
        check(missing.isEmpty()) { "no ranking strategy for $missing" }
    }

    @Cacheable(TrendCache.TRENDING)
    fun trending(
        limit: Int,
        date: LocalDate? = null,
        period: TrendPeriod = TrendPeriod.DAY,
        sort: TrendSort = TrendSort.GAINED,
        language: String? = null,
        newOnly: Boolean = false,
    ): TrendResponse {
        val label = period.name.lowercase()
        val sortLabel = sort.name.lowercase()
        val to = latestDayUpTo(date)
            ?: return TrendResponse(label, null, null, emptyList(), sort = sortLabel, language = language)
        val from = baselineDay(to, period)
            ?: return TrendResponse(label, null, to, emptyList(), sort = sortLabel, language = language)

        val current = ranking(to, from, sort, language, newOnly)
        val gains = current.top(limit.coerceIn(1, MAX_LIMIT))
        val previousFrom = baselineDay(from, period)
        val previousRanks = previousFrom
            ?.let { ranking(from, it, sort, language, newOnly).all() }
            ?.mapIndexed { index, gain -> gain.repoId to index + 1 }
            ?.toMap()
            ?: emptyMap()

        val repos = repoRepository.findAllById(gains.map { it.repoId }).associateBy { it.id }
        val items = gains.mapIndexed { index, gain ->
            val repo = repos.getValue(gain.repoId)
            TrendItem(
                index + 1, repo.fullName, repo.htmlUrl, gain.stars, gain.gained,
                previousRanks[gain.repoId], gain.forksGained, gain.issuesGained, gain.watchersGained,
                repo.language, repo.topics, repo.description,
            )
        }
        return TrendResponse(label, from, to, items, previousFrom, sortLabel, current.watcherWeight, language)
    }

    fun topRepoIds(limit: Int, period: TrendPeriod): TopRepos {
        val to = latestDayUpTo(null) ?: return TopRepos(null, null, emptyList())
        val from = baselineDay(to, period) ?: return TopRepos(null, to, emptyList())
        return TopRepos(from, to, ranking(to, from, TrendSort.GAINED).top(limit).map { it.repoId })
    }

    fun topRepoIdsBefore(limit: Int, period: TrendPeriod, to: LocalDate): TopRepos {
        val from = baselineDay(to, period) ?: return TopRepos(null, to, emptyList())
        return TopRepos(from, to, ranking(to, from, TrendSort.GAINED).top(limit).map { it.repoId })
    }

    /** 이번 주 순위 후보 전체의 별 수와 증가. 주인별 순위처럼 리포를 다시 묶어 세는 곳에서 쓴다. */
    fun weeklyGains(): WeeklyGains {
        val to = latestDayUpTo(null) ?: return WeeklyGains(null, null, emptyList())
        val from = baselineDay(to, TrendPeriod.WEEK) ?: return WeeklyGains(null, to, emptyList())
        return WeeklyGains(from, to, ranking(to, from, TrendSort.GAINED).all())
    }

    fun standing(repoId: Long, period: TrendPeriod): Standing {
        val (to, from) = periodDays(period) ?: return Standing(null, null)
        return standingAt(repoId, to, from)
    }

    fun dailyRanks(repoId: Long, days: Int): List<DailyRank> =
        recentDayPairs(days).map { (to, from) -> DailyRank(to, standingAt(repoId, to, from).rank) }

    /** 기간(일, 주, 월) 순위를 계산할 기준일과 비교일. 데이터가 모자라면 null. */
    fun periodDays(period: TrendPeriod): Pair<LocalDate, LocalDate>? {
        val to = latestDayUpTo(null) ?: return null
        val from = baselineDay(to, period) ?: return null
        return to to from
    }

    /** 최근 days개의 (기준일, 전날) 쌍을 오래된 날부터 돌려준다. 상세 화면의 30일 일간 순위에 쓴다. */
    fun recentDayPairs(days: Int): List<Pair<LocalDate, LocalDate>> {
        val pairs = mutableListOf<Pair<LocalDate, LocalDate>>()
        var to = snapshotRepository.findLatestCapturedOn() ?: return pairs
        repeat(days) {
            val from = snapshotRepository.findLatestCapturedOnBefore(to) ?: return pairs.reversed()
            pairs += to to from
            to = from
        }
        return pairs.reversed()
    }

    /**
     * 한 구간(from → to)의 별 증가 순위를 리포 ID → (순위, 증가량) 표로 만든다.
     * 이 표는 어느 리포 상세를 열든 같다. 그래서 리포마다 순위 전체를 다시 계산하지 않도록 구간별로 캐시하고,
     * 수집이 끝나면 TrendCache.evictAll()이 다른 캐시와 함께 비운다.
     * 같은 클래스 안에서 부르면 캐시를 거치지 않으니, 캐시를 쓰려면 다른 빈(RepoDetailService)에서 부른다.
     */
    @Cacheable(TrendCache.RANK_TABLE, key = "#to.toString() + '/' + #from.toString()")
    fun rankTable(to: LocalDate, from: LocalDate): Map<Long, Standing> {
        val table = HashMap<Long, Standing>()
        ranking(to, from, TrendSort.GAINED).all().forEachIndexed { index, gain ->
            table.putIfAbsent(gain.repoId, Standing(if (index < MAX_LIMIT) index + 1 else null, gain.gained))
        }
        return table
    }

    private fun standingAt(repoId: Long, to: LocalDate, from: LocalDate): Standing =
        rankTable(to, from)[repoId] ?: Standing(null, null)

    @Cacheable(TrendCache.LANGUAGES)
    fun languages(limit: Int): List<LanguageCount> {
        val to = snapshotRepository.findLatestCapturedOn() ?: return emptyList()
        val repoIds = snapshotRepository.findByCapturedOn(to).map { it.repoId }
        // 언어 개수만 세므로 리포 엔티티(토픽, 설명) 대신 필요한 칸만 읽는다.
        return repoRepository.findFilterRows(repoIds)
            .mapNotNull { it.language }
            .groupingBy { it }
            .eachCount()
            .map { (language, count) -> LanguageCount(language, count) }
            .sortedWith(compareByDescending<LanguageCount> { it.count }.thenBy { it.language })
            .take(limit)
    }

    /**
     * 순위 계산 결과를 구간, 정렬, 필터별로 캐시한다. 일간 순위 한 번에 오늘 순위와 비교용 이전 순위를 계산하고,
     * 리포 상세(rankTable), 주인별 순위(weeklyGains)도 같은 계산을 다시 했다. 이제 한 번 계산하면 함께 쓴다.
     * 같은 키를 동시에 요청하면 한 요청만 계산하고 나머지는 결과를 기다린다.
     */
    private fun ranking(
        to: LocalDate,
        from: LocalDate,
        sort: TrendSort,
        language: String? = null,
        newOnly: Boolean = false,
    ): Ranking {
        val cache = trendCache.ranking() ?: return computeRanking(to, from, sort, language, newOnly)
        val key = RankingKey(to, from, sort, language?.lowercase(), newOnly)
        return cache.get(key) { computeRanking(to, from, sort, language, newOnly) }!!
    }

    private data class RankingKey(
        val to: LocalDate,
        val from: LocalDate,
        val sort: TrendSort,
        val language: String?,
        val newOnly: Boolean,
    )

    private fun computeRanking(
        to: LocalDate,
        from: LocalDate,
        sort: TrendSort,
        language: String?,
        newOnly: Boolean,
    ): Ranking {
        val latest = snapshotRepository.findByCapturedOn(to)
        if (latest.isEmpty()) return Ranking(emptyList(), compareBy<Gain> { it.repoId })
        // 비교일에 찍힌 스냅샷은 날짜 하나로 바로 읽고, 그날 빠진 리포만 리포별 최신값을 찾는다.
        // 예전에는 후보 전부에 리포별 최신 날짜를 찾는 하위 쿼리를 돌려서 수천 번 반복됐다.
        val before = HashMap<Long, RepoSnapshot>()
        snapshotRepository.findByCapturedOn(from).associateByTo(before) { it.repoId }
        val missing = latest.map { it.repoId }.filter { it !in before }
        if (missing.isNotEmpty()) {
            snapshotRepository.findLatestPerRepoAtOrBefore(missing, from).associateByTo(before) { it.repoId }
        }
        val candidates = latest.mapNotNull { now ->
            before[now.repoId]?.let { then ->
                Gain(
                    now.repoId, now.stars, now.stars - then.stars, now.forks - then.forks,
                    now.openIssues - then.openIssues, now.watchers, watchersGained(now.watchers, then.watchers),
                )
            }
        }
        val gains = eligible(candidates, to, language, newOnly)
        val context = RankingContext(from, to, before.mapValues { it.value.stars })
        return strategies.getValue(sort).rank(gains, context)
    }

    private fun watchersGained(now: Int?, then: Int?): Int? =
        if (now == null || then == null) null else now - then

    private fun eligible(gains: List<Gain>, to: LocalDate, language: String?, newOnly: Boolean): List<Gain> {
        if (gains.isEmpty()) return gains
        val cutoff = to.minusDays(PUSH_WINDOW_DAYS).atStartOfDay().toInstant(ZoneOffset.UTC)
        // 신생 리포: 기준일로부터 NEW_REPO_DAYS 안에 만들어진 리포만 남긴다.
        val createdCutoff = to.minusDays(NEW_REPO_DAYS).atStartOfDay().toInstant(ZoneOffset.UTC)
        val repos = repoRepository.findFilterRows(gains.map { it.repoId }).associateBy { it.id }
        return gains.filter { gain ->
            val repo = repos[gain.repoId]
            val pushed = repo?.pushedAt?.let { it >= cutoff } ?: true
            val matches = language == null || repo?.language.equals(language, ignoreCase = true)
            val isNew = !newOnly || (repo != null && repo.createdAt >= createdCutoff)
            pushed && matches && isNew
        }
    }

    fun latestStats(): Map<Long, RepoStat> {
        val to = snapshotRepository.findLatestCapturedOn() ?: return emptyMap()
        val starsBefore = snapshotRepository.findLatestCapturedOnBefore(to)
            ?.let { day -> snapshotRepository.findByCapturedOn(day).associate { it.repoId to it.stars } }
            ?: emptyMap()
        return snapshotRepository.findByCapturedOn(to).associate { now ->
            now.repoId to RepoStat(now.stars, starsBefore[now.repoId]?.let { now.stars - it } ?: 0)
        }
    }

    private fun latestDayUpTo(date: LocalDate?): LocalDate? =
        if (date == null) snapshotRepository.findLatestCapturedOn()
        else snapshotRepository.findLatestCapturedOnAtOrBefore(date)

    private fun baselineDay(to: LocalDate, period: TrendPeriod): LocalDate? {
        if (period == TrendPeriod.DAY) return snapshotRepository.findLatestCapturedOnBefore(to)
        return snapshotRepository.findLatestCapturedOnAtOrBefore(to.minusDays(period.days))
            ?: snapshotRepository.findEarliestCapturedOn()?.takeIf { it < to }
    }

    data class TopRepos(val from: LocalDate?, val to: LocalDate?, val repoIds: List<Long>)

    data class WeeklyGains(val from: LocalDate?, val to: LocalDate?, val gains: List<Gain>)

    companion object {
        const val MAX_LIMIT = 100
        const val PUSH_WINDOW_DAYS = 90L
        const val NEW_REPO_DAYS = 30L
    }
}
