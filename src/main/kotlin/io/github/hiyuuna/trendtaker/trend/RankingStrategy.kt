package io.github.hiyuuna.trendtaker.trend

import java.time.LocalDate

interface RankingStrategy {
    val sort: TrendSort

    fun rank(gains: List<Gain>, context: RankingContext): Ranking
}

data class RankingContext(
    val from: LocalDate,
    val to: LocalDate,
    val baseStars: Map<Long, Int>,
)

class Ranking(
    private val gains: List<Gain>,
    private val order: Comparator<Gain>,
    val watcherWeight: Double? = null,
) {
    fun top(k: Int): List<Gain> = gains.topK(k, order)

    fun all(): List<Gain> = gains.sortedWith(order)
}

data class Gain(
    val repoId: Long,
    val stars: Int,
    val gained: Int,
    val forksGained: Int,
    val issuesGained: Int = 0,
    val watchers: Int? = null,
    val watchersGained: Int? = null,
) {
    val rate: Double get() = gained.toDouble() / (stars - gained)
}
