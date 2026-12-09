package io.github.hiyuuna.trendtaker.metrics

import com.zaxxer.hikari.HikariDataSource
import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.ObjectProvider
import org.springframework.core.Ordered
import org.springframework.core.annotation.Order
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component
import org.springframework.web.filter.OncePerRequestFilter
import java.io.File
import java.lang.management.ManagementFactory
import java.sql.Timestamp
import java.time.Instant
import java.time.temporal.ChronoUnit
import javax.sql.DataSource

/**
 * 모든 요청의 걸린 시간과 상태 코드를 센다. 가장 먼저 돌아서 다른 필터(ETag 등)에 걸린 시간까지 포함한다.
 * 컨트롤러만 띄우는 테스트(@WebMvcTest)에는 기록기가 없어서, 있을 때만 기록하도록 ObjectProvider로 받는다.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
class RequestMetricsFilter(private val recorder: ObjectProvider<MetricsRecorder>) : OncePerRequestFilter() {
    override fun doFilterInternal(request: HttpServletRequest, response: HttpServletResponse, chain: FilterChain) {
        val start = System.nanoTime()
        var failed = false
        try {
            chain.doFilter(request, response)
        } catch (e: Exception) {
            failed = true
            throw e
        } finally {
            val ms = ((System.nanoTime() - start) / 1_000_000).toInt()
            val status = if (failed) 500 else response.status
            recorder.ifAvailable?.requests?.record(RequestMetrics.route(request.method, request.requestURI), ms, status)
        }
    }
}

/**
 * 1분마다 요청 지표와 서버 자원을 MySQL에 저장한다. Metabase에서 초당 요청, 오류율, p95와 p99, JVM 힙, DB 연결 풀을 본다.
 * 저장이 실패해도 서비스에는 영향이 없게 로그만 남긴다.
 */
@Component
class MetricsRecorder(private val jdbc: JdbcTemplate, private val dataSource: DataSource) {
    private val log = LoggerFactory.getLogger(javaClass)
    val requests = RequestMetrics()
    private var lastGcMs = totalGcMs()

    @Scheduled(cron = "0 * * * * *", zone = "UTC")
    fun flush() {
        // 방금 끝난 1분에 기록한다.
        val minute = Instant.now().truncatedTo(ChronoUnit.MINUTES).minus(1, ChronoUnit.MINUTES)
        try {
            saveRequests(minute, requests.drain())
            saveSystem(minute)
        } catch (e: Exception) {
            log.warn("saving metrics failed: {}", e.message)
        }
    }

    fun saveRequests(minute: Instant, rows: List<RouteMinute>) {
        if (rows.isEmpty()) return
        jdbc.batchUpdate(
            """
            INSERT INTO request_stats (minute, route, requests, errors_4xx, errors_5xx, p50_ms, p95_ms, p99_ms, max_ms)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
            ON DUPLICATE KEY UPDATE requests = requests + VALUES(requests), errors_4xx = errors_4xx + VALUES(errors_4xx),
                errors_5xx = errors_5xx + VALUES(errors_5xx), p50_ms = GREATEST(p50_ms, VALUES(p50_ms)),
                p95_ms = GREATEST(p95_ms, VALUES(p95_ms)), p99_ms = GREATEST(p99_ms, VALUES(p99_ms)), max_ms = GREATEST(max_ms, VALUES(max_ms))
            """.trimIndent(),
            rows.map { arrayOf<Any>(Timestamp.from(minute), it.route, it.requests, it.errors4xx, it.errors5xx, it.p50, it.p95, it.p99, it.max) },
        )
    }

    fun saveSystem(minute: Instant) {
        val memory = ManagementFactory.getMemoryMXBean().heapMemoryUsage
        val os = ManagementFactory.getOperatingSystemMXBean()
        val gc = totalGcMs()
        val gcDelta = (gc - lastGcMs).coerceAtLeast(0)
        lastGcMs = gc
        // 프로세스 CPU 사용률은 HotSpot 계열 JVM에서만 읽힌다. 못 읽으면 NULL.
        val cpu = (os as? com.sun.management.OperatingSystemMXBean)?.processCpuLoad?.takeIf { it >= 0 }?.let { it * 100 }
        val load = os.systemLoadAverage.takeIf { it >= 0 }
        val pool = (dataSource as? HikariDataSource)?.hikariPoolMXBean
        val maxPool = (dataSource as? HikariDataSource)?.maximumPoolSize
        jdbc.update(
            """
            INSERT INTO system_stats (minute, heap_used_mb, heap_max_mb, gc_ms, process_cpu, system_load, disk_free_mb, threads,
                db_active, db_idle, db_max, db_waiting)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            ON DUPLICATE KEY UPDATE heap_used_mb = VALUES(heap_used_mb)
            """.trimIndent(),
            Timestamp.from(minute),
            (memory.used / MB).toInt(),
            (memory.max.takeIf { it > 0 } ?: memory.committed).let { (it / MB).toInt() },
            gcDelta.toInt(),
            cpu,
            load,
            File("/").usableSpace / MB,
            ManagementFactory.getThreadMXBean().threadCount,
            pool?.activeConnections,
            pool?.idleConnections,
            maxPool,
            pool?.threadsAwaitingConnection,
        )
    }

    private fun totalGcMs(): Long =
        ManagementFactory.getGarbageCollectorMXBeans().sumOf { it.collectionTime.coerceAtLeast(0) }

    companion object {
        private const val MB = 1024L * 1024L
    }
}

/** 지표 표가 끝없이 커지지 않게 매일 정리한다. 1분 요청 기록은 7일 뒤 1시간으로 합치고, 나머지는 기간이 지나면 지운다. */
@Component
class MetricsRetention(private val jdbc: JdbcTemplate) {
    private val log = LoggerFactory.getLogger(javaClass)

    @Scheduled(cron = "0 30 0 * * *", zone = "UTC")
    fun run() {
        try {
            rollUpAndPrune(Instant.now())
        } catch (e: Exception) {
            log.warn("metrics retention failed: {}", e.message)
        }
    }

    fun rollUpAndPrune(now: Instant) {
        val minuteCutoff = Timestamp.from(now.truncatedTo(ChronoUnit.HOURS).minus(MINUTE_DAYS, ChronoUnit.DAYS))
        jdbc.update(
            """
            INSERT INTO request_stats_hourly (hour, route, requests, errors_4xx, errors_5xx, p95_ms, p99_ms, max_ms)
            SELECT DATE_FORMAT(minute, '%Y-%m-%d %H:00:00'), route, SUM(requests), SUM(errors_4xx), SUM(errors_5xx),
                   MAX(p95_ms), MAX(p99_ms), MAX(max_ms)
            FROM request_stats WHERE minute < ?
            GROUP BY DATE_FORMAT(minute, '%Y-%m-%d %H:00:00'), route
            ON DUPLICATE KEY UPDATE requests = requests + VALUES(requests), errors_4xx = errors_4xx + VALUES(errors_4xx),
                errors_5xx = errors_5xx + VALUES(errors_5xx), p95_ms = GREATEST(p95_ms, VALUES(p95_ms)),
                p99_ms = GREATEST(p99_ms, VALUES(p99_ms)), max_ms = GREATEST(max_ms, VALUES(max_ms))
            """.trimIndent(),
            minuteCutoff,
        )
        jdbc.update("DELETE FROM request_stats WHERE minute < ?", minuteCutoff)
        jdbc.update("DELETE FROM request_stats_hourly WHERE hour < ?", Timestamp.from(now.minus(HOURLY_DAYS, ChronoUnit.DAYS)))
        jdbc.update("DELETE FROM system_stats WHERE minute < ?", Timestamp.from(now.minus(SYSTEM_DAYS, ChronoUnit.DAYS)))
    }

    companion object {
        const val MINUTE_DAYS = 7L
        const val HOURLY_DAYS = 90L
        const val SYSTEM_DAYS = 30L
    }
}
