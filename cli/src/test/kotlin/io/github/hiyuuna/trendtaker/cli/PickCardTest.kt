package io.github.hiyuuna.trendtaker.cli

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PickCardTest {

    private val ansi = Regex("\u001B\\[[0-9;]*m")

    private val pick = PickItem(
        pickedOn = "2026-12-08",
        fullName = "octocat/fast-agent",
        description = "A lightweight tool",
        descriptionKo = "가벼운 도구",
        language = "Rust",
        topics = listOf("cli", "llm"),
        createdAt = "2026-11-17T00:00:00Z",
        source = "rising",
        sourceRank = 1,
        stars = 12480,
        gained = 830,
        ratio = 4.2,
        gained7d = 2100,
        forksGained = 64,
        openPrs = 38,
        openIssues = 112,
        sponsors = 0,
    )

    private fun render(item: PickItem = pick) = pickCard(item, 80).replace(ansi, "")

    @Test
    fun cardShowsKoreanTitleAndOriginal() {
        val output = render()

        assertTrue(output.contains("가벼운 도구"))
        assertTrue(output.contains("A lightweight tool"))
        assertTrue(output.contains("급상승 · 평소의 4.2배"))
        assertTrue(output.contains("만든 지 21일"))
    }

    @Test
    fun cardShowsStats() {
        val output = render()

        assertTrue(output.contains("+830"))
        assertTrue(output.contains("+2,100 (in one week)"))
        assertTrue(output.contains("이슈 112"))
        assertTrue(output.contains("아직 없음"))
    }

    @Test
    fun linkIsShownOnlyForValidName() {
        assertTrue(render().contains("https://github.com/octocat/fast-agent"))
        assertFalse(render(pick.copy(fullName = "bad name")).contains("https://"))
    }

    @Test
    fun longTitleIsWrapped() {
        val lines = wrap("가".repeat(10) + " " + "나".repeat(10), 24)

        assertTrue(lines.size == 2)
    }
}
