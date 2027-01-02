package io.github.hiyuuna.trendtaker.trend

import org.junit.jupiter.api.Test
import org.mockito.BDDMockito.given
import org.mockito.Mockito.mock
import org.mockito.Mockito.times
import org.mockito.Mockito.verify
import org.mockito.Mockito.verifyNoInteractions
import java.time.LocalDate

class CacheWarmerTest {

    private val trendController = mock(TrendController::class.java)
    private val streakService = mock(StreakService::class.java)
    private val ownerRankService = mock(OwnerRankService::class.java)
    private val risingService = mock(RisingService::class.java)
    private val trendService = mock(TrendService::class.java)

    private fun warmer(onStartup: Boolean = true) =
        CacheWarmer(trendController, streakService, ownerRankService, risingService, trendService, onStartup)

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

        verifyNoInteractions(trendController, streakService, ownerRankService, risingService, trendService)
    }

    @Test
    fun ranksForRepoPagesAreComputedAheadOfTheFirstVisitor() {
        val day = LocalDate.parse("2099-01-03")
        given(trendService.recentDayPairs(RepoDetailService.RANK_DAYS))
            .willReturn(listOf(day.minusDays(1) to day.minusDays(2), day to day.minusDays(1)))
        given(trendService.periodDays(TrendPeriod.WEEK)).willReturn(day to day.minusDays(7))

        warmer().onCollectFinished()

        verify(trendService, times(1)).topRanks(day, day.minusDays(1))
        verify(trendService, times(1)).topRanks(day.minusDays(1), day.minusDays(2))
        verify(trendService, times(1)).rankTable(day, day.minusDays(7))
    }
}
