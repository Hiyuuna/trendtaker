package io.github.hiyuuna.trendtaker.search.eval

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

class RankingMetricsTest {

    private val tolerance = 1e-4

    @Test
    fun perfectOrderScoresOne() {
        val judgments = mapOf("a" to 2, "b" to 1)

        assertEquals(1.0, RankingMetrics.ndcgAt(listOf("a", "b", "c"), judgments, 10), tolerance)
    }

    @Test
    fun relevantRepoAtSecondPlaceIsDiscounted() {
        val judgments = mapOf("a" to 2)

        val score = RankingMetrics.ndcgAt(listOf("x", "a"), judgments, 10)

        assertEquals(0.6309, score, tolerance)
    }

    @Test
    fun higherGradeAtTopScoresBetterThanSwappedOrder() {
        val judgments = mapOf("a" to 2, "b" to 1)

        val good = RankingMetrics.ndcgAt(listOf("a", "b"), judgments, 10)
        val swapped = RankingMetrics.ndcgAt(listOf("b", "a"), judgments, 10)

        assertEquals(1.0, good, tolerance)
        assertEquals(0.7967, swapped, tolerance)
    }

    @Test
    fun resultsBelowCutoffAreIgnored() {
        val ranked = (1..10).map { "x$it" } + "a"

        assertEquals(0.0, RankingMetrics.ndcgAt(ranked, mapOf("a" to 2), 10), tolerance)
        assertEquals(0.0, RankingMetrics.reciprocalRank(ranked, mapOf("a" to 2), 10), tolerance)
    }

    @Test
    fun reciprocalRankUsesFirstRelevantResult() {
        val judgments = mapOf("a" to 1, "b" to 2)

        assertEquals(1.0 / 3, RankingMetrics.reciprocalRank(listOf("x", "y", "a", "b"), judgments, 10), tolerance)
    }

    @Test
    fun noRelevantResultGivesZero() {
        assertEquals(0.0, RankingMetrics.reciprocalRank(listOf("x", "y"), mapOf("a" to 1), 10), tolerance)
    }

    @Test
    fun evaluateAveragesOverQueriesAndSkipsUnjudged() {
        val results = mapOf(
            "agent" to listOf("a", "b"),
            "rust" to listOf("x", "c"),
            "empty" to listOf("z"),
        )
        val judgments = mapOf(
            "agent" to mapOf("a" to 1),
            "rust" to mapOf("c" to 1),
            "empty" to mapOf("z" to 0),
        )

        val summary = RankingMetrics.evaluate(results, judgments)

        assertEquals(2, summary.queries)
        assertEquals(1, summary.skipped)
        assertEquals((1.0 + 0.5) / 2, summary.mrr, tolerance)
        assertEquals((1.0 + 0.6309) / 2, summary.ndcg, tolerance)
    }
}
