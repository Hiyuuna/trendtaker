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
    fun repositoryMetadataIsRead() {
        respond(
            200,
            """
            {"id":1,"full_name":"octo/app","description":null,"language":"Kotlin","stargazers_count":10,
             "forks_count":2,"open_issues_count":1,"created_at":"2020-01-01T00:00:00Z","pushed_at":null,
             "html_url":"https://github.com/octo/app","topics":[],"fork":false,"archived":false,
             "size":512,"license":{"key":"apache-2.0","spdx_id":"Apache-2.0"},"owner":{"login":"octo","type":"User"},
             "homepage":"https://octo.dev","default_branch":"trunk","has_discussions":false}
            """.trimIndent(),
        )

        val repo = client().getRepository(1L)

        assertEquals(512, repo?.size)
        assertEquals("Apache-2.0", repo?.license?.spdxId)
        assertEquals("User", repo?.owner?.type)
        assertEquals("https://octo.dev", repo?.homepage)
        assertEquals("trunk", repo?.defaultBranch)
        assertEquals(false, repo?.hasDiscussions)
    }

    @Test
    fun repositoryWithoutLicenseIsRead() {
        respond(
            200,
            """
            {"id":1,"full_name":"octo/app","description":null,"language":null,"stargazers_count":10,
             "forks_count":2,"open_issues_count":1,"created_at":"2020-01-01T00:00:00Z","pushed_at":null,
             "html_url":"https://github.com/octo/app","topics":[],"fork":false,"archived":false,"license":null}
            """.trimIndent(),
        )

        val repo = client().getRepository(1L)

        assertNull(repo?.license)
        assertNull(repo?.size)
    }

    @Test
    fun deletedRepositoryReturnsNull() {
        respond(404, """{"message":"Not Found"}""")

        assertNull(client().getRepository(1L))
    }

    @Test
    fun unchangedRepositoryIsReusedOnNotModified() {
        val seen = mutableListOf<String?>()
        val body = """{"id":1,"full_name":"a/b","description":null,"language":"Kotlin","stargazers_count":10,
            |"forks_count":0,"open_issues_count":0,"created_at":"2026-01-01T00:00:00Z","pushed_at":null,
            |"html_url":"https://github.com/a/b","fork":false,"archived":false}""".trimMargin()
        server.createContext("/") { exchange ->
            val tag = exchange.requestHeaders.getFirst("If-None-Match")
            seen += tag
            if (tag == "\"v1\"") {
                exchange.sendResponseHeaders(304, -1)
                exchange.close()
            } else {
                val bytes = body.toByteArray()
                exchange.responseHeaders.add("Content-Type", "application/json")
                exchange.responseHeaders.add("ETag", "\"v1\"")
                exchange.sendResponseHeaders(200, bytes.size.toLong())
                exchange.responseBody.use { it.write(bytes) }
            }
        }
        val client = client()

        val first = client.getRepository(1L)
        val second = client.getRepository(1L)

        assertEquals(listOf(null, "\"v1\""), seen)
        assertEquals(10, second?.stargazersCount)
        assertEquals(first, second)
    }

    @Test
    fun requestsAndNotModifiedAreCounted() {
        val body = """{"id":1,"full_name":"a/b","description":null,"language":"Kotlin","stargazers_count":10,
            |"forks_count":0,"open_issues_count":0,"created_at":"2026-01-01T00:00:00Z","pushed_at":null,
            |"html_url":"https://github.com/a/b","fork":false,"archived":false}""".trimMargin()
        server.createContext("/") { exchange ->
            if (exchange.requestHeaders.getFirst("If-None-Match") == "\"v1\"") {
                exchange.sendResponseHeaders(304, -1)
                exchange.close()
            } else {
                val bytes = body.toByteArray()
                exchange.responseHeaders.add("Content-Type", "application/json")
                exchange.responseHeaders.add("ETag", "\"v1\"")
                exchange.sendResponseHeaders(200, bytes.size.toLong())
                exchange.responseBody.use { it.write(bytes) }
            }
        }
        val client = client()

        client.getRepository(1L)
        client.getRepository(1L)
        client.getRepository(1L)

        assertEquals(3L, client.requestCount())
        assertEquals(2L, client.notModifiedCount())
    }

    @Test
    fun firstStarredAtReadsTheFirstStargazerOfThePage() {
        respond(
            200,
            """[{"starred_at":"2024-03-01T12:00:00Z","user":{"login":"a"}},{"starred_at":"2024-03-02T00:00:00Z","user":{"login":"b"}}]""",
        )

        assertEquals(Instant.parse("2024-03-01T12:00:00Z"), client().firstStarredAt("octo/app", 2))
    }

    @Test
    fun firstStarredAtIsNullBeyondThePaginationLimit() {
        respond(422, """{"message":"In order to keep the API fast for everyone, pagination is limited for this resource."}""")

        assertNull(client().firstStarredAt("octo/app", 401))
    }

    @Test
    fun firstStarredAtIsNullForAnEmptyPage() {
        respond(200, "[]")

        assertNull(client().firstStarredAt("octo/app", 1))
    }
}
