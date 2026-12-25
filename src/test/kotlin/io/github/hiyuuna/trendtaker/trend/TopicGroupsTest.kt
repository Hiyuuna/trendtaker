package io.github.hiyuuna.trendtaker.trend

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TopicGroupsTest {

    private fun repo(rank: Int, vararg topics: String) =
        RankedRepo(rank, "owner/repo-$rank", "https://github.com/owner/repo-$rank", topics.toList())

    @Test
    fun reposAreGroupedByTheTopicThatCoversMost() {
        val repos = listOf(
            repo(1, "mcp", "rag", "agent"),
            repo(2, "rust", "cli"),
            repo(3, "mcp", "rag"),
            repo(4, "rag", "agent", "python"),
            repo(5, "rust", "cli", "terminal"),
            repo(6, "game"),
        )

        val groups = TopicGroups.group(repos)

        assertEquals(2, groups.size)
        assertEquals("rag", groups[0].name)
        assertEquals(listOf(1, 3, 4), groups[0].repos.map { it.rank })
        assertEquals(listOf("rag", "agent", "mcp"), groups[0].topics)
        assertEquals(listOf(2, 5), groups[1].repos.map { it.rank })
        assertEquals(listOf("cli", "rust"), groups[1].topics)
    }

    @Test
    fun chainOfOverlappingReposIsNotMergedIntoOneGroup() {
        // 이웃끼리는 토픽이 두 개씩 겹치지만 1번과 5번은 전혀 다르다. 예전 방식은 다섯 개를 한 그룹으로 묶었다.
        val repos = listOf(
            repo(1, "claude-code", "agent"),
            repo(2, "claude-code", "agent", "mcp"),
            repo(3, "agent", "mcp", "rag"),
            repo(4, "mcp", "rag", "vector-db"),
            repo(5, "rag", "vector-db"),
        )

        val groups = TopicGroups.group(repos)

        assertEquals(listOf("agent", "rag"), groups.map { it.name })
        assertEquals(listOf(listOf(1, 2, 3), listOf(4, 5)), groups.map { group -> group.repos.map { it.rank } })
    }

    @Test
    fun topicOnMostTopReposDoesNotSwallowEveryField() {
        // tool이 모든 리포에 붙어 있어도 분야(rust, homelab)별로 나뉜다. 절반인 rust, homelab은 남는다.
        val repos = (1..20).map { rank -> if (rank % 2 == 1) repo(rank, "tool", "rust") else repo(rank, "tool", "homelab") }

        val groups = TopicGroups.group(repos)

        assertEquals(listOf("rust", "homelab"), groups.map { it.name })
        assertTrue(groups.none { "tool" in it.topics })
        assertEquals(setOf("tool"), TopicGroups.genericTopics(repos.map { it.topics.toSet() }))
    }

    @Test
    fun umbrellaAiTopicsNeverMakeAGroup() {
        val repos = listOf(repo(1, "AI", "llm", "claude-code"), repo(2, "ai", "LLM"), repo(3, "ai", "llm", "claude-code"))

        assertEquals(listOf("claude-code"), TopicGroups.group(repos).map { it.name })
    }

    @Test
    fun commonTopicsAreKeptWhenThereAreFewRepos() {
        val repos = listOf(repo(1, "python", "web"), repo(2, "python", "ml"))

        assertEquals(listOf("python"), TopicGroups.group(repos).map { it.name })
    }

    @Test
    fun unrelatedTopicsAreIgnored() {
        val repos = listOf(repo(1, "hacktoberfest2026", "awesome"), repo(2, "Hacktoberfest", "awesome"))

        assertTrue(TopicGroups.group(repos).isEmpty())
    }

    @Test
    fun topicsAreComparedIgnoringCase() {
        val repos = listOf(repo(1, "MCP", "RAG"), repo(2, "mcp", "rag"))

        val groups = TopicGroups.group(repos)

        assertEquals(listOf(1, 2), groups.single().repos.map { it.rank })
        assertEquals("mcp", groups.single().name)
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

    @Test
    fun numberOfGroupsIsLimited() {
        val repos = (0 until 30).map { i -> repo(i + 1, "topic-${i / 2}") }

        assertEquals(TopicGroups.MAX_GROUPS, TopicGroups.group(repos).size)
    }

    @Test
    fun keywordsAreRankedByRepoCountThenName() {
        val current = listOf(
            listOf("mcp", "agent"),
            listOf("mcp", "rust"),
            listOf("MCP", "agent"),
            listOf("rust", "cli"),
        )

        val keywords = TopicGroups.keywords(current)

        assertEquals(listOf("mcp", "agent", "rust"), keywords.map { it.name })
        assertEquals(listOf(1, 2, 3), keywords.map { it.rank })
        assertEquals(listOf(3, 2, 2), keywords.map { it.repos })
        // 지난주가 없으면 비교할 값도 없다.
        assertTrue(keywords.all { it.previousRepos == null && it.previousRank == null })
    }

    @Test
    fun keywordsLeaveOutUmbrellaTopicsAndTopicsOnOneRepo() {
        val current = listOf(
            listOf("ai", "llm", "mcp"),
            listOf("ai", "llm", "mcp"),
            listOf("ai", "hacktoberfest2026", "solo"),
        )

        val keywords = TopicGroups.keywords(current)

        assertEquals(listOf("mcp"), keywords.map { it.name })
    }

    @Test
    fun keywordsCarryLastWeeksRankAndCount() {
        val current = listOf(
            listOf("mcp", "agent", "tauri"),
            listOf("mcp", "agent", "tauri"),
            listOf("mcp"),
        )
        val previous = listOf(
            listOf("agent", "mcp"),
            listOf("agent", "mcp"),
            listOf("agent", "tauri"),
        )

        val keywords = TopicGroups.keywords(current, previous).associateBy { it.name }

        // 지난주 순위: agent 3개로 1위, mcp 2개로 2위. tauri는 리포 하나뿐이라 순위에 없었다.
        assertEquals(1, keywords.getValue("mcp").rank)
        assertEquals(2, keywords.getValue("mcp").previousRank)
        assertEquals(2, keywords.getValue("mcp").previousRepos)
        assertEquals(2, keywords.getValue("agent").rank)
        assertEquals(1, keywords.getValue("agent").previousRank)
        assertEquals(3, keywords.getValue("agent").previousRepos)
        assertEquals(null, keywords.getValue("tauri").previousRank)
        assertEquals(1, keywords.getValue("tauri").previousRepos)
    }

    @Test
    fun keywordsAreLimited() {
        val current = (1..15).flatMap { n -> listOf(listOf("topic-%02d".format(n)), listOf("topic-%02d".format(n))) }

        val keywords = TopicGroups.keywords(current)

        assertEquals(TopicGroups.MAX_KEYWORDS, keywords.size)
        assertEquals("topic-01", keywords.first().name)
    }

    @Test
    fun sameMeaningTopicsFormOneGroup() {
        val repos = listOf(
            repo(1, "agents", "python"),
            repo(2, "agent"),
            repo(3, "ai-agents"),
            repo(4, "agents"),
            repo(5, "game"),
        )

        val groups = TopicGroups.group(repos)

        // 표기가 셋으로 갈려도 한 그룹이고, 이름은 가장 많이 쓰인 표기다.
        assertEquals(1, groups.size)
        assertEquals("agents", groups[0].name)
        assertEquals(listOf(1, 2, 3, 4), groups[0].repos.map { it.rank })
    }

    @Test
    fun groupUsesTheSameNamesAsTheCountsWhenSpellingsTie() {
        // 이번 주에 agent와 agents가 같은 수(2개씩)로 붙었다. 이번 주만 보면 짧은 agent가 대표가 되고,
        // 지난주까지 보면 지난주에 더 많던 agents가 대표가 된다. 그룹과 리포 수 세기가 다른 표를 쓰면 이름이 어긋난다.
        val repos = listOf(
            repo(1, "agent", "rust"), repo(2, "agent", "go"),
            repo(3, "agents", "python"), repo(4, "agents", "zig"),
        )
        val lastWeek = listOf(listOf("agents"), listOf("agents"), listOf("agents"))
        val names = TopicGroups.mergedNames(repos.map { it.topics }, lastWeek)

        assertEquals("agents", names["agent"])
        assertEquals(listOf("agents"), TopicGroups.group(repos, names = names).map { it.name })
        assertEquals("agents", TopicGroups.keywords(repos.map { it.topics }, lastWeek).first().name)
        // 표를 주지 않으면 이번 주만 보고 agent를 고른다(예전 동작).
        assertEquals(listOf("agent"), TopicGroups.group(repos).map { it.name })
    }

    @Test
    fun hyphenVariantsAndKnownAliasesAreMerged() {
        val repos = listOf(
            repo(1, "self-hosted"),
            repo(2, "selfhosted"),
            repo(3, "rag"),
            repo(4, "retrieval-augmented-generation"),
            repo(5, "RAG"),
        )

        val groups = TopicGroups.group(repos)

        // 표기별 리포 수가 같으면 짧은 표기가 이름이 된다.
        assertEquals(listOf("rag", "selfhosted"), groups.map { it.name })
        assertEquals(listOf(3, 4, 5), groups[0].repos.map { it.rank })
        assertEquals(listOf(1, 2), groups[1].repos.map { it.rank })
    }

    @Test
    fun topicsWithoutAPairKeepTheirName() {
        val repos = listOf(
            repo(1, "kubernetes", "ios"),
            repo(2, "kubernetes", "io"),
            repo(3, "express", "expres"),
        )

        // s로 끝나도 짝이 없으면 그대로고, ios와 io, express와 expres는 복수형 관계가 아니라 합치지 않는다.
        assertTrue(TopicGroups.mergedNames(repos.map { it.topics }).isEmpty())
        assertEquals(listOf("kubernetes"), TopicGroups.group(repos).map { it.name })
    }

    @Test
    fun keywordsCountMergedTopicsAndCompareWithLastWeekUnderTheSameName() {
        val current = listOf(
            listOf("agents"),
            listOf("agents", "agent"),
            listOf("ai-agents"),
            listOf("rust"),
            listOf("rust"),
        )
        // 지난주에는 단수 표기만 있었다. 이름이 달라도 같은 키워드로 비교한다.
        val previous = listOf(listOf("agent"), listOf("agent"), listOf("rust"), listOf("rust"))

        val keywords = TopicGroups.keywords(current, previous)

        assertEquals(listOf("agents", "rust"), keywords.map { it.name })
        // 한 리포에 두 표기가 같이 있어도 한 번만 센다.
        assertEquals(listOf(3, 2), keywords.map { it.repos })
        assertEquals(listOf(2, 2), keywords.map { it.previousRepos })
        assertEquals(listOf(1, 2), keywords.map { it.previousRank })
    }
}
