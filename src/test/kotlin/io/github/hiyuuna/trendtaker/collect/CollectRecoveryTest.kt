package io.github.hiyuuna.trendtaker.collect

import io.github.hiyuuna.trendtaker.github.GitHubClient
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.any
import org.mockito.BDDMockito.given
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.test.context.bean.override.mockito.MockitoBean
import java.time.Instant
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/**
 * 실행 기록 저장(첫 DB 쓰기)이 실패해도 running 플래그가 풀려서,
 * 다음 수집이 '이미 실행 중'으로 건너뛰어지지 않는지 본다.
 */
@SpringBootTest
class CollectRecoveryTest {

    @Autowired
    lateinit var collectService: CollectService

    @MockitoBean
    lateinit var collectRunRepository: CollectRunRepository

    @MockitoBean
    lateinit var gitHubClient: GitHubClient

    @MockitoBean
    lateinit var rateLimitWaiter: RateLimitWaiter

    @Test
    fun nextCollectRunsAfterFirstSaveFails() {
        given(collectRunRepository.save(any(CollectRun::class.java))).willThrow(IllegalStateException("db down"))
        val now = Instant.parse("2099-02-01T01:00:00Z")

        val first = assertFailsWith<IllegalStateException> { collectService.collect(now) }
        // 고치기 전에는 두 번째 호출이 예외 없이 null(이미 실행 중)을 돌려줬다.
        val second = assertFailsWith<IllegalStateException> { collectService.collect(now) }

        assertEquals("db down", first.message)
        assertEquals("db down", second.message)
    }
}
