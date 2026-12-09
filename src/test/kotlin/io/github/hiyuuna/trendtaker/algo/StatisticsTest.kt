package io.github.hiyuuna.trendtaker.algo

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

// 기댓값은 같은 식을 파이썬(numpy, scipy)으로 따로 계산해서 맞췄다.
class StatisticsTest {

    @Test
    fun spikeDayIsAnOutlier() {
        val daily = listOf(10.0, 12.0, 11.0, 13.0, 12.0, 100.0)

        assertEquals(listOf(5), Statistics.outlierIndexes(daily))
        assertEquals(59.356, Statistics.modifiedZScores(daily)[5], 1e-9)
    }

    @Test
    fun flatSeriesHasNoOutlier() {
        assertTrue(Statistics.outlierIndexes(listOf(5.0, 5.0, 5.0, 5.0)).isEmpty())
    }

    @Test
    fun ewmaFollowsRecentValues() {
        assertEquals(listOf(1.0, 1.5, 2.25, 3.125), Statistics.ewma(listOf(1.0, 2.0, 3.0, 4.0), 0.5))
    }

    @Test
    fun slopeMatchesLeastSquares() {
        val xs = listOf(0.0, 1.0, 2.0, 3.0, 4.0)

        assertEquals(2.0, Statistics.slope(xs.take(4), listOf(1.0, 3.0, 5.0, 7.0)), 1e-12)
        assertEquals(0.6, Statistics.slope(xs, listOf(2.0, 4.0, 5.0, 4.0, 5.0)), 1e-12)
    }

    @Test
    fun holtContinuesLinearTrend() {
        assertEquals(20.0, Statistics.holtForecast(listOf(10.0, 12.0, 14.0, 16.0, 18.0), 0.5, 0.5, 1), 1e-12)
        assertEquals(23.3985, Statistics.holtForecast(listOf(10.0, 13.0, 13.0, 17.0, 18.0), 0.5, 0.3, 2), 1e-9)
    }

    @Test
    fun percentileRankCountsTiesAsHalf() {
        assertEquals(62.5, Statistics.percentileRank(3.0, listOf(1.0, 2.0, 3.0, 4.0)))
    }
}
