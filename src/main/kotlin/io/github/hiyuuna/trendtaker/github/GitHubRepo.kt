package io.github.hiyuuna.trendtaker.github

import tools.jackson.databind.PropertyNamingStrategies
import tools.jackson.databind.annotation.JsonNaming
import java.time.Instant


@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy::class)
data class SearchResponse(
    val totalCount: Int,
    val items: List<GitHubRepo>,
    // GitHub가 검색 시간을 넘겨 결과 일부만 돌려줬을 때 true. 이때는 한 페이지가 덜 찼다고 마지막 페이지로 볼 수 없다.
    val incompleteResults: Boolean = false,
)


@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy::class)
data class GitHubRepo(
    val id: Long,
    val fullName: String,
    val description: String?,
    val language: String?,
    val stargazersCount: Int,
    val forksCount: Int,
    val openIssuesCount: Int,
    val createdAt: Instant,
    val pushedAt: Instant?,
    val htmlUrl: String,
    val topics: List<String> = emptyList(),
    val fork: Boolean,
    val archived: Boolean,
    val subscribersCount: Int? = null,
    // 아래는 순위에는 아직 안 쓰지만, 나중에 분석할 수 있게 같은 응답에 있는 값을 함께 쌓는다.
    val size: Int? = null,
    val license: License? = null,
    val owner: Owner? = null,
    val homepage: String? = null,
    val defaultBranch: String? = null,
    val hasDiscussions: Boolean? = null,
)

@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy::class)
data class License(val spdxId: String?)

@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy::class)
data class Owner(val type: String?)




