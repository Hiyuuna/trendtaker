package io.github.hiyuuna.trendtaker.cli

import com.github.ajalt.mordant.rendering.AnsiLevel
import com.github.ajalt.mordant.terminal.Terminal
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SearchTableTest {

    private val items = listOf(
        SearchItem(1, "janestreet/agent_skills", "https://github.com/janestreet/agent_skills", "Agent skills", null, 14012, 416, 7.5f),
        SearchItem(2, "KKKKhazix/agent-autoloop", "https://github.com/KKKKhazix/agent-autoloop", "让你的命令行 Agent 在后台自己接活、自己跟进到底；平时不烦你", "TypeScript", 7016, 75, 6.3f),
    )

    private fun render(width: Int): String =
        Terminal(ansiLevel = AnsiLevel.NONE, width = width).render(searchTable(items, width))

    @Test
    fun tableShowsResultsInRankOrder() {
        val output = render(120)

        assertTrue(output.indexOf("janestreet/agent_skills") < output.indexOf("KKKKhazix/agent-autoloop"))
    }

    @Test
    fun narrowTerminalKeepsRankNameAndNumbers() {
        val output = render(80)

        assertTrue(output.lines().any { it.trim().startsWith("1 ") })
        assertFalse(output.contains("│"))
        assertTrue(output.contains("janestreet/agent_skills"))
        assertTrue(output.contains("KKKKhazix/agent-autoloop"))
        assertTrue(output.contains("TypeScript"))
        assertTrue(output.contains("14,012"))
        assertTrue(output.contains("+416"))
    }

    @Test
    fun tableFitsTerminalWidth() {
        val output = render(80)

        output.lines().forEach { assertTrue(displayWidth(it) <= 80, it) }
    }

    @Test
    fun descriptionIsDroppedWhenThereIsNoRoom() {
        val output = render(60)

        assertFalse(output.contains("설명"))
        assertTrue(output.contains("janestreet/agent_skills"))
    }

    @Test
    fun missingDescriptionShowsDash() {
        assertEquals("-", fitWidth(null, 20))
        assertEquals("-", fitWidth("   ", 20))
    }

    @Test
    fun longTextIsCutToWidthWithEllipsis() {
        val result = fitWidth("a".repeat(50), 20)

        assertEquals(20, displayWidth(result))
        assertTrue(result.endsWith("…"))
    }

    @Test
    fun wideCharactersCountAsTwo() {
        assertEquals(4, displayWidth("리포"))
        assertEquals(6, displayWidth("ab한글"))
        assertTrue(displayWidth(fitWidth("让你的命令行在后台", 9)) <= 9)
    }

    @Test
    fun veryNarrowTerminalShortensNameButKeepsNumbers() {
        val output = render(60)

        assertTrue(output.contains("…"))
        assertTrue(output.contains("14,012"))
        assertTrue(output.contains("+416"))
        assertTrue(output.contains("TypeScript"))
        output.lines().forEach { assertTrue(displayWidth(it) <= 60, it) }
    }
}
