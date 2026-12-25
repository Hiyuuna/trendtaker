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
    // 순위만 보고는 무슨 리포인지 알기 어려워서, 상세 요청 없이 미리보기를 띄울 수 있게 설명을 같이 준다.
    val description: String? = null,
    // 이 구간 안에서 처음 수집한 리포면 며칠 치 증가인지. 구간 전체를 본 리포는 null.
    val trackedDays: Int? = null,
)
