package io.github.hiyuuna.trendtaker.trend

import org.springframework.cache.annotation.Cacheable
import io.github.hiyuuna.trendtaker.repo.RepoRepository
import io.github.hiyuuna.trendtaker.repo.RepoSnapshotRepository
import org.springframework.stereotype.Service
import java.time.LocalDate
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
        val result = candidates(limit)
        val repos = repoRepository.findAllById(result.items.map { it.repoId }).associateBy { it.id }
        val items = result.items.mapIndexed { index, c ->
            val repo = repos.getValue(c.repoId)
            RisingItem(index + 1, repo.fullName, repo.htmlUrl, c.stars, c.gained, c.usualDaily, c.ratio)
        }
        return RisingResponse(result.from, result.to, items)
    }

    /** 급상승 후보를 순위대로 돌려준다. 캐시하지 않는다(하루 한 리포 고르기에서도 쓴다). */
    fun candidates(limit: Int): RisingCandidates {
        val to = snapshotRepository.findLatestCapturedOn()
            ?: return RisingCandidates(null, null, emptyList())
        val from = snapshotRepository.findLatestCapturedOnBefore(to)
            ?: return RisingCandidates(null, to, emptyList())

        val latest = snapshotRepository.findByCapturedOn(to)
        if (latest.isEmpty()) return RisingCandidates(from, to, emptyList())
        val ids = latest.map { it.repoId }
        val before = snapshotRepository.findLatestPerRepoAtOrBefore(ids, from).associateBy { it.repoId }
        val usual = snapshotRepository.findLatestPerRepoAtOrBefore(ids, from.minusDays(USUAL_DAYS))
            .associateBy { it.repoId }

        val items = latest.mapNotNull { now ->
            val prev = before[now.repoId] ?: return@mapNotNull null
            val base = usual[now.repoId] ?: return@mapNotNull null
            val gained = now.stars - prev.stars
            val recentDaily = gained.toDouble() / ChronoUnit.DAYS.between(prev.capturedOn, now.capturedOn)
            val usualDays = ChronoUnit.DAYS.between(base.capturedOn, prev.capturedOn)
            if (usualDays <= 0) return@mapNotNull null
            val usualDaily = (prev.stars - base.stars).toDouble() / usualDays
            val ratio = recentDaily / max(usualDaily, 1.0)
            if (recentDaily < MIN_DAILY || ratio < MIN_RATIO) null
            else RisingCandidate(now.repoId, now.stars, gained, round1(usualDaily), round1(ratio), ratio)
        }
            .sortedWith(compareByDescending<RisingCandidate> { it.rawRatio }.thenByDescending { it.gained }.thenBy { it.repoId })
            .take(limit.coerceIn(1, TrendService.MAX_LIMIT))
        return RisingCandidates(from, to, items)
    }

    private fun round1(value: Double) = (value * 10).roundToInt() / 10.0

    companion object {
        const val USUAL_DAYS = 7L
        const val MIN_DAILY = 20.0
        const val MIN_RATIO = 3.0
    }
}

data class RisingCandidates(val from: LocalDate?, val to: LocalDate?, val items: List<RisingCandidate>)

data class RisingCandidate(
    val repoId: Long,
    val stars: Int,
    val gained: Int,
    val usualDaily: Double,
    val ratio: Double,
    val rawRatio: Double,
)
