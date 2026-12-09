package io.github.hiyuuna.trendtaker.github

import com.sun.net.httpserver.HttpServer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import java.net.InetSocketAddress
import java.time.Duration
import java.time.Instant
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** 실제 HTTP 응답(상태 코드, 헤더)에 따라 GitHubClient가 한도 초과, 삭제된 리포를 제대로 구분하는지 본다. */
class GitHubClientHttpTest {

    private val server: HttpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply { start() }

    @AfterEach
    fun stop() = server.stop(0)

    private fun respond(status: Int, body: String, vararg headers: Pair<String, String>) {
        server.createContext("/") { exchange ->
            headers.forEach { (name, value) -> exchange.responseHeaders.add(name, value) }
            exchange.responseHeaders.add("Content-Type", "application/json")
            val bytes = body.toByteArray()
            exchange.sendResponseHeaders(status, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
    }

    private fun client() = GitHubClient(token = "", baseUrl = "http://127.0.0.1:${server.address.port}")

    @Test
    fun exhaustedRateLimitThrowsWithResetTime() {
        respond(403, """{"message":"API rate limit exceeded"}""", "x-ratelimit-remaining" to "0", "x-ratelimit-reset" to "4102444800")

        val e = assertFailsWith<GitHubRateLimitException> { client().getRepository(1L) }

        assertEquals(Instant.ofEpochSecond(4102444800), e.resetAt)
    }

    @Test
    fun retryAfterHeaderIsUsedForSecondaryLimit() {
        respond(429, """{"message":"You have exceeded a secondary rate limit"}""", "retry-after" to "60")

        val before = Instant.now()
        val e = assertFailsWith<GitHubRateLimitException> { client().getRepository(1L) }

        val wait = Duration.between(before, e.resetAt)
        assertTrue(wait >= Duration.ofSeconds(59) && wait <= Duration.ofSeconds(70), "wait was $wait")
    }

    @Test
    fun deletedRepositoryReturnsNull() {
        respond(404, """{"message":"Not Found"}""")

        assertNull(client().getRepository(1L))
    }
}
