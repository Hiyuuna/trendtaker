package io.github.hiyuuna.trendtaker.metrics

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RequestMetricsTest {

    @Test
    fun percentilesUseNearestRank() {
        val sorted = IntArray(100) { it + 1 }

        assertEquals(50, RequestMetrics.percentile(sorted, 50.0))
        assertEquals(95, RequestMetrics.percentile(sorted, 95.0))
        assertEquals(99, RequestMetrics.percentile(sorted, 99.0))
        assertEquals(0, RequestMetrics.percentile(IntArray(0), 99.0))
        assertEquals(7, RequestMetrics.percentile(intArrayOf(7), 99.0))
    }

    @Test
    fun requestsAreSummedPerRouteAndDrainStartsOver() {
        val metrics = RequestMetrics()
        repeat(98) { metrics.record("trending", 10, 200) }
        metrics.record("trending", 900, 500)
        metrics.record("trending", 20, 404)
        metrics.record("search", 30, 200)

        val rows = metrics.drain().associateBy { it.route }

        val trending = rows.getValue("trending")
        assertEquals(100, trending.requests)
        assertEquals(1, trending.errors4xx)
        assertEquals(1, trending.errors5xx)
        assertEquals(10, trending.p50)
        assertEquals(20, trending.p99)
        assertEquals(900, trending.max)
        assertEquals(1, rows.getValue("search").requests)
        assertTrue(metrics.drain().isEmpty())
    }

    @Test
    fun samplesStayBoundedButEveryRequestIsCounted() {
        val metrics = RequestMetrics()
        repeat(RequestMetrics.MAX_SAMPLES * 3) { metrics.record("trending", 5, 200) }

        val row = metrics.drain().single()

        assertEquals(RequestMetrics.MAX_SAMPLES * 3, row.requests)
        assertEquals(5, row.p99)
    }

    @Test
    fun pathsAreGroupedIntoAFixedSetOfRoutes() {
        assertEquals("trending", RequestMetrics.route("GET", "/trending"))
        assertEquals("trending_rising", RequestMetrics.route("GET", "/trending/rising"))
        assertEquals("repo_detail", RequestMetrics.route("GET", "/repos/octo/app"))
        assertEquals("repo_insights", RequestMetrics.route("GET", "/repos/octo/app/insights"))
        assertEquals("status", RequestMetrics.route("GET", "/status/caches"))
        assertEquals("static", RequestMetrics.route("GET", "/assets/index-abc.js"))
        assertEquals("other", RequestMetrics.route("POST", "/whatever"))
    }
}
