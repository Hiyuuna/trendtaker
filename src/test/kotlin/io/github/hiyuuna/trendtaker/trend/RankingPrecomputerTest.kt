package io.github.hiyuuna.trendtaker.trend

import io.github.hiyuuna.trendtaker.collect.CollectFinishedEvent
import org.junit.jupiter.api.Test
import org.mockito.Mockito.doThrow
import org.mockito.Mockito.mock
import org.mockito.Mockito.times
import org.mockito.Mockito.verify
import org.springframework.context.event.EventListener
import org.springframework.core.annotation.Order
import kotlin.test.assertTrue

class RankingPrecomputerTest {

    @Test
    fun storesCandidatesAfterCollection() {
        val trendService = mock(TrendService::class.java)
        RankingPrecomputer(trendService).onCollectFinished()

        verify(trendService, times(1)).precompute()
    }

    @Test
    fun failureDoesNotStopOtherListeners() {
        val trendService = mock(TrendService::class.java)
        doThrow(IllegalStateException("db down")).`when`(trendService).precompute()

        RankingPrecomputer(trendService).onCollectFinished()
    }

    @Test
    fun runsBeforeTheCacheWarmer() {
        val store = RankingPrecomputer::class.java.getMethod("onCollectFinished")
        val warm = CacheWarmer::class.java.getMethod("onCollectFinished")

        assertTrue(store.getAnnotation(EventListener::class.java).value.any { it == CollectFinishedEvent::class })
        assertTrue(store.getAnnotation(Order::class.java).value < warm.getAnnotation(Order::class.java).value)
    }
}
