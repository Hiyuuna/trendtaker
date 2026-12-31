package io.github.hiyuuna.trendtaker.chronicle

import java.time.LocalDate

enum class HeatLevel { QUIET, NORMAL, BUSY }

/** 하루의 화제성. 그날 일간 순위 상위가 받은 별의 합을 평소(지난 날들의 중앙값)와 견준 값이다. */
data class DayHeat(val day: LocalDate, val level: HeatLevel, val gained: Int, val usualGained: Int, val newcomers: Int)

/** 견줄 기록이 모자란 날에는 heat가 null이다. */
data class DayHeatResponse(val heat: DayHeat?)

data class HeatRow(val day: LocalDate, val repoId: Long, val gained: Int)

/**
 * 추적하는 리포 전체의 합은 수집 대상 수가 바뀔 때마다 흔들려서, 개수가 늘 같은 상위 TOP개의 합을 쓴다.
 * 평소 값은 하루 튄 날에 끌려가지 않게 평균 대신 중앙값으로 잡는다.
 */
object DayHeats {
    const val BASE_DAYS = 14L
    private const val MIN_BASE_DAYS = 7
    private const val BUSY_PERCENT = 120
    private const val QUIET_PERCENT = 80

    /** 가장 최근 날의 화제성. 전날 기록이 없으면 별 증가가 여러 날 치일 수 있어서 판단하지 않는다. */
    fun latest(rows: List<HeatRow>): DayHeat? {
        val byDay = rows.groupBy { it.day }.filterValues { it.size == Chronicle.TOP }
        val day = rows.maxOfOrNull { it.day } ?: return null
        val today = byDay[day] ?: return null
        val yesterday = byDay[day.minusDays(1)] ?: return null

        val base = byDay.filterKeys { it < day && it >= day.minusDays(BASE_DAYS) }.values.map(::sum).sorted()
        if (base.size < MIN_BASE_DAYS) return null
        val usual = (base[(base.size - 1) / 2] + base[base.size / 2]) / 2
        if (usual <= 0) return null

        val gained = sum(today)
        val percent = gained * 100L / usual
        val level = when {
            percent >= BUSY_PERCENT -> HeatLevel.BUSY
            percent <= QUIET_PERCENT -> HeatLevel.QUIET
            else -> HeatLevel.NORMAL
        }
        val before = yesterday.mapTo(HashSet()) { it.repoId }
        return DayHeat(day, level, gained, usual, today.count { it.repoId !in before })
    }

    private fun sum(rows: List<HeatRow>): Int = rows.sumOf { it.gained }
}
