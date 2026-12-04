package io.github.hiyuuna.trendtaker.trend

import java.time.LocalDate

data class RisingResponse(
    val from: LocalDate?,
    val to: LocalDate?,
    val items: List<RisingItem>,
)

data class RisingItem(
    val rank: Int,
    val fullName: String,
    val htmlUrl: String,
    val stars: Int,
    val gained: Int,
    val usualDaily: Double,
    val ratio: Double,
)
