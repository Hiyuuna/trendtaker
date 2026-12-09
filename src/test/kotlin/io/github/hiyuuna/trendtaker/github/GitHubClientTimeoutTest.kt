package io.github.hiyuuna.trendtaker.github

import org.junit.jupiter.api.Test
import org.springframework.web.client.ResourceAccessException
import java.net.ServerSocket
import java.net.Socket
import kotlin.concurrent.thread
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class GitHubClientTimeoutTest {

    @Test
    fun hangingGitHubResponseEndsWithTimeout() {
        ServerSocket(0).use { server ->
            val accepted = mutableListOf<Socket>()
            // 연결은 받지만 응답을 보내지 않는 서버
            thread(isDaemon = true) {
                runCatching { while (true) accepted.add(server.accept()) }
            }
            val client = GitHubClient(
                token = "",
                baseUrl = "http://127.0.0.1:${server.localPort}",
                readTimeoutMs = 300,
            )

            val started = System.nanoTime()
            assertFailsWith<ResourceAccessException> { client.getRepository(1L) }
            val elapsedMs = (System.nanoTime() - started) / 1_000_000

            assertTrue(elapsedMs < 5_000, "timed out after $elapsedMs ms")
            accepted.forEach { it.close() }
        }
    }
}
