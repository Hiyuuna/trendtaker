package io.github.hiyuuna.trendtaker.chronicle

import org.junit.jupiter.api.Test
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DayHeatsTest {

    private val day = LocalDate.parse("2099-03-20")

    private fun top(day: LocalDate, gained: Int, firstRepo: Long = 1, size: Int = 10) =
        (0 until size).map { HeatRow(day, firstRepo + it, gained) }

    private fun past(days: Int, gained: Int = 100) = (1..days).flatMap { top(day.minusDays(it.toLong()), gained) }

    @Test
    fun dayIsComparedWithTheUsualSum() {
        assertEquals(HeatLevel.BUSY, DayHeats.latest(past(14) + top(day, 120))?.level)
        assertEquals(HeatLevel.NORMAL, DayHeats.latest(past(14) + top(day, 119))?.level)
        assertEquals(HeatLevel.NORMAL, DayHeats.latest(past(14) + top(day, 81))?.level)
        assertEquals(HeatLevel.QUIET, DayHeats.latest(past(14) + top(day, 80))?.level)
    }

    @Test
    fun oneExtremeDayDoesNotMoveTheUsualValue() {
        val rows = past(14).map { if (it.day == day.minusDays(3)) it.copy(gained = 100_000) else it }

        assertEquals(1000, DayHeats.latest(rows + top(day, 100))?.usualGained)
    }

    @Test
    fun daysOlderThanTheWindowAreIgnored() {
        val old = (15..40).flatMap { top(day.minusDays(it.toLong()), 9000) }

        assertEquals(1000, DayHeats.latest(old + past(14) + top(day, 100))?.usualGained)
    }

    @Test
    fun newcomersAreReposThatWereNotInYesterdaysTop() {
        assertEquals(4, DayHeats.latest(past(14) + top(day, 100, firstRepo = 5))?.newcomers)
    }

    @Test
    fun nothingIsSaidWithoutEnoughRecords() {
        assertNull(DayHeats.latest(emptyList()))
        assertNull(DayHeats.latest(past(6) + top(day, 100)))
        assertNull(DayHeats.latest(past(14) + top(day, 100, size = 9)))
        assertNull(DayHeats.latest(past(14).filter { it.day != day.minusDays(1) } + top(day, 100)))
    }
}
