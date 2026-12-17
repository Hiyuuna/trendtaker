package io.github.hiyuuna.trendtaker.trend

import org.junit.jupiter.api.Test
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class StreaksTest {

    private val start = LocalDate.parse("2099-01-01")
    private fun day(n: Int): LocalDate = start.plusDays(n.toLong())
    private fun days(range: IntRange) = range.map(::day)

    /** n일째에 순위 rank로 든 기록. 직전 스냅샷은 전날이다. */
    private fun hit(repoId: Long, n: Int, rank: Int = 1, prev: Int = n - 1) = StreakHit(repoId, day(prev), day(n), rank)

    private fun find(collection: List<LocalDate>, hits: List<StreakHit>, maxRank: Int = 100) =
        Streaks.find(collection, hits, maxRank = maxRank, minDays = 5, holdDays = 5)

    @Test
    fun fiveDaysInARowIsAStreak() {
        val result = find(days(0..10), (6..10).map { hit(1, it) })

        val run = result.getValue(1)
        assertEquals(5, run.days)
        assertEquals(day(6), run.startedOn)
        assertEquals(day(10), run.lastOn)
        assertTrue(run.active)
    }

    @Test
    fun fourDaysIsNotEnough() {
        assertTrue(find(days(0..10), (7..10).map { hit(1, it) }).isEmpty())
    }

    @Test
    fun brokenStreakStaysForHoldDays() {
        // 1~6일 연속, 7일에 끊김. 오늘(10일)은 끊긴 지 3일째라 남는다.
        val result = find(days(0..10), (1..6).map { hit(1, it) })

        val run = result.getValue(1)
        assertEquals(6, run.days)
        assertEquals(day(6), run.lastOn)
        assertFalse(run.active)
    }

    @Test
    fun brokenStreakDisappearsAfterHoldDays() {
        // 7일에 끊겼고 오늘이 12일이면 5일이 지났다.
        assertTrue(find(days(0..12), (1..6).map { hit(1, it) }).isEmpty())
    }

    @Test
    fun dayWithoutCollectionDoesNotBreakStreak() {
        // 서버 장애로 8일에 수집이 없었다. 9일 기록의 직전 스냅샷은 7일이다.
        val collection = days(0..10).filter { it != day(8) }
        val hits = listOf(hit(1, 6), hit(1, 7), hit(1, 9, prev = 7), hit(1, 10))

        // 4일 연속은 배지 기준(5일)이 안 된다. 수집이 없던 8일에서 끊겼다면 1일로 나왔을 것이다.
        assertNull(find(collection, hits)[1])
        assertEquals(5, find(collection, hits + hit(1, 5))[1]?.days)
    }

    @Test
    fun missingSnapshotIsCoveredByNextRecord() {
        // 8일에 수집은 했지만 이 리포만 빠졌다. 9일 기록이 하루 평균으로 순위에 들면 8일도 채운다.
        val hits = listOf(hit(1, 6), hit(1, 7), hit(1, 9, prev = 7), hit(1, 10))

        val run = find(days(0..10), hits).getValue(1)
        assertEquals(5, run.days)
        assertTrue(run.active)
    }

    @Test
    fun newerStreakReplacesOlderOne() {
        val hits = (0..5).map { hit(1, it) } + (8..12).map { hit(1, it) }

        val run = find(days(0..12), hits).getValue(1)
        assertEquals(day(8), run.startedOn)
        assertEquals(5, run.days)
    }

    @Test
    fun rankOutsideLimitDoesNotCount() {
        val hits = (6..10).map { hit(1, it, rank = if (it == 8) 50 else 3) }

        assertEquals(5, find(days(0..10), hits, maxRank = 100)[1]?.days)
        assertNull(find(days(0..10), hits, maxRank = 10)[1])
    }

    @Test
    fun noCollectionDaysGivesNothing() {
        assertTrue(find(emptyList(), listOf(hit(1, 1))).isEmpty())
    }
}
