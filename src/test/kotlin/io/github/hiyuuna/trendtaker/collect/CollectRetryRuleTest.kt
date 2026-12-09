package io.github.hiyuuna.trendtaker.collect

import org.junit.jupiter.api.Test
import java.time.Instant
import java.time.LocalDate
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CollectRetryRuleTest {

    private val today = LocalDate.parse("2026-12-08")

    private fun run(status: CollectStatus, startedAt: String = "2026-12-08T00:05:00Z", tracked: Int = 90, failed: Int = 10) =
        CollectRun(
            startedAt = Instant.parse(startedAt),
            status = status,
            tracked = tracked,
            failed = failed,
            stoppedByRateLimit = false,
        )

    @Test
    fun heldCollectionTodayIsRetried() {
        assertTrue(CollectScheduler.needsRetry(run(CollectStatus.PARTIAL), today, pickedToday = false))
    }

    @Test
    fun cleanCollectionIsNotRetried() {
        assertFalse(CollectScheduler.needsRetry(run(CollectStatus.SUCCEEDED, failed = 0), today, pickedToday = false))
    }

    @Test
    fun alreadyPickedDayIsNotRetried() {
        assertFalse(CollectScheduler.needsRetry(run(CollectStatus.PARTIAL), today, pickedToday = true))
    }

    @Test
    fun yesterdaysCollectionIsNotRetried() {
        assertFalse(
            CollectScheduler.needsRetry(run(CollectStatus.PARTIAL, startedAt = "2026-12-07T00:05:00Z"), today, pickedToday = false),
        )
    }

    @Test
    fun noCollectionIsNotRetried() {
        assertFalse(CollectScheduler.needsRetry(null, today, pickedToday = false))
    }
}
