package io.github.hiyuuna.trendtaker.pick

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Table
import java.time.Instant
import java.time.LocalDate

enum class PickSource { RISING, DAILY }

@Entity
@Table(name = "daily_picks")
class DailyPick(
    val pickedOn: LocalDate,
    val repoId: Long,
    @Enumerated(EnumType.STRING)
    val source: PickSource,
    val sourceRank: Int,
    val stars: Int,
    val gained: Int,
    @Column(columnDefinition = "DOUBLE")
    val usualDaily: Double?,
    @Column(columnDefinition = "DOUBLE")
    val ratio: Double?,
    @Column(name = "gained_7d")
    val gained7d: Int?,
    var descriptionKo: String? = null,
    var forksGained: Int? = null,
    @Column(name = "forks_gained_7d")
    var forksGained7d: Int? = null,
    var openPrs: Int? = null,
    var openIssues: Int? = null,
    var sponsors: Int? = null,
    val createdAt: Instant,
    // 하루 세 개 중 몇 번째 몫인지(1부터). 몫마다 공개 시각이 다르다.
    val slot: Int = 1,
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null,
)
