package io.github.hiyuuna.trendtaker.collect

import org.junit.jupiter.api.Test
import java.time.LocalDate
import kotlin.test.assertEquals

class DiscoverWindowsTest {

    private val today = LocalDate.parse("2026-12-17")

    @Test
    fun thirtyDaysSplitIntoTenWindowsOfThreeDays() {
        val windows = CollectService.discoverWindows(today, 30, 3)

        assertEquals(10, windows.size)
        assertEquals(LocalDate.parse("2026-12-15") to today, windows.first())
        assertEquals(LocalDate.parse("2026-11-18") to LocalDate.parse("2026-11-20"), windows.last())
    }

    @Test
    fun lastWindowIsShorterWhenDaysDoNotDivide() {
        // 30일을 7일씩: 7, 7, 7, 7, 2일. 오래된 끝은 예전 검색(created:>오늘-30)과 같은 날에서 멈춘다.
        val windows = CollectService.discoverWindows(today, 30, 7)

        assertEquals(5, windows.size)
        assertEquals(LocalDate.parse("2026-11-18") to LocalDate.parse("2026-11-19"), windows.last())
    }

    @Test
    fun windowAsLongAsRangeGivesOneSearch() {
        assertEquals(listOf(LocalDate.parse("2026-11-18") to today), CollectService.discoverWindows(today, 30, 30))
    }

    @Test
    fun windowsCoverEveryDayOnce() {
        val days = CollectService.discoverWindows(today, 30, 4)
            .flatMap { (from, to) -> generateSequence(from) { it.plusDays(1) }.takeWhile { !it.isAfter(to) }.toList() }

        assertEquals(30, days.size)
        assertEquals(30, days.toSet().size)
    }
}
