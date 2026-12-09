package io.github.hiyuuna.trendtaker.trend

import org.junit.jupiter.api.Test
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ResumedTest {

    private val d = LocalDate.of(2026, 10, 1)

    @Test
    fun `42일 만에 다시 찍었는데 별이 늘어 있으면 그 기록을 돌려준다`() {
        val points = listOf(d to 500, d.plusDays(42) to 810, d.plusDays(43) to 900)
        assertEquals(Resumed(d.plusDays(42), 42, 310), RepoInsightsService.resumedAfterGap(points))
    }

    @Test
    fun `간격이 짧거나 별이 안 늘었으면 없다`() {
        assertNull(RepoInsightsService.resumedAfterGap(listOf(d to 500, d.plusDays(3) to 900)))
        assertNull(RepoInsightsService.resumedAfterGap(listOf(d to 500, d.plusDays(30) to 500)))
    }

    @Test
    fun `오래전에 다시 뜬 일은 지금과 상관없으니 보지 않는다`() {
        val points = listOf(d to 500, d.plusDays(30) to 800) + (31L..60L).map { d.plusDays(it) to 800 + it.toInt() }
        assertNull(RepoInsightsService.resumedAfterGap(points))
    }

    @Test
    fun `기록이 없거나 하나면 없다`() {
        assertNull(RepoInsightsService.resumedAfterGap(emptyList()))
        assertNull(RepoInsightsService.resumedAfterGap(listOf(d to 1)))
    }
}
