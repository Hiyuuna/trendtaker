package io.github.hiyuuna.trendtaker.algo

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

class SimilarityTest {

    @Test
    fun jaccardOfOverlappingTopics() {
        assertEquals(0.5, Similarity.jaccard(setOf("a", "b", "c"), setOf("b", "c", "d")))
        assertEquals(0.0, Similarity.jaccard(emptySet<String>(), emptySet()))
    }

    @Test
    fun mostSimilarSkipsUnrelatedRepos() {
        val target = setOf("llm", "agent", "python")
        val candidates = mapOf(
            1L to setOf("llm", "agent"),
            2L to setOf("rust", "cli"),
            3L to setOf("llm", "python", "agent", "rag"),
        )

        assertEquals(listOf(3L, 1L), Similarity.mostSimilar(target, candidates, 5).map { it.first })
    }
}
