package io.github.hiyuuna.trendtaker.metrics

import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import java.time.LocalDate
import kotlin.test.assertEquals

@SpringBootTest
@Transactional
class OpsDigestTest {

    @Autowired
    lateinit var digest: OpsDigest

    @Autowired
    lateinit var recorder: MetricsRecorder

    @Test
    fun messageHasOnlyNumbers() {
        val message = OpsDigest.message(
            DigestNumbers(LocalDate.parse("2099-09-01"), 182, 9, 3, 41, 2, 1, 5000, 5, 480, 0.934, "succeeded"),
        )

        assertEquals(
            "2099-09-01 운영 요약: 방문 탭 182, 최고 동시 접속 9, 새 회원 3(전체 41), API 요청 5000, 5xx 0.10%, " +
                "가장 느린 1분 p99 480ms, 캐시 적중률 93%, 답 안 한 건의 2, 리포 제보 대기 1, 마지막 수집 succeeded",
            message,
        )
    }

    @Test
    fun staticFilesAreLeftOutOfApiNumbers() {
        val minute = Instant.parse("2099-09-02T10:00:00Z")
        recorder.saveRequests(
            minute,
            listOf(RouteMinute("trending", 100, 0, 2, 10, 50, 300, 400), RouteMinute("static", 900, 0, 0, 1, 2, 3, 4)),
        )

        val numbers = digest.numbers(LocalDate.parse("2099-09-02"))

        assertEquals(100, numbers.apiRequests)
        assertEquals(2, numbers.api5xx)
        assertEquals(300, numbers.worstP99Ms)
    }
}
