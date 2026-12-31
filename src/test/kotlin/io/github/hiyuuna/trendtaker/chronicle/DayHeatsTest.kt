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
        assertEquals(HeatLevel.BUSY, DayHeats(past(14) + top(day, 120)).latest()?.level)
        assertEquals(HeatLevel.NORMAL, DayHeats(past(14) + top(day, 119)).latest()?.level)
        assertEquals(HeatLevel.NORMAL, DayHeats(past(14) + top(day, 81)).latest()?.level)
        assertEquals(HeatLevel.QUIET, DayHeats(past(14) + top(day, 80)).latest()?.level)
    }

    @Test
    fun oneExtremeDayDoesNotMoveTheUsualValue() {
        val rows = past(14).map { if (it.day == day.minusDays(3)) it.copy(gained = 100_000) else it }

        assertEquals(1000, DayHeats(rows + top(day, 100)).latest()?.usualGained)
    }

    @Test
    fun daysOlderThanTheWindowAreIgnored() {
        val old = (15..40).flatMap { top(day.minusDays(it.toLong()), 9000) }

        assertEquals(1000, DayHeats(old + past(14) + top(day, 100)).latest()?.usualGained)
    }

    @Test
    fun newcomersAreReposThatWereNotInYesterdaysTop() {
        assertEquals(4, DayHeats(past(14) + top(day, 100, firstRepo = 5)).latest()?.newcomers)
    }

    @Test
    fun nothingIsSaidWithoutEnoughRecords() {
        assertNull(DayHeats(emptyList()).latest())
        assertNull(DayHeats(past(6) + top(day, 100)).latest())
        assertNull(DayHeats(past(14) + top(day, 100, size = 9)).latest())
        assertNull(DayHeats(past(14).filter { it.day != day.minusDays(1) } + top(day, 100)).latest())
    }

    @Test
    fun anyRecordedDayCanBeAsked() {
        val heats = DayHeats(past(14) + top(day, 200) + top(day.plusDays(1), 100))

        assertEquals(HeatLevel.BUSY, heats.of(day)?.level)
        assertEquals(HeatLevel.NORMAL, heats.of(day.plusDays(1))?.level)
        assertNull(heats.of(day.plusDays(2)))
        // 앞에 7일이 쌓이기 전의 날은 말하지 않는다.
        assertNull(heats.of(day.minusDays(8)))
        assertEquals(HeatLevel.NORMAL, heats.of(day.minusDays(7))?.level)
    }

    @Test
    fun repoIsNewOnlyWhenYesterdayIsKnown() {
        val heats = DayHeats(top(day.minusDays(1), 100) + top(day, 100, firstRepo = 5))

        assertEquals(listOf(false, true), listOf(heats.isNew(day, 10), heats.isNew(day, 11)))
        assertEquals(false, heats.isNew(day.minusDays(1), 1))
    }
}
