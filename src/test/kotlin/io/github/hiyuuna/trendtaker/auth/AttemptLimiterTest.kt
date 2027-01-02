package io.github.hiyuuna.trendtaker.auth

import org.junit.jupiter.api.Test
import java.time.Duration
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AttemptLimiterTest {

    @Test
    fun attemptsSentTogetherStillStopAtTheLimit() {
        val limiter = AttemptLimiter(limit = 5, window = Duration.ofMinutes(1))
        val pool = Executors.newFixedThreadPool(40)
        val passed = try {
            pool.invokeAll(List(40) { Callable { limiter.tryTake("victim") } }).count { it.get() }
        } finally {
            pool.shutdownNow()
        }

        assertEquals(5, passed)
        assertTrue(limiter.isBlocked("victim"))
    }

    @Test
    fun givenBackAttemptCanBeUsedAgain() {
        val limiter = AttemptLimiter(limit = 1, window = Duration.ofMinutes(1))

        repeat(3) {
            assertTrue(limiter.tryTake("a"))
            limiter.giveBack("a")
        }
        // 쓴 것보다 많이 돌려줘도 제한이 늘어나지 않는다.
        limiter.giveBack("a")
        assertTrue(limiter.tryTake("a"))
        assertFalse(limiter.tryTake("a"))
    }
}
