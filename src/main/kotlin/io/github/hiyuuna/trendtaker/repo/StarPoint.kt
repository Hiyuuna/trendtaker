package io.github.hiyuuna.trendtaker.repo

import java.time.LocalDate

data class StarPoint(
    val repoId: Long,
    val capturedOn: LocalDate,
    val stars: Int,
)
