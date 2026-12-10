package io.github.hiyuuna.trendtaker.metrics

import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@SpringBootTest
@Transactional
class MetricsStorageTest {

    @Autowired
    lateinit var recorder: MetricsRecorder

    @Autowired
    lateinit var retention: MetricsRetention

    @Autowired
    lateinit var jdbc: JdbcTemplate

    private val minute = Instant.parse("2099-08-01T10:01:00Z")

    @Test
    fun sameMinuteIsMergedNotDuplicated() {
        recorder.saveRequests(minute, listOf(RouteMinute("trending", 10, 1, 0, 20, 80, 120, 150)))
        recorder.saveRequests(minute, listOf(RouteMinute("trending", 2, 0, 0, 10, 500, 600, 700)))

        val row = jdbc.queryForMap("SELECT requests, errors_4xx, p99_ms, max_ms FROM request_stats WHERE route = 'trending' AND minute = ?", java.sql.Timestamp.from(minute))
        assertEquals(12, (row["requests"] as Number).toInt())
        assertEquals(1, (row["errors_4xx"] as Number).toInt())
        assertEquals(600, (row["p99_ms"] as Number).toInt())
        assertEquals(700, (row["max_ms"] as Number).toInt())
    }

    @Test
    fun systemStatsAreWritten() {
        recorder.saveSystem(minute)

        val row = jdbc.queryForMap("SELECT heap_used_mb, heap_max_mb, threads FROM system_stats WHERE minute = ?", java.sql.Timestamp.from(minute))
        assertTrue((row["heap_used_mb"] as Number).toInt() > 0)
        assertTrue((row["threads"] as Number).toInt() > 0)
    }

    @Test
    fun oldMinutesAreRolledIntoHours() {
        recorder.saveRequests(minute, listOf(RouteMinute("search", 10, 0, 1, 20, 80, 120, 150)))
        recorder.saveRequests(minute.plusSeconds(60), listOf(RouteMinute("search", 5, 1, 0, 30, 90, 200, 250)))

        retention.rollUpAndPrune(minute.plusSeconds(8L * 24 * 3600))

        val hourly = jdbc.queryForMap("SELECT requests, errors_4xx, errors_5xx, p99_ms FROM request_stats_hourly WHERE route = 'search'")
        assertEquals(15, (hourly["requests"] as Number).toInt())
        assertEquals(1, (hourly["errors_4xx"] as Number).toInt())
        assertEquals(1, (hourly["errors_5xx"] as Number).toInt())
        assertEquals(200, (hourly["p99_ms"] as Number).toInt())
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM request_stats WHERE route = 'search'", Int::class.java))
    }
}
