package io.github.hiyuuna.trendtaker.algo

import org.junit.jupiter.api.Test
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SignalsTest {

    @Test
    fun cusumFindsWhenRiseStarted() {
        val daily = listOf(1.0, 1.0, 1.0, 1.0, 5.0, 5.0, 5.0)

        assertEquals(Signals.ChangePoint(startedAt = 4, detectedAt = 5), Signals.cusum(daily, baseline = 4, drift = 0.5, threshold = 4.0))
    }

    @Test
    fun cusumIgnoresSmallNoise() {
        assertNull(Signals.cusum(listOf(10.0, 11.0, 9.0, 10.0, 11.0, 10.0, 9.0), baseline = 3, drift = 1.0, threshold = 5.0))
    }

    @Test
    fun collectOrderPrefersBigGainsThenStaleRepos() {
        val targets = listOf(
            CollectPriority.Target(1, 10, LocalDate.parse("2026-12-07")),
            CollectPriority.Target(2, 500, LocalDate.parse("2026-12-07")),
            CollectPriority.Target(3, 10, LocalDate.parse("2026-12-01")),
            CollectPriority.Target(4, 10, null),
        )

        assertEquals(listOf(2L, 4L, 3L), CollectPriority.order(targets, budget = 3))
    }
}
