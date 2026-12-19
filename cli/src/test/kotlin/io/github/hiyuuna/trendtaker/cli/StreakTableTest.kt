package io.github.hiyuuna.trendtaker.cli

import com.github.ajalt.mordant.rendering.AnsiLevel
import com.github.ajalt.mordant.terminal.Terminal
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class StreakTableTest {

    private val active = StreakItem("octocat/hello", "TOP", 7, "2026-12-12", "2026-12-18", true)
    private val ended = StreakItem("octocat/world", "RANK", 6, "2026-12-05", "2026-12-10", false)

    @Test
    fun badgeMatchesTheWebText() {
        assertEquals("Top 10 7일째", streakBadge(active))
        assertEquals("Top 100 6일, 2026-12-10 종료", streakBadge(ended))
    }

    @Test
    fun tableKeepsServerOrder() {
        val output = Terminal(ansiLevel = AnsiLevel.NONE, width = 120).render(streakTable(listOf(active, ended)))

        assertTrue(output.indexOf("octocat/hello") < output.indexOf("octocat/world"))
        assertTrue(output.contains("Top 10 7일째"))
    }
}
