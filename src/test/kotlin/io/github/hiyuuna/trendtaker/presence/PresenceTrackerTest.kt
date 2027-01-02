package io.github.hiyuuna.trendtaker.presence

import com.github.benmanes.caffeine.cache.Ticker
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PresenceTrackerTest {

    private class FakeTime(var now: Instant) : Clock(), Ticker {
        override fun getZone(): ZoneId = ZoneOffset.UTC
        override fun withZone(zone: ZoneId): Clock = this
        override fun instant(): Instant = now
        override fun read(): Long = now.toEpochMilli() * 1_000_000
        fun advance(d: Duration) { now = now.plus(d) }
    }

    private fun id(n: Int) = "tab-" + n.toString().padStart(16, '0')

    @Test
    fun tabsAreCountedUntilTheyStopSendingSignals() {
        val time = FakeTime(Instant.parse("2099-05-01T10:00:00Z"))
        val tracker = PresenceTracker(clock = time, ticker = time)

        tracker.beat(id(1))
        tracker.beat(id(2))
        tracker.beat(id(1))
        assertEquals(2, tracker.onlineNow())

        time.advance(Duration.ofSeconds(90))
        tracker.beat(id(2))
        time.advance(Duration.ofSeconds(60))

        assertEquals(1, tracker.onlineNow())
    }

    @Test
    fun dayTotalsAreHandedOverWhenTheDayChanges() {
        val time = FakeTime(Instant.parse("2099-05-01T23:59:00Z"))
        val tracker = PresenceTracker(clock = time, ticker = time)
        tracker.beat(id(1))
        tracker.beat(id(2))
        tracker.beat(id(3))

        // 어제 탭들은 신호가 끊겨 빠지고, 오늘 첫 탭만 남는다.
        time.advance(Duration.ofMinutes(3))
        val (_, finished) = tracker.beat(id(4))

        assertEquals(DayCount(LocalDate.parse("2099-05-01"), 3, 3), finished)
        assertEquals(listOf(DayCount(LocalDate.parse("2099-05-02"), 1, 1)), tracker.snapshot())
        assertNull(tracker.beat(id(5)).second)
    }

    @Test
    fun membersAreCountedOncePerAccount() {
        val time = FakeTime(Instant.parse("2099-05-01T10:00:00Z"))
        val tracker = PresenceTracker(clock = time, ticker = time)

        tracker.beat(id(1), memberId = 7)
        tracker.beat(id(2), memberId = 7)
        tracker.beat(id(3), memberId = 8)
        tracker.beat(id(4))

        assertEquals(4, tracker.onlineNow())
        assertEquals(2, tracker.membersNow())
        time.advance(Duration.ofMinutes(3))
        assertEquals(0, tracker.membersNow())
    }

    @Test
    fun onlyRandomLookingIdsAreAccepted() {
        assertTrue(PresenceTracker.isValidId("aZ09_-aZ09_-aZ09"))
        assertFalse(PresenceTracker.isValidId("short"))
        assertFalse(PresenceTracker.isValidId("has space in the id value"))
        assertFalse(PresenceTracker.isValidId("x".repeat(65)))
    }

    @Test
    fun madeUpIdsStopBeingRememberedAtTheLimit() {
        val time = FakeTime(Instant.parse("2099-05-01T10:00:00Z"))
        val tracker = PresenceTracker(clock = time, ticker = time, maxDailyIds = 10, maxOnline = 5)

        repeat(100) { tracker.beat(id(it)) }

        assertTrue(tracker.onlineNow() <= 5)
        assertEquals(10, tracker.snapshot().last().visitors)
    }
}
