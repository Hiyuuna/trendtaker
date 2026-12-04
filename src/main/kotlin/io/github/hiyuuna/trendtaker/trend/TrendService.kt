package io.github.hiyuuna.trendtaker.trend

import io.github.hiyuuna.trendtaker.repo.RepoRepository
import io.github.hiyuuna.trendtaker.repo.RepoSnapshotRepository
import org.springframework.stereotype.Service
import java.time.LocalDate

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
    ): TrendResponse {
        val label = period.name.lowercase()
        val sortLabel = sort.name.lowercase()
        val to = latestDayUpTo(date)
            ?: return TrendResponse(label, null, null, emptyList(), sort = sortLabel)
        val from = baselineDay(to, period)
            ?: return TrendResponse(label, null, to, emptyList(), sort = sortLabel)

        val gains = ranking(to, from, sort).take(limit.coerceIn(1, MAX_LIMIT))
        val previousFrom = baselineDay(from, period)
        val previousRanks = previousFrom
            ?.let { ranking(from, it, sort) }
            ?.mapIndexed { index, gain -> gain.repoId to index + 1 }
            ?.toMap()
            ?: emptyMap()

        val repos = repoRepository.findAllById(gains.map { it.repoId }).associateBy { it.id }
        val items = gains.mapIndexed { index, gain ->
            val repo = repos.getValue(gain.repoId)
            TrendItem(
                index + 1, repo.fullName, repo.htmlUrl, gain.stars, gain.gained,
                previousRanks[gain.repoId], gain.forksGained,
            )
        }
        return TrendResponse(label, from, to, items, previousFrom, sortLabel)
    }

    private fun ranking(to: LocalDate, from: LocalDate, sort: TrendSort): List<Gain> {
        val latest = snapshotRepository.findByCapturedOn(to)
        if (latest.isEmpty()) return emptyList()
        val before = snapshotRepository.findLatestPerRepoAtOrBefore(latest.map { it.repoId }, from)
            .associateBy { it.repoId }
        val gains = latest.mapNotNull { now ->
            before[now.repoId]?.let { Gain(now.repoId, now.stars, now.stars - it.stars, now.forks - it.forks) }
        }
        return when (sort) {
            TrendSort.GAINED -> gains
                .filter { it.gained > 0 }
                .sortedWith(compareByDescending<Gain> { it.gained }.thenByDescending { it.stars }.thenBy { it.repoId })
            TrendSort.RATE -> gains
                .filter { it.gained > 0 && it.stars - it.gained >= MIN_RATE_BASE }
                .sortedWith(compareByDescending<Gain> { it.rate }.thenByDescending { it.gained }.thenBy { it.repoId })
            TrendSort.FORKS -> gains
                .filter { it.forksGained > 0 }
                .sortedWith(compareByDescending<Gain> { it.forksGained }.thenByDescending { it.gained }.thenBy { it.repoId })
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

    private data class Gain(val repoId: Long, val stars: Int, val gained: Int, val forksGained: Int) {
        val rate: Double get() = gained.toDouble() / (stars - gained)
    }

    companion object {
        const val MAX_LIMIT = 100
        const val MIN_RATE_BASE = 100
    }
}
