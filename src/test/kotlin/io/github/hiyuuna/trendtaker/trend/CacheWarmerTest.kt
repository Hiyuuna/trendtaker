package io.github.hiyuuna.trendtaker.trend

import org.junit.jupiter.api.Test
import org.mockito.BDDMockito.given
import org.mockito.Mockito.mock
import org.mockito.Mockito.times
import org.mockito.Mockito.verify
import org.mockito.Mockito.verifyNoInteractions

class CacheWarmerTest {

    private val trendController = mock(TrendController::class.java)
    private val streakService = mock(StreakService::class.java)
    private val ownerRankService = mock(OwnerRankService::class.java)
    private val risingService = mock(RisingService::class.java)

    private fun warmer(onStartup: Boolean = true) =
        CacheWarmer(trendController, streakService, ownerRankService, risingService, onStartup)

    @Test
    fun firstPageAndStreaksAreComputedAfterCollection() {
        warmer().onCollectFinished()

        verify(trendController, times(1)).trending(30, null, "day", "gained", null, false)
        verify(streakService, times(1)).streaks()
        verify(risingService, times(1)).rising(TrendService.MAX_LIMIT)
        verify(ownerRankService, times(1)).weekly()
    }

    @Test
    fun oneFailureDoesNotSkipTheRest() {
        given(trendController.trending(30, null, "day", "gained", null, false))
            .willThrow(IllegalStateException("db down"))

        warmer().onCollectFinished()

        verify(streakService, times(1)).streaks()
        verify(risingService, times(1)).rising(TrendService.MAX_LIMIT)
        verify(ownerRankService, times(1)).weekly()
    }

    @Test
    fun cacheIsAlsoFilledWhenTheAppStarts() {
        warmer().onStartup()

        verify(trendController, times(1)).trending(30, null, "day", "gained", null, false)
        verify(trendController, times(1)).topics()
    }

    @Test
    fun startupWarmUpCanBeTurnedOff() {
        warmer(onStartup = false).onStartup()

        verifyNoInteractions(trendController, streakService, ownerRankService, risingService)
    }
}
