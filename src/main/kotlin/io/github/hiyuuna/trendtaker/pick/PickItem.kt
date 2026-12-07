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
)
