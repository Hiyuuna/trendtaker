package io.github.hiyuuna.trendtaker.metrics

import io.github.hiyuuna.trendtaker.alert.SlackNotifier
import io.github.hiyuuna.trendtaker.collect.CollectRunRepository
import org.slf4j.LoggerFactory
import org.springframework.cache.CacheManager
import org.springframework.cache.caffeine.CaffeineCache
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component
import java.sql.Date
import java.sql.Timestamp
import java.time.LocalDate
import java.time.ZoneOffset

data class DigestNumbers(
    val day: LocalDate,
    val visitors: Int?,
    val peakOnline: Int?,
    val newMembers: Int,
    val members: Int,
    val unanswered: Int,
    val pendingRequests: Int,
    val apiRequests: Long,
    val api5xx: Long,
    val worstP99Ms: Int?,
    val cacheHitRate: Double?,
    val lastCollect: String?,
)

/**
 * 매일 아침(한국 시간 8시 3분) Slack 기록 채널로 어제 운영 숫자를 보낸다. 숫자만 보내고 개인 정보나 글 내용은 보내지 않는다.
 * Metabase를 열지 않아도 하루 상태를 한 줄로 볼 수 있게 하려는 것이다.
 */
@Component
class OpsDigest(
    private val jdbc: JdbcTemplate,
    private val cacheManager: CacheManager,
    private val collectRunRepository: CollectRunRepository,
    private val slackNotifier: SlackNotifier,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    @Scheduled(cron = "0 3 23 * * *", zone = "UTC")
    fun send() {
        try {
            slackNotifier.send(message(numbers(LocalDate.now(ZoneOffset.UTC).minusDays(1))))
        } catch (e: Exception) {
            log.warn("ops digest failed: {}", e.message)
        }
    }

    fun numbers(day: LocalDate): DigestNumbers {
        val from = Timestamp.valueOf(day.atStartOfDay())
        val to = Timestamp.valueOf(day.plusDays(1).atStartOfDay())
        val visits = jdbc.queryForList("SELECT visitors, peak_online FROM daily_visitors WHERE day = ?", Date.valueOf(day)).firstOrNull()
        val api = jdbc.queryForMap(
            """
            SELECT COALESCE(SUM(requests), 0) AS requests, COALESCE(SUM(errors_5xx), 0) AS errors, MAX(p99_ms) AS p99
            FROM request_stats WHERE minute >= ? AND minute < ? AND route <> 'static'
            """.trimIndent(),
            from, to,
        )
        return DigestNumbers(
            day = day,
            visitors = (visits?.get("visitors") as Number?)?.toInt(),
            peakOnline = (visits?.get("peak_online") as Number?)?.toInt(),
            newMembers = count("SELECT COUNT(*) FROM users WHERE created_at >= ? AND created_at < ?", from, to),
            members = count("SELECT COUNT(*) FROM users"),
            unanswered = count("SELECT COUNT(*) FROM feedback WHERE answer IS NULL AND hidden = FALSE"),
            pendingRequests = count("SELECT COUNT(*) FROM repo_requests WHERE status = 'pending'"),
            apiRequests = (api["requests"] as Number).toLong(),
            api5xx = (api["errors"] as Number).toLong(),
            worstP99Ms = (api["p99"] as Number?)?.toInt(),
            cacheHitRate = cacheHitRate(),
            lastCollect = collectRunRepository.findTopByOrderByStartedAtDesc()?.status?.name?.lowercase(),
        )
    }

    private fun count(sql: String, vararg args: Any): Int = jdbc.queryForObject(sql, Int::class.java, *args) ?: 0

    /** 서버를 켠 뒤부터 모든 메모리 캐시를 합친 적중률. */
    private fun cacheHitRate(): Double? {
        var hits = 0L
        var requests = 0L
        cacheManager.cacheNames.forEach { name ->
            (cacheManager.getCache(name) as? CaffeineCache)?.nativeCache?.stats()?.let {
                hits += it.hitCount()
                requests += it.requestCount()
            }
        }
        return if (requests == 0L) null else hits.toDouble() / requests
    }

    companion object {
        fun message(n: DigestNumbers): String {
            val parts = listOfNotNull(
                n.visitors?.let { "방문 탭 $it" },
                n.peakOnline?.let { "최고 동시 접속 $it" },
                "새 회원 ${n.newMembers}(전체 ${n.members})",
                "API 요청 ${n.apiRequests}",
                if (n.apiRequests > 0) "5xx ${"%.2f".format(100.0 * n.api5xx / n.apiRequests)}%" else null,
                n.worstP99Ms?.let { "가장 느린 1분 p99 ${it}ms" },
                n.cacheHitRate?.let { "캐시 적중률 ${Math.round(it * 100)}%" },
                "답 안 한 건의 ${n.unanswered}",
                "리포 제보 대기 ${n.pendingRequests}",
                n.lastCollect?.let { "마지막 수집 $it" },
            )
            return "${n.day} 운영 요약: " + parts.joinToString(", ")
        }
    }
}
