package io.github.hiyuuna.trendtaker.pick

import io.github.hiyuuna.trendtaker.collect.CollectRun
import io.github.hiyuuna.trendtaker.collect.CollectRunRepository
import io.github.hiyuuna.trendtaker.collect.CollectStatus
import io.github.hiyuuna.trendtaker.trend.TrendCache
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.any
import org.mockito.BDDMockito.given
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import java.time.Instant

class PickOnStartupTest {

    private val pickService = mock(DailyPickService::class.java)
    private val trendCache = mock(TrendCache::class.java)
    private val runRepository = mock(CollectRunRepository::class.java)
    private val startup = PickOnStartup(pickService, trendCache, runRepository)
    private val anyInstant: Instant get() = any(Instant::class.java) ?: Instant.EPOCH

    private fun lastRun(status: CollectStatus, tracked: Int, failed: Int) {
        given(runRepository.findTopByOrderByStartedAtDesc()).willReturn(
            CollectRun(
                startedAt = Instant.parse("2026-12-08T00:05:00Z"),
                status = status,
                tracked = tracked,
                failed = failed,
                stoppedByRateLimit = false,
            ),
        )
    }

    @Test
    fun heldCollectionIsNotPickedOnStartup() {
        lastRun(CollectStatus.PARTIAL, tracked = 90, failed = 10)

        startup.pick()

        verify(pickService, never()).pickSafely(anyInstant)
        verify(pickService).fillMissingSafely()
    }

    @Test
    fun cleanCollectionIsPickedOnStartup() {
        lastRun(CollectStatus.SUCCEEDED, tracked = 100, failed = 0)

        startup.pick()

        verify(pickService).pickSafely(anyInstant)
    }

    @Test
    fun emptyDatabaseIsPickedOnStartup() {
        startup.pick()

        verify(pickService).pickSafely(anyInstant)
    }

    @Test
    fun fillingOldPicksDoesNotThrowAwayRankingsComputedAtStartup() {
        given(pickService.fillMissingSafely()).willReturn(2)

        startup.pick()

        verify(trendCache).evictPicks()
        verify(trendCache, never()).evictAll()
    }
}
