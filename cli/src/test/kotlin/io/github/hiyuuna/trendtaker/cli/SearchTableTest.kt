package io.github.hiyuuna.trendtaker.cli

import com.github.ajalt.mordant.rendering.AnsiLevel
import com.github.ajalt.mordant.terminal.Terminal
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SearchTableTest {

    private val items = listOf(
        SearchItem(1, "octocat/agent", "https://github.com/octocat/agent", "Agent skills", "Python", 1200, 85, 7.5f),
        SearchItem(2, "octocat/tools", "https://github.com/octocat/tools", null, null, 300, 4, 5.1f),
    )

    private fun render(): String =
        Terminal(ansiLevel = AnsiLevel.NONE, width = 140).render(searchTable(items))

    @Test
    fun tableShowsResultsInRankOrder() {
        val output = render()

        assertTrue(output.indexOf("octocat/agent") < output.indexOf("octocat/tools"))
    }

    @Test
    fun tableShowsLanguageStarsAndGain() {
        val output = render()

        assertTrue(output.contains("Python"))
        assertTrue(output.contains("1,200"))
        assertTrue(output.contains("+85"))
        assertTrue(output.contains("Agent skills"))
    }

    @Test
    fun missingLanguageAndDescriptionShowDash() {
        assertEquals("-", shortText(null, 40))
        assertEquals("-", shortText("   ", 40))
    }

    @Test
    fun longDescriptionIsCutWithEllipsis() {
        val result = shortText("a".repeat(50), 40)

        assertEquals(40, result.length)
        assertTrue(result.endsWith("…"))
    }

    @Test
    fun descriptionIsJoinedIntoOneLine() {
        assertEquals("first line second", shortText("first line\n  second", 40))
    }
}
