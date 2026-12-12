package io.github.hiyuuna.trendtaker.repo

import java.time.LocalDate

/** 하루에 몇 개 리포를 찍었는지. 수집 현황 화면의 추적 리포 추이에 쓴다. */
data class DayCount(
    val day: LocalDate,
    val count: Long,
)
