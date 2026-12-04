package io.github.hiyuuna.trendtaker.search

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SearchIndexTest {

    private fun doc(
        id: Long,
        fullName: String,
        description: String? = null,
        language: String? = null,
        topics: List<String> = emptyList(),
        gained: Int = 0,
    ) = SearchDoc(id, fullName, "https://github.com/$fullName", description, language, topics, 100 + gained, gained)

    private fun indexOf(vararg docs: SearchDoc) = SearchIndex().apply { rebuild(docs.toList()) }

    @Test
    fun keywordInDescriptionIsFound() {
        val index = indexOf(
            doc(1, "a/alpha", description = "fast vector database"),
            doc(2, "b/beta", description = "terminal file manager"),
        )

        val result = index.search("vector", 10)

        assertEquals(listOf("a/alpha"), result.map { it.fullName })
    }

    @Test
    fun nameIsSplitIntoWords() {
        val index = indexOf(doc(1, "alesha-pro/llm.asm"), doc(2, "x/other"))

        val result = index.search("llm", 10)

        assertEquals(listOf("alesha-pro/llm.asm"), result.map { it.fullName })
    }

    @Test
    fun nameMatchRanksAboveDescriptionMatch() {
        val index = indexOf(
            doc(1, "a/notes", description = "a small rust tool"),
            doc(2, "b/rust-notes", description = "notes"),
        )

        val result = index.search("rust", 10, trendWeight = 0f)

        assertEquals("b/rust-notes", result.first().fullName)
    }

    @Test
    fun trendWeightBreaksTieBetweenEqualTextMatches() {
        val index = indexOf(
            doc(1, "a/agent-kit", description = "agent toolkit", gained = 5),
            doc(2, "b/agent-box", description = "agent toolkit", gained = 900),
        )

        val withoutTrend = index.search("agent toolkit", 10, trendWeight = 0f)
        val withTrend = index.search("agent toolkit", 10, trendWeight = 1f)

        assertEquals(withoutTrend[0].score, withoutTrend[1].score)
        assertEquals("b/agent-box", withTrend.first().fullName)
    }

    @Test
    fun languageFilterKeepsOnlyThatLanguage() {
        val index = indexOf(
            doc(1, "a/cli", description = "cli tool", language = "Rust"),
            doc(2, "b/cli", description = "cli tool", language = "Go"),
        )

        val result = index.search("cli", 10, language = "go")

        assertEquals(listOf("b/cli"), result.map { it.fullName })
    }

    @Test
    fun topicsAreSearchable() {
        val index = indexOf(doc(1, "a/x", topics = listOf("machine-learning")), doc(2, "b/y"))

        val result = index.search("learning", 10)

        assertEquals(listOf("a/x"), result.map { it.fullName })
    }

    @Test
    fun specialCharactersDoNotBreakSearch() {
        val index = indexOf(doc(1, "a/cpp-lib", description = "c++ library"))

        val result = index.search("c++ (lib", 10)

        assertTrue(result.isNotEmpty())
    }

    @Test
    fun emptyIndexReturnsNothing() {
        assertTrue(SearchIndex().search("anything", 10).isEmpty())
    }

    @Test
    fun topicsAreReturned() {
        val index = indexOf(doc(1, "a/alpha", description = "vector store", topics = listOf("vector-database", "rag")))

        val result = index.search("vector", 10)

        assertEquals(listOf("vector-database", "rag"), result.single().topics)
    }
}
