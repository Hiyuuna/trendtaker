package io.github.hiyuuna.trendtaker.search

data class SearchResponse(
    val query: String,
    val items: List<SearchItem>,
    val trend: Boolean = true,
    // 결과가 없을 때 오타를 고친 검색어 후보.
    val didYouMean: List<String> = emptyList(),
)

data class SearchItem(
    val rank: Int,
    val fullName: String,
    val htmlUrl: String,
    val description: String?,
    val language: String?,
    val stars: Int,
    val gained: Int,
    val score: Float,
    val topics: List<String> = emptyList(),
)
