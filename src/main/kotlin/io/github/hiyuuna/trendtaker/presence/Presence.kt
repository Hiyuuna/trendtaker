package io.github.hiyuuna.trendtaker.presence

import io.github.hiyuuna.trendtaker.auth.AttemptLimiter
import io.github.hiyuuna.trendtaker.auth.AuthController
import io.github.hiyuuna.trendtaker.auth.AuthService
import io.github.hiyuuna.trendtaker.auth.ClientIp
import jakarta.servlet.http.HttpServletRequest
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.http.CacheControl
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.core.RowMapper
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Service
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RestController
import java.sql.Date
import java.time.Duration
import java.time.LocalDate

data class Beat(val id: String = "")

data class PresenceResponse(val online: Int?, val shown: Boolean, val members: Int? = null)

@Service
class PresenceService(
    private val jdbc: JdbcTemplate,
    @Value("\${presence.public-min:5}") private val publicMin: Int = 5,
) {
    private val log = LoggerFactory.getLogger(javaClass)
    val tracker = PresenceTracker()

    // 한 IP에서 번호를 마구 만들어 숫자를 부풀리지 못하게 1분에 30번까지만 받는다(탭 30개 정도).
    private val beatsPerIp = AttemptLimiter(limit = 30, window = Duration.ofMinutes(1))

    /** 적을 때는 숫자를 내보내지 않는다. 화면이 "지금 1명"으로 조용해 보이지 않게 하려는 것이다. */
    fun beat(id: String, ip: String, memberId: Long? = null): PresenceResponse? {
        if (!PresenceTracker.isValidId(id)) return null
        if (beatsPerIp.isBlocked(ip)) return response(tracker.onlineNow())
        beatsPerIp.record(ip)
        val (online, finished) = tracker.beat(id, memberId)
        finished?.let(::save)
        return response(online)
    }

    /** 전체가 적으면 아무 숫자도 내보내지 않는다. 회원 수는 한 명 이상일 때만 붙인다. */
    private fun response(online: Int): PresenceResponse {
        if (online < publicMin) return PresenceResponse(null, false)
        val members = tracker.membersNow().takeIf { it > 0 }
        return PresenceResponse(online, true, members)
    }

    /** 서버를 다시 켜도 그날 숫자가 줄지 않게, 저장할 때는 더 큰 값을 남긴다. */
    fun save(count: DayCount) {
        jdbc.update(
            """
            INSERT INTO daily_visitors (day, visitors, peak_online) VALUES (?, ?, ?)
            ON DUPLICATE KEY UPDATE visitors = GREATEST(visitors, VALUES(visitors)),
                                    peak_online = GREATEST(peak_online, VALUES(peak_online))
            """.trimIndent(),
            Date.valueOf(count.day), count.visitors, count.peakOnline,
        )
    }

    @Scheduled(fixedDelay = 10 * 60 * 1000L, initialDelay = 10 * 60 * 1000L)
    fun flush() {
        try {
            tracker.snapshot().filter { it.visitors > 0 }.forEach(::save)
        } catch (e: Exception) {
            log.warn("saving visitor counts failed: {}", e.message)
        }
    }

    fun recent(days: Int): List<DayCount> =
        jdbc.query(
            "SELECT day, visitors, peak_online FROM daily_visitors WHERE day >= ? ORDER BY day DESC",
            RowMapper { rs, _ -> DayCount(rs.getDate("day").toLocalDate(), rs.getInt("visitors"), rs.getInt("peak_online")) },
            Date.valueOf(LocalDate.now(java.time.ZoneOffset.UTC).minusDays(days.toLong())),
        )
}

@RestController
class PresenceController(private val presenceService: PresenceService, private val authService: AuthService) {

    @PostMapping("/presence")
    fun beat(@RequestBody body: Beat, request: HttpServletRequest): ResponseEntity<PresenceResponse> {
        // 로그인 쿠키가 있으면 회원으로 센다. 누가 보고 있는지는 저장하지도 내보내지도 않는다.
        val token = request.cookies?.firstOrNull { it.name == AuthController.COOKIE }?.value?.takeIf { it.isNotBlank() }
        val memberId = token?.let { authService.accountOf(it)?.id }
        val response = presenceService.beat(body.id, ClientIp.of(request), memberId)
            ?: return ResponseEntity.status(HttpStatus.BAD_REQUEST).cacheControl(CacheControl.noStore()).build()
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(response)
    }

    /** 운영자가 보는 최근 30일 방문 규모. 숫자뿐이라 공개해도 개인정보는 없다. */
    @GetMapping("/status/visitors")
    fun visitors(): ResponseEntity<List<DayCount>> =
        ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(presenceService.recent(30))
}
