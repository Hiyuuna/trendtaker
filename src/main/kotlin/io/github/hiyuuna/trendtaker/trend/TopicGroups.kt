package io.github.hiyuuna.trendtaker.trend

import java.time.LocalDate

data class TopicGroupResponse(
    val from: LocalDate?,
    val to: LocalDate?,
    val groups: List<TopicGroup>,
    val previousFrom: LocalDate? = null,
    val previousTo: LocalDate? = null,
)

data class TopicGroup(
    val name: String,
    val topics: List<String>,
    val repos: List<TopicGroupRepo>,
    val topicRepos: Int = 0,
    val previousTopicRepos: Int? = null,
)

data class TopicGroupRepo(
    val rank: Int,
    val fullName: String,
    val htmlUrl: String,
)

data class RankedRepo(
    val rank: Int,
    val fullName: String,
    val htmlUrl: String,
    val topics: List<String>,
)

object TopicGroups {
    const val MIN_SHARED_TOPICS = 2
    const val SHOWN_TOPICS = 3

    fun group(repos: List<RankedRepo>, minShared: Int = MIN_SHARED_TOPICS): List<TopicGroup> {
        require(minShared >= 1)
        val topicSets = repos.map { repo -> repo.topics.map { it.lowercase() }.toSet() }
        val unionFind = UnionFind(repos.size)
        for (i in repos.indices) {
            for (j in i + 1 until repos.size) {
                if (topicSets[i].count { it in topicSets[j] } >= minShared) unionFind.union(i, j)
            }
        }
        return repos.indices
            .groupBy { unionFind.find(it) }
            .values
            .filter { it.size >= 2 }
            .map { members -> toGroup(members.map { repos[it] }, members.map { topicSets[it] }) }
            .sortedWith(compareByDescending<TopicGroup> { it.repos.size }.thenBy { it.repos.first().rank })
    }

    private fun toGroup(members: List<RankedRepo>, topicSets: List<Set<String>>): TopicGroup {
        val topics = topicSets.flatten()
            .groupingBy { it }
            .eachCount()
            .filterValues { it >= 2 }
            .entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .map { it.key }
        val repos = members.sortedBy { it.rank }.map { TopicGroupRepo(it.rank, it.fullName, it.htmlUrl) }
        return TopicGroup(topics.first(), topics.take(SHOWN_TOPICS), repos)
    }
}
