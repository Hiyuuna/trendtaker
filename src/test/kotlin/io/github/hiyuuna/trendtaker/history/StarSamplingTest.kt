package io.github.hiyuuna.trendtaker.history

import org.junit.jupiter.api.Test
import java.time.Instant
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class StarSamplingTest {

    @Test
    fun smallRepoReadsEveryPage() {
        assertEquals(listOf(1, 2, 3), StarSampling.pagesToSample(totalStars = 250, samples = 20, pageCap = 400))
    }

    @Test
    fun largeRepoSamplesEvenlyFromFirstToLastPage() {
        val pages = StarSampling.pagesToSample(totalStars = 10_000, samples = 5, pageCap = 400)

        assertEquals(listOf(1, 26, 51, 75, 100), pages)
    }

    @Test
    fun samplingStopsAtPageCap() {
        val pages = StarSampling.pagesToSample(totalStars = 100_000, samples = 3, pageCap = 400)

        assertEquals(listOf(1, 201, 400), pages)
        assertTrue(StarSampling.isCapped(100_000, 400))
        assertFalse(StarSampling.isCapped(40_000, 400))
    }

    @Test
    fun noStarsMeansNoRequests() {
        assertEquals(emptyList(), StarSampling.pagesToSample(totalStars = 0, samples = 20, pageCap = 400))
    }

    @Test
    fun pageStartsBecomeDailyCumulativeStars() {
        val points = StarSampling.toDaily(
            listOf(
                PageStart(1, Instant.parse("2024-01-01T10:00:00Z")),
                PageStart(3, Instant.parse("2024-01-05T01:00:00Z")),
                PageStart(2, Instant.parse("2024-01-05T00:30:00Z")),
            ),
        )

        assertEquals(
            listOf(
                EstimatedPoint(LocalDate.parse("2024-01-01"), 1),
                EstimatedPoint(LocalDate.parse("2024-01-05"), 201),
            ),
            points,
        )
    }

    @Test
    fun estimatesNeverGoDown() {
        // 별을 취소한 사람이 많으면 뒤 페이지의 시각이 앞 페이지보다 이를 수 있다.
        val points = StarSampling.toDaily(
            listOf(
                PageStart(1, Instant.parse("2024-01-01T00:00:00Z")),
                PageStart(2, Instant.parse("2024-01-03T00:00:00Z")),
                PageStart(3, Instant.parse("2024-01-02T00:00:00Z")),
            ),
        )

        assertEquals(listOf(1, 201, 201), points.map { it.stars })
    }

    @Test
    fun onlyDaysBeforeFirstCollectionAreKept() {
        val points = listOf(
            EstimatedPoint(LocalDate.parse("2024-01-01"), 1),
            EstimatedPoint(LocalDate.parse("2024-02-01"), 101),
            EstimatedPoint(LocalDate.parse("2024-03-01"), 201),
        )

        assertEquals(points.take(1), StarSampling.beforeObserved(points, LocalDate.parse("2024-02-01")))
        assertEquals(points, StarSampling.beforeObserved(points, null))
    }
}
