package io.github.hiyuuna.trendtaker.trend

import org.springframework.cache.annotation.Cacheable
import io.github.hiyuuna.trendtaker.collect.CompleteDay
import io.github.hiyuuna.trendtaker.repo.RepoRepository
import io.github.hiyuuna.trendtaker.repo.RepoSnapshotRepository
import org.springframework.stereotype.Service
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

@Service
class RisingService(
    private val snapshotRepository: RepoSnapshotRepository,
    private val repoRepository: RepoRepository,
    private val completeDay: CompleteDay,
) {

    @Cacheable(TrendCache.RISING, sync = true)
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
        val to = completeDay.latest()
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
            val days = ChronoUnit.DAYS.between(prev.capturedOn, now.capturedOn)
            val recentDaily = (now.stars - prev.stars).toDouble() / days
            // 직전 스냅샷이 며칠 전이면 그 사이 증가는 하루치가 아니다. 화면에 보여 주는 증가량도 하루 평균으로 맞춘다.
            val gained = GainScale.toSpan(now.stars - prev.stars, days, 1)
            val usualDays = ChronoUnit.DAYS.between(base.capturedOn, prev.capturedOn)
            if (usualDays <= 0) return@mapNotNull null
            val usualDaily = (prev.stars - base.stars).toDouble() / usualDays
            // 평소 증가가 거의 0인 리포는 분모가 작아 배율이 수십 배로 튄다. 평소를 최소 USUAL_FLOOR개로 본다.
            val ratio = recentDaily / max(usualDaily, USUAL_FLOOR)
            if (recentDaily < MIN_DAILY || ratio < MIN_RATIO) null
            else RisingCandidate(now.repoId, now.stars, gained, round1(usualDaily), round1(ratio), ratio)
        }
            // 배율만 보면 작은 리포의 노이즈가, 증가량만 보면 큰 리포가 위를 차지한다.
            // 증가량은 제곱근으로 눌러서 배율(로그)과 같이 본다.
            .sortedWith(compareByDescending<RisingCandidate> { sqrt(it.gained.toDouble()) * ln(it.rawRatio) }.thenByDescending { it.gained }.thenBy { it.repoId })
            .take(limit.coerceIn(1, TrendService.MAX_LIMIT))
        return RisingCandidates(from, to, items)
    }

    private fun round1(value: Double) = (value * 10).roundToInt() / 10.0

    companion object {
        const val USUAL_DAYS = 7L
        const val MIN_DAILY = 20.0
        const val MIN_RATIO = 3.0
        const val USUAL_FLOOR = 3.0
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
