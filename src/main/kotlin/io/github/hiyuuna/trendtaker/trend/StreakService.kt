package io.github.hiyuuna.trendtaker.trend

import io.github.hiyuuna.trendtaker.collect.CompleteDay
import io.github.hiyuuna.trendtaker.repo.RepoRepository
import io.github.hiyuuna.trendtaker.repo.RepoSnapshotRepository
import org.springframework.beans.factory.annotation.Value
import org.springframework.cache.annotation.Cacheable
import org.springframework.stereotype.Service
import java.time.LocalDate

/**
 * 별 증가 순위 안에 며칠 연속 들었는지로 스트릭 배지를 만든다.
 * 하루 급등과 꾸준한 상승을 구분하려고, 평소 대비 배율이 아니라 그날 전체 리포 중 순위로 판단한다.
 * 배율은 며칠 연속 오르면 평소 값도 따라 올라서 점점 줄어들기 때문이다.
 * 결과는 캐시하고, 수집이 끝나면 TrendCache.evictAll()이 비운다.
 */
@Service
class StreakService(
    private val snapshotRepository: RepoSnapshotRepository,
    private val repoRepository: RepoRepository,
    private val completeDay: CompleteDay,
    @Value("\${streak.rank:100}") private val rank: Int,
    @Value("\${streak.top-rank:10}") private val topRank: Int,
    @Value("\${streak.min-daily:10}") private val minDaily: Double,
    @Value("\${streak.min-days:5}") private val minDays: Int,
    @Value("\${streak.hold-days:5}") private val holdDays: Int,
    @Value("\${streak.lookback-days:45}") private val lookbackDays: Long,
) {

    // 캐시가 빈 순간 요청이 몰려도 무거운 쿼리는 한 번만 돌고, 나머지는 그 결과를 기다린다.
    @Cacheable(TrendCache.STREAKS, sync = true)
    fun streaks(): StreakResponse {
        val latest = completeDay.latest() ?: return StreakResponse(null, emptyList())
        val since = latest.minusDays(lookbackDays)
        // 수집이 도는 날은 일부 리포만 찍혀 있어서 그날 순위가 쉽게 나온다. 끝난 날까지만 센다.
        val days = snapshotRepository.countPerDaySince(since).map { it.day }.filter { it <= latest }
        val hits = snapshotRepository.findStreakHits(since, maxOf(rank, topRank), minDaily).map(::toHit)
            .filter { it.capturedOn <= latest }

        val top = Streaks.find(days, hits, topRank, minDays, holdDays)
        val normal = Streaks.find(days, hits, rank, minDays, holdDays)
        // 둘 다 해당하면 상위 10위 배지만 보여 준다.
        val chosen = top.mapValues { StreakTier.TOP to it.value } +
            normal.filterKeys { it !in top }.mapValues { StreakTier.RANK to it.value }

        val names = repoRepository.findAllById(chosen.keys).associate { it.id to it.fullName }
        val items = chosen.mapNotNull { (repoId, pair) ->
            val (tier, run) = pair
            val fullName = names[repoId] ?: return@mapNotNull null
            StreakItem(fullName, tier, run.days, run.startedOn, run.lastOn, run.active)
        }.sortedWith(
            compareByDescending<StreakItem> { it.tier == StreakTier.TOP }
                .thenByDescending { it.active }
                .thenByDescending { it.days }
                .thenBy { it.fullName },
        )
        return StreakResponse(latest, items)
    }

    private fun toHit(row: Array<Any>) = StreakHit(
        repoId = (row[0] as Number).toLong(),
        prevOn = toDate(row[1]),
        capturedOn = toDate(row[2]),
        rank = (row[3] as Number).toInt(),
    )

    private fun toDate(value: Any): LocalDate = when (value) {
        is LocalDate -> value
        is java.sql.Date -> value.toLocalDate()
        else -> LocalDate.parse(value.toString().take(10))
    }
}

enum class StreakTier { TOP, RANK }

data class StreakResponse(
    val day: LocalDate?,
    val items: List<StreakItem>,
)

data class StreakItem(
    val fullName: String,
    val tier: StreakTier,
    val days: Int,
    val startedOn: LocalDate,
    val lastOn: LocalDate,
    val active: Boolean,
)
