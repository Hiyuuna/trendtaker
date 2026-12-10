package io.github.hiyuuna.trendtaker.trend

import java.time.LocalDate

data class TopicGroupResponse(
    val from: LocalDate?,
    val to: LocalDate?,
    val groups: List<TopicGroup>,
    val previousFrom: LocalDate? = null,
    val previousTo: LocalDate? = null,
    val keywords: List<TopicKeyword> = emptyList(),
)

/**
 * 이번 주 상위 리포에 많이 붙은 토픽 하나.
 * previousRepos는 지난주가 없으면 null이고, previousRank는 지난주 순위에 없던 토픽이면 null이다.
 */
data class TopicKeyword(
    val rank: Int,
    val name: String,
    val repos: Int,
    val previousRepos: Int? = null,
    val previousRank: Int? = null,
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

/**
 * 이번 주 상위 리포를 토픽으로 묶는다.
 *
 * 처음에는 토픽이 2개 이상 겹치는 리포끼리 이어서 유니온 파인드로 이어진 덩어리를 한 그룹으로 만들었다.
 * 그런데 A와 B, B와 C가 겹치면 A와 C가 달라도 한 그룹이 되는 체인 효과 때문에, ai, llm, agent 같은 흔한 토픽이
 * 다리가 되어 AI 리포가 전부 한 그룹으로 뭉치고 다른 분야가 거의 보이지 않았다.
 *
 * 그래서 두 가지를 바꿨다.
 * 1. 분야를 가르지 못하는 토픽은 그룹을 만드는 데 쓰지 않는다. ai, llm처럼 거의 모든 AI 리포에 붙는 우산 토픽,
 *    상위 리포의 절반 넘게 붙은 토픽(리포가 20개 이상일 때만), hacktoberfest처럼 분야와 상관없는 토픽이다.
 *    절반 이하로 붙은 토픽은 그 주에 실제로 뜨는 분야일 수 있어서 남긴다.
 * 2. 리포 하나는 한 그룹에만 넣는다. 아직 그룹이 없는 리포를 가장 많이 덮는 토픽부터 하나씩 그룹으로 만든다(탐욕 방식).
 *    큰 그룹이 다른 분야를 삼킬 수 없어서 상위권에 있는 분야가 각자 그룹으로 나온다.
 */
object TopicGroups {
    const val SHOWN_TOPICS = 3
    const val MAX_GROUPS = 12
    const val MIN_GROUP_SIZE = 2
    const val GENERIC_SHARE = 0.5
    const val GENERIC_MIN_REPOS = 20
    const val MAX_KEYWORDS = 10
    const val MIN_KEYWORD_REPOS = 2

    private val IGNORED_PREFIXES = listOf("hacktoberfest")
    private val IGNORED = setOf(
        "awesome", "awesome-list", "awesome-lists", "list", "github", "open-source", "opensource",
        // AI 리포 대부분에 붙어서 다리 역할만 하는 우산 토픽
        "ai", "artificial-intelligence", "machine-learning", "deep-learning", "llm", "llms", "genai", "generative-ai",
    )

    fun group(repos: List<RankedRepo>, maxGroups: Int = MAX_GROUPS): List<TopicGroup> {
        val topicSets = meaningful(repos.map { it.topics })

        val unassigned = repos.indices.toMutableSet()
        val groups = mutableListOf<TopicGroup>()
        while (groups.size < maxGroups) {
            val best = bestTopic(repos, topicSets, unassigned) ?: break
            val members = unassigned.filter { best in topicSets[it] }.sortedBy { repos[it].rank }
            unassigned.removeAll(members.toSet())
            groups += toGroup(best, members.map { repos[it] }, members.map { topicSets[it] })
        }
        return groups.sortedWith(compareByDescending<TopicGroup> { it.repos.size }.thenBy { it.repos.first().rank })
    }

    /** 분야를 가르지 못하는 토픽을 뺀, 리포마다의 토픽 집합. 그룹과 키워드 순위가 같은 기준을 쓴다. */
    fun meaningful(topicLists: List<List<String>>): List<Set<String>> {
        val raw = topicLists.map { topics ->
            topics.map { it.lowercase() }.filterNot { t -> t in IGNORED || IGNORED_PREFIXES.any { t.startsWith(it) } }.toSet()
        }
        val generic = genericTopics(raw)
        return raw.map { it - generic }
    }

    /**
     * 토픽이 붙은 리포 수로 매긴 키워드 순위. 같으면 이름순.
     * 리포 하나에만 붙은 토픽은 그 리포 이름이나 다름없어서 MIN_KEYWORD_REPOS보다 적으면 뺀다.
     * 지난주 순위도 같은 방법으로 매겨서 순위 변동을 함께 준다.
     */
    fun keywords(
        current: List<List<String>>,
        previous: List<List<String>>? = null,
        limit: Int = MAX_KEYWORDS,
    ): List<TopicKeyword> {
        val previousCounts = previous?.let { keywordCounts(it) }
        val previousRanks = previousCounts?.let { counts -> ranked(counts).withIndex().associate { it.value.key to it.index + 1 } }
        return ranked(keywordCounts(current)).take(limit).mapIndexed { index, (name, count) ->
            TopicKeyword(
                rank = index + 1,
                name = name,
                repos = count,
                previousRepos = previousCounts?.let { it[name] ?: 0 },
                previousRank = previousRanks?.get(name),
            )
        }
    }

    private fun keywordCounts(topicLists: List<List<String>>): Map<String, Int> =
        meaningful(topicLists).flatten().groupingBy { it }.eachCount()

    private fun ranked(counts: Map<String, Int>): List<Map.Entry<String, Int>> =
        counts.entries
            .filter { it.value >= MIN_KEYWORD_REPOS }
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })

    /** 리포가 충분히 많을 때만, 상위 리포의 GENERIC_SHARE를 넘게 붙은 토픽. */
    fun genericTopics(topicSets: List<Set<String>>): Set<String> {
        if (topicSets.size < GENERIC_MIN_REPOS) return emptySet()
        val limit = topicSets.size * GENERIC_SHARE
        return topicSets.flatten().groupingBy { it }.eachCount().filterValues { it > limit }.keys
    }

    /**
     * 그룹이 없는 리포를 가장 많이 덮는 토픽. 같으면 더 높은 순위의 리포가 있는 토픽, 그래도 같으면 이름순.
     * MIN_GROUP_SIZE보다 적게 덮으면 그룹으로 만들지 않는다.
     */
    private fun bestTopic(repos: List<RankedRepo>, topicSets: List<Set<String>>, unassigned: Set<Int>): String? {
        val covered = mutableMapOf<String, MutableList<Int>>()
        unassigned.forEach { i -> topicSets[i].forEach { covered.getOrPut(it) { mutableListOf() } += i } }
        return covered.entries
            .filter { it.value.size >= MIN_GROUP_SIZE }
            .minWithOrNull(
                compareByDescending<Map.Entry<String, MutableList<Int>>> { it.value.size }
                    .thenBy { entry -> entry.value.minOf { repos[it].rank } }
                    .thenBy { it.key },
            )
            ?.key
    }

    /** 그룹 이름 토픽을 맨 앞에 두고, 그룹 안에서 두 리포 이상에 붙은 다른 토픽을 많은 순서로 덧붙인다. */
    private fun toGroup(name: String, members: List<RankedRepo>, topicSets: List<Set<String>>): TopicGroup {
        val others = topicSets.flatten()
            .filter { it != name }
            .groupingBy { it }
            .eachCount()
            .filterValues { it >= MIN_GROUP_SIZE }
            .entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .map { it.key }
        val repos = members.sortedBy { it.rank }.map { TopicGroupRepo(it.rank, it.fullName, it.htmlUrl) }
        return TopicGroup(name, (listOf(name) + others).take(SHOWN_TOPICS), repos)
    }
}
