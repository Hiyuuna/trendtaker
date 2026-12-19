package io.github.hiyuuna.trendtaker.trend

import org.junit.jupiter.api.Test
import org.mockito.BDDMockito.given
import org.mockito.Mockito.mock
import org.mockito.Mockito.times
import org.mockito.Mockito.verify

class CacheWarmerTest {

    private val trendController = mock(TrendController::class.java)
    private val streakService = mock(StreakService::class.java)

    @Test
    fun firstPageAndStreaksAreComputedAfterCollection() {
        CacheWarmer(trendController, streakService).onCollectFinished()

        verify(trendController, times(1)).trending(30, null, "day", "gained", null, false)
        verify(streakService, times(1)).streaks()
    }

    @Test
    fun oneFailureDoesNotSkipTheRest() {
        given(trendController.trending(30, null, "day", "gained", null, false))
            .willThrow(IllegalStateException("db down"))

        CacheWarmer(trendController, streakService).onCollectFinished()

        verify(streakService, times(1)).streaks()
    }
}
