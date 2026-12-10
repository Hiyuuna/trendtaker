package io.github.hiyuuna.trendtaker.collect

import io.github.hiyuuna.trendtaker.github.GitHubRateLimitException
import org.junit.jupiter.api.Test
import org.springframework.http.HttpStatus
import org.springframework.web.client.HttpClientErrorException
import org.springframework.web.client.HttpServerErrorException
import org.springframework.web.client.ResourceAccessException
import java.time.Duration
import java.time.Instant
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class TransientRetryTest {

    private val slept = mutableListOf<Duration>()
    private val delay = Duration.ofSeconds(3)

    private fun <T> run(block: () -> T): T = TransientRetry.once(delay, { slept += it }, { Duration.ZERO }, block)

    @Test
    fun `서버 오류는 기다렸다가 한 번 더 한다`() {
        var calls = 0
        val result = run {
            calls++
            if (calls == 1) throw HttpServerErrorException(HttpStatus.INTERNAL_SERVER_ERROR)
            "ok"
        }
        assertEquals("ok", result)
        assertEquals(2, calls)
        assertEquals(listOf(delay), slept)
    }

    @Test
    fun `시간 초과도 한 번 더 하고, 또 실패하면 그 예외를 낸다`() {
        var calls = 0
        assertFailsWith<ResourceAccessException> {
            run<String> {
                calls++
                throw ResourceAccessException("read timed out")
            }
        }
        assertEquals(2, calls)
    }

    @Test
    fun `4xx와 한도 초과는 다시 하지 않는다`() {
        var calls = 0
        assertFailsWith<HttpClientErrorException> {
            run<String> {
                calls++
                throw HttpClientErrorException(HttpStatus.NOT_FOUND)
            }
        }
        assertFailsWith<GitHubRateLimitException> {
            run<String> {
                calls++
                throw GitHubRateLimitException(Instant.EPOCH)
            }
        }
        assertEquals(2, calls)
        assertEquals(emptyList(), slept)
    }

    @Test
    fun `성공하면 기다리지 않는다`() {
        assertEquals(1, run { 1 })
        assertEquals(emptyList(), slept)
    }

    @Test
    fun `기다리는 시간에 무작위 값을 더한다`() {
        var calls = 0
        TransientRetry.once(delay, { slept += it }, { Duration.ofMillis(250) }) {
            calls++
            if (calls == 1) throw ResourceAccessException("timeout")
        }
        assertEquals(listOf(Duration.ofMillis(3250)), slept)
    }
}
