package io.github.hiyuuna.trendtaker.cli

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AiSummaryTextTest {

    private val response = AiSummaryResponse(
        day = "2026-12-18",
        items = listOf(AiSummaryItem("octocat/world", "오늘 별이 평소의 12배 늘었습니다.")),
    )

    @Test
    fun onlySummariesOfTheSameDayAreUsed() {
        assertEquals(1, summariesFor("2026-12-18", response).size)
        assertTrue(summariesFor("2026-12-17", response).isEmpty())
        assertTrue(summariesFor(null, response).isEmpty())
    }

    @Test
    fun blockKeepsRankOrderAndSkipsReposWithoutSummary() {
        val summaries = mapOf("octocat/b" to "둘째 요약", "octocat/a" to "첫째 요약")
        val block = aiSummaryBlock(listOf("octocat/a", "octocat/x", "octocat/b"), summaries)!!

        assertTrue(block.indexOf("첫째 요약") < block.indexOf("둘째 요약"))
        assertFalse(block.contains("octocat/x"))
    }

    @Test
    fun noBlockWhenNothingIsSummarized() {
        assertNull(aiSummaryBlock(listOf("octocat/a"), emptyMap()))
    }

    @Test
    fun controlCharactersAreRemoved() {
        val block = aiSummaryBlock(listOf("octocat/a"), mapOf("octocat/a" to "요약\u001B[2J끝"))!!

        assertFalse(block.contains("\u001B[2J"))
    }
}
