package io.github.hiyuuna.trendtaker.trend

import io.github.hiyuuna.trendtaker.repo.RepoRepository
import io.github.hiyuuna.trendtaker.repo.RepoSnapshotRepository
import org.springframework.stereotype.Service
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit

@Service
class TrendService(
    private val snapshotRepository: RepoSnapshotRepository,
    private val repoRepository: RepoRepository,
) {

    fun trending(
        limit: Int,
        date: LocalDate? = null,
        period: TrendPeriod = TrendPeriod.DAY,
        sort: TrendSort = TrendSort.GAINED,
        language: String? = null,
    ): TrendResponse {
        val label = period.name.lowercase()
        val sortLabel = sort.name.lowercase()
        val to = latestDayUpTo(date)
            ?: return TrendResponse(label, null, null, emptyList(), sort = sortLabel, language = language)
        val from = baselineDay(to, period)
            ?: return TrendResponse(label, null, to, emptyList(), sort = sortLabel, language = language)

        val current = ranking(to, from, sort, language)
        val gains = current.top(limit.coerceIn(1, MAX_LIMIT))
        val previousFrom = baselineDay(from, period)
        val previousRanks = previousFrom
            ?.let { ranking(from, it, sort, language).all() }
            ?.mapIndexed { index, gain -> gain.repoId to index + 1 }
            ?.toMap()
            ?: emptyMap()

        val repos = repoRepository.findAllById(gains.map { it.repoId }).associateBy { it.id }
        val items = gains.mapIndexed { index, gain ->
            val repo = repos.getValue(gain.repoId)
            TrendItem(
                index + 1, repo.fullName, repo.htmlUrl, gain.stars, gain.gained,
                previousRanks[gain.repoId], gain.forksGained, gain.issuesGained, gain.watchersGained,
            )
        }
        return TrendResponse(label, from, to, items, previousFrom, sortLabel, current.watcherWeight, language)
    }

    fun topRepoIds(limit: Int, period: TrendPeriod): TopRepos {
        val to = latestDayUpTo(null) ?: return TopRepos(null, null, emptyList())
        val from = baselineDay(to, period) ?: return TopRepos(null, to, emptyList())
        return TopRepos(from, to, ranking(to, from, TrendSort.GAINED).top(limit).map { it.repoId })
    }

    fun languages(limit: Int): List<LanguageCount> {
        val to = snapshotRepository.findLatestCapturedOn() ?: return emptyList()
        val repoIds = snapshotRepository.findByCapturedOn(to).map { it.repoId }
        return repoRepository.findAllById(repoIds)
            .mapNotNull { it.language }
            .groupingBy { it }
            .eachCount()
            .map { (language, count) -> LanguageCount(language, count) }
            .sortedWith(compareByDescending<LanguageCount> { it.count }.thenBy { it.language })
            .take(limit)
    }

    private fun ranking(to: LocalDate, from: LocalDate, sort: TrendSort, language: String? = null): Ranking {
        val latest = snapshotRepository.findByCapturedOn(to)
        if (latest.isEmpty()) return Ranking(emptyList(), compareBy<Gain> { it.repoId })
        val before = snapshotRepository.findLatestPerRepoAtOrBefore(latest.map { it.repoId }, from)
            .associateBy { it.repoId }
        val candidates = latest.mapNotNull { now ->
            before[now.repoId]?.let { then ->
                Gain(
                    now.repoId, now.stars, now.stars - then.stars, now.forks - then.forks,
                    now.openIssues - then.openIssues, now.watchers, watchersGained(now.watchers, then.watchers),
                )
            }
        }
        val gains = eligible(candidates, to, language)
        return when (sort) {
            TrendSort.GAINED -> Ranking(
                gains.filter { it.gained > 0 },
                compareByDescending<Gain> { it.gained }.thenByDescending { it.stars }.thenBy { it.repoId },
            )
            TrendSort.RATE -> Ranking(
                gains.filter { it.gained > 0 && it.stars - it.gained >= MIN_RATE_BASE },
                compareByDescending<Gain> { it.rate }.thenByDescending { it.gained }.thenBy { it.repoId },
            )
            TrendSort.FORKS -> Ranking(
                gains.filter { it.forksGained > 0 },
                compareByDescending<Gain> { it.forksGained }.thenByDescending { it.gained }.thenBy { it.repoId },
            )
            TrendSort.ISSUES -> Ranking(
                gains.filter { it.issuesGained > 0 },
                compareByDescending<Gain> { it.issuesGained }.thenByDescending { it.gained }.thenBy { it.repoId },
            )
            TrendSort.INTEREST -> {
                val weight = watcherWeight(gains)
                val scores = gains.associate { it.repoId to it.gained + watcherBonus(it, weight) }
                Ranking(
                    gains.filter { scores.getValue(it.repoId) > 0 },
                    compareByDescending<Gain> { scores.getValue(it.repoId) }
                        .thenByDescending { it.gained }
                        .thenBy { it.repoId },
                    weight,
                )
            }
            TrendSort.HOT -> {
                val positive = gains.filter { it.gained > 0 }
                val scores = hotScores(positive.map { it.repoId }, from, to, before.mapValues { it.value.stars })
                Ranking(
                    positive,
                    compareByDescending<Gain> { scores.getValue(it.repoId) }
                        .thenByDescending { it.gained }
                        .thenBy { it.repoId },
                )
            }
        }
    }

    private fun watchersGained(now: Int?, then: Int?): Int? =
        if (now == null || then == null) null else now - then

    private fun watcherBonus(gain: Gain, weight: Double): Double {
        val watchers = (gain.watchersGained ?: 0).coerceAtLeast(0)
        return minOf(weight * watchers, gain.gained.coerceAtLeast(0).toDouble())
    }

    private fun watcherWeight(gains: List<Gain>): Double {
        val withWatchers = gains.filter { (it.watchers ?: 0) > 0 }
        val watchers = withWatchers.sumOf { it.watchers!!.toLong() }
        if (watchers == 0L) return 0.0
        return withWatchers.sumOf { it.stars.toLong() }.toDouble() / watchers
    }

    private fun eligible(gains: List<Gain>, to: LocalDate, language: String?): List<Gain> {
        if (gains.isEmpty()) return gains
        val cutoff = to.minusDays(PUSH_WINDOW_DAYS).atStartOfDay().toInstant(ZoneOffset.UTC)
        val repos = repoRepository.findAllById(gains.map { it.repoId }).associateBy { it.id }
        return gains.filter { gain ->
            val repo = repos[gain.repoId]
            val pushed = repo?.pushedAt?.let { it >= cutoff } ?: true
            val matches = language == null || repo?.language.equals(language, ignoreCase = true)
            pushed && matches
        }
    }

    private fun hotScores(
        repoIds: List<Long>,
        from: LocalDate,
        to: LocalDate,
        baseStars: Map<Long, Int>,
    ): Map<Long, Double> {
        if (repoIds.isEmpty()) return emptyMap()
        val span = ChronoUnit.DAYS.between(from, to).toDouble()
        val byRepo = snapshotRepository.findByRepoIdInAndCapturedOnBetween(repoIds, from.plusDays(1), to)
            .groupBy { it.repoId }
        return repoIds.associateWith { id ->
            var previous = baseStars.getValue(id)
            byRepo[id].orEmpty().sortedBy { it.capturedOn }.sumOf { snapshot ->
                val gained = snapshot.stars - previous
                previous = snapshot.stars
                val day = ChronoUnit.DAYS.between(from, snapshot.capturedOn)
                gained * (HOT_MIN_WEIGHT + (HOT_MAX_WEIGHT - HOT_MIN_WEIGHT) * day / span)
            }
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

    private class Ranking(
        private val gains: List<Gain>,
        private val order: Comparator<Gain>,
        val watcherWeight: Double? = null,
    ) {
        fun top(k: Int): List<Gain> = gains.topK(k, order)

        fun all(): List<Gain> = gains.sortedWith(order)
    }

    private data class Gain(
        val repoId: Long,
        val stars: Int,
        val gained: Int,
        val forksGained: Int,
        val issuesGained: Int = 0,
        val watchers: Int? = null,
        val watchersGained: Int? = null,
    ) {
        val rate: Double get() = gained.toDouble() / (stars - gained)
    }

    companion object {
        const val MAX_LIMIT = 100
        const val MIN_RATE_BASE = 100
        const val PUSH_WINDOW_DAYS = 90L
        const val HOT_MIN_WEIGHT = 2.0
        const val HOT_MAX_WEIGHT = 5.0
    }
}
