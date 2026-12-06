package io.github.hiyuuna.trendtaker.trend

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TopicGroupsTest {

    private fun repo(rank: Int, vararg topics: String) =
        RankedRepo(rank, "owner/repo-$rank", "https://github.com/owner/repo-$rank", topics.toList())

    @Test
    fun reposSharingTwoTopicsAreGroupedThroughChains() {
        val repos = listOf(
            repo(1, "mcp", "llm", "agent"),
            repo(2, "rust", "cli"),
            repo(3, "mcp", "llm"),
            repo(4, "llm", "agent", "python"),
            repo(5, "rust", "cli", "terminal"),
            repo(6, "game"),
        )

        val groups = TopicGroups.group(repos)

        assertEquals(2, groups.size)
        assertEquals(listOf(1, 3, 4), groups[0].repos.map { it.rank })
        assertEquals("llm", groups[0].name)
        assertEquals(listOf("llm", "agent", "mcp"), groups[0].topics)
        assertEquals(listOf(2, 5), groups[1].repos.map { it.rank })
        assertEquals(listOf("cli", "rust"), groups[1].topics)
    }

    @Test
    fun oneSharedTopicIsNotEnough() {
        val repos = listOf(repo(1, "python", "web"), repo(2, "python", "ml"))

        assertTrue(TopicGroups.group(repos).isEmpty())
    }

    @Test
    fun topicsAreComparedIgnoringCase() {
        val repos = listOf(repo(1, "MCP", "LLM"), repo(2, "mcp", "llm"))

        val groups = TopicGroups.group(repos)

        assertEquals(listOf(1, 2), groups.single().repos.map { it.rank })
        assertEquals("llm", groups.single().name)
    }

    @Test
    fun groupsOfSameSizeAreOrderedByBestRank() {
        val repos = listOf(
            repo(1, "a", "b"),
            repo(2, "c", "d"),
            repo(3, "c", "d"),
            repo(4, "a", "b"),
        )

        val groups = TopicGroups.group(repos)

        assertEquals(listOf(listOf(1, 4), listOf(2, 3)), groups.map { group -> group.repos.map { it.rank } })
    }
}
