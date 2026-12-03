package io.github.hiyuuna.trendtaker.search.eval

import kotlin.math.ln
import kotlin.math.pow

data class EvalSummary(
    val ndcg: Double,
    val mrr: Double,
    val queries: Int,
    val skipped: Int,
)

object RankingMetrics {

    fun ndcgAt(ranked: List<String>, judgments: Map<String, Int>, k: Int): Double {
        val ideal = dcg(judgments.values.filter { it > 0 }.sortedDescending().take(k))
        if (ideal == 0.0) return 0.0
        return dcg(ranked.take(k).map { judgments[it] ?: 0 }) / ideal
    }

    fun reciprocalRank(ranked: List<String>, judgments: Map<String, Int>, k: Int): Double {
        val index = ranked.take(k).indexOfFirst { (judgments[it] ?: 0) > 0 }
        return if (index < 0) 0.0 else 1.0 / (index + 1)
    }

    fun evaluate(
        results: Map<String, List<String>>,
        judgments: Map<String, Map<String, Int>>,
        k: Int = 10,
    ): EvalSummary {
        val judged = judgments.filterValues { grades -> grades.values.any { it > 0 } }
        if (judged.isEmpty()) return EvalSummary(0.0, 0.0, 0, judgments.size)
        val ndcg = judged.map { (query, grades) -> ndcgAt(results[query].orEmpty(), grades, k) }
        val rr = judged.map { (query, grades) -> reciprocalRank(results[query].orEmpty(), grades, k) }
        return EvalSummary(ndcg.average(), rr.average(), judged.size, judgments.size - judged.size)
    }

    private fun dcg(grades: List<Int>): Double =
        grades.mapIndexed { index, grade -> (2.0.pow(grade) - 1) / log2(index + 2.0) }.sum()

    private fun log2(value: Double) = ln(value) / ln(2.0)
}
