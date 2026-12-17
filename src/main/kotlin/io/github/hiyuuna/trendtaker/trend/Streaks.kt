package io.github.hiyuuna.trendtaker.trend

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** 그날 별 증가 순위 안에 든 기록 하나. 직전 스냅샷이 며칠 전이면 그 사이 하루 평균으로 순위를 매긴다. */
data class StreakHit(
    val repoId: Long,
    val prevOn: LocalDate,
    val capturedOn: LocalDate,
    val rank: Int,
)

/** 연속 구간 하나. lastOn이 가장 최근 수집일이면 아직 이어지는 중이다. */
data class StreakRun(
    val repoId: Long,
    val days: Int,
    val startedOn: LocalDate,
    val lastOn: LocalDate,
    val active: Boolean,
)

/**
 * 순위 안에 며칠 연속 들었는지 센다. DB 없이 테스트할 수 있게 계산만 따로 둔다.
 *
 * - 날짜는 달력이 아니라 수집한 날 순서로 센다. 서버 장애로 수집 자체가 없던 날은 리포 탓이 아니라 건너뛴다.
 * - 리포 스냅샷이 하루 빠졌다가 다음 날 잡히면, 그 기록이 직전 스냅샷 다음 날부터 그날까지를 다 채운다.
 * - minDays일 이상 이어진 구간만 배지가 되고, 끊긴 뒤에도 holdDays일 동안은 남긴다.
 * - 한 리포에 그런 구간이 여럿이면 가장 최근 구간을 고른다.
 */
object Streaks {

    fun find(
        collectionDays: List<LocalDate>,
        hits: List<StreakHit>,
        maxRank: Int,
        minDays: Int,
        holdDays: Int,
    ): Map<Long, StreakRun> {
        if (collectionDays.isEmpty()) return emptyMap()
        val days = collectionDays.distinct().sorted()
        val latest = days.last()
        val lastIndex = days.lastIndex

        return hits.asSequence()
            .filter { it.rank <= maxRank }
            .groupBy { it.repoId }
            .mapNotNull { (repoId, repoHits) ->
                val marked = sortedSetOf<Int>()
                repoHits.forEach { hit -> marked.addAll(covered(days, hit.prevOn, hit.capturedOn)) }
                val run = lastLongRun(marked, minDays) ?: return@mapNotNull null
                val active = run.last == lastIndex
                if (!active) {
                    // 끊긴 날은 구간이 끝난 다음 수집일이다. 그날부터 holdDays일이 지나면 지운다.
                    val brokenOn = days[run.last + 1]
                    if (ChronoUnit.DAYS.between(brokenOn, latest) >= holdDays) return@mapNotNull null
                }
                repoId to StreakRun(repoId, run.last - run.first + 1, days[run.first], days[run.last], active)
            }
            .toMap()
    }

    /** prevOn 다음 수집일부터 capturedOn까지의 수집일 위치. */
    private fun covered(days: List<LocalDate>, prevOn: LocalDate, capturedOn: LocalDate): IntRange {
        val end = days.binarySearch(capturedOn)
        if (end < 0) return IntRange.EMPTY
        val after = days.binarySearch(prevOn).let { if (it >= 0) it + 1 else -it - 1 }
        return after..end
    }

    /** 오름차순 위치들에서 길이가 minDays 이상인 연속 구간 중 가장 뒤의 것. */
    private fun lastLongRun(marked: Set<Int>, minDays: Int): IntRange? {
        var found: IntRange? = null
        var start = -1
        var prev = -2
        for (i in marked) {
            if (i != prev + 1) start = i
            if (i - start + 1 >= minDays) found = start..i
            prev = i
        }
        return found
    }
}
