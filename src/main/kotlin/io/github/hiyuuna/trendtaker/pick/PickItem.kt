package io.github.hiyuuna.trendtaker.pick

import java.time.Instant
import java.time.LocalDate

data class PickItem(
    val pickedOn: LocalDate,
    val fullName: String,
    val description: String?,
    val descriptionKo: String?,
    val language: String?,
    val topics: List<String>,
    val createdAt: Instant,
    val source: String,
    val sourceRank: Int,
    val stars: Int,
    val gained: Int,
    val usualDaily: Double?,
    val ratio: Double?,
    val gained7d: Int?,
    val forksGained: Int?,
    val forksGained7d: Int?,
    val openPrs: Int?,
    val openIssues: Int?,
    val sponsors: Int?,
    // 고른 날부터 7일 뒤까지 늘어난 별. 아직 7일이 안 지났거나 그날 기록이 없으면 null.
    val gainedWeekAfter: Int? = null,
    // 하루 세 개 중 몇 번째 몫인지와, 화면에 보이기 시작하는 시각.
    val slot: Int = 1,
    val visibleFrom: Instant? = null,
)
