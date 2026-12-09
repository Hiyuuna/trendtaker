package io.github.hiyuuna.trendtaker.trend

import java.time.LocalDate

data class TrendResponse(
    val period: String,
    val from: LocalDate?,
    val to: LocalDate?,
    val items: List<TrendItem>,
    val previousFrom: LocalDate? = null,
    val sort: String = "gained",
    val watcherWeight: Double? = null,
    val language: String? = null,
)

data class LanguageCount(val language: String, val count: Int)

data class RepoStat(val stars: Int, val gained: Int)

data class TrendItem(
    val rank: Int,
    val fullName: String,
    val htmlUrl: String,
    val stars: Int,
    val gained: Int,
    val previousRank: Int? = null,
    val forksGained: Int = 0,
    val issuesGained: Int = 0,
    val watchersGained: Int? = null,
    val language: String? = null,
    val topics: List<String> = emptyList(),
)
