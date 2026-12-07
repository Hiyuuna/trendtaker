package io.github.hiyuuna.trendtaker.trend

import org.springframework.cache.annotation.Cacheable
import io.github.hiyuuna.trendtaker.repo.RepoRepository
import io.github.hiyuuna.trendtaker.repo.RepoSnapshotRepository
import org.springframework.stereotype.Service
import java.time.temporal.ChronoUnit
import kotlin.math.max
import kotlin.math.roundToInt

@Service
class RisingService(
    private val snapshotRepository: RepoSnapshotRepository,
    private val repoRepository: RepoRepository,
) {

    @Cacheable(TrendCache.RISING)
    fun rising(limit: Int): RisingResponse {
        val to = snapshotRepository.findLatestCapturedOn()
            ?: return RisingResponse(null, null, emptyList())
        val from = snapshotRepository.findLatestCapturedOnBefore(to)
            ?: return RisingResponse(null, to, emptyList())

        val latest = snapshotRepository.findByCapturedOn(to)
        if (latest.isEmpty()) return RisingResponse(from, to, emptyList())
        val ids = latest.map { it.repoId }
        val before = snapshotRepository.findLatestPerRepoAtOrBefore(ids, from).associateBy { it.repoId }
        val usual = snapshotRepository.findLatestPerRepoAtOrBefore(ids, from.minusDays(USUAL_DAYS))
            .associateBy { it.repoId }

        val candidates = latest.mapNotNull { now ->
            val prev = before[now.repoId] ?: return@mapNotNull null
            val base = usual[now.repoId] ?: return@mapNotNull null
            val gained = now.stars - prev.stars
            val recentDaily = gained.toDouble() / ChronoUnit.DAYS.between(prev.capturedOn, now.capturedOn)
            val usualDays = ChronoUnit.DAYS.between(base.capturedOn, prev.capturedOn)
            if (usualDays <= 0) return@mapNotNull null
            val usualDaily = (prev.stars - base.stars).toDouble() / usualDays
            val ratio = recentDaily / max(usualDaily, 1.0)
            if (recentDaily < MIN_DAILY || ratio < MIN_RATIO) null
            else Candidate(now.repoId, now.stars, gained, usualDaily, ratio)
        }
            .sortedWith(compareByDescending<Candidate> { it.ratio }.thenByDescending { it.gained }.thenBy { it.repoId })
            .take(limit.coerceIn(1, TrendService.MAX_LIMIT))

        val repos = repoRepository.findAllById(candidates.map { it.repoId }).associateBy { it.id }
        val items = candidates.mapIndexed { index, c ->
            val repo = repos.getValue(c.repoId)
            RisingItem(index + 1, repo.fullName, repo.htmlUrl, c.stars, c.gained, round1(c.usualDaily), round1(c.ratio))
        }
        return RisingResponse(from, to, items)
    }

    private fun round1(value: Double) = (value * 10).roundToInt() / 10.0

    private data class Candidate(val repoId: Long, val stars: Int, val gained: Int, val usualDaily: Double, val ratio: Double)

    companion object {
        const val USUAL_DAYS = 7L
        const val MIN_DAILY = 20.0
        const val MIN_RATIO = 3.0
    }
}
