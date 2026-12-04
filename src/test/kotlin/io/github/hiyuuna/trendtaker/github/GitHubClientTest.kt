package io.github.hiyuuna.trendtaker.github

import org.junit.jupiter.api.Test
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.web.client.HttpClientErrorException
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GitHubClientTest {

    private fun error(status: HttpStatus, body: String) =
        HttpClientErrorException.create(status, status.reasonPhrase, HttpHeaders(), body.toByteArray(), Charsets.UTF_8)

    @Test
    fun deletedRepoIsUnavailable() {
        assertTrue(GitHubClient.isUnavailable(error(HttpStatus.NOT_FOUND, """{"message":"Not Found"}""")))
    }

    @Test
    fun legallyBlockedRepoIsUnavailable() {
        assertTrue(GitHubClient.isUnavailable(error(HttpStatus.UNAVAILABLE_FOR_LEGAL_REASONS, """{"message":"Repository access blocked"}""")))
    }

    @Test
    fun tosBlockedRepoIsUnavailable() {
        assertTrue(GitHubClient.isUnavailable(error(HttpStatus.FORBIDDEN, """{"message":"Repository access blocked","block":{"reason":"tos"}}""")))
    }

    @Test
    fun otherForbiddenIsNotUnavailable() {
        assertFalse(GitHubClient.isUnavailable(error(HttpStatus.FORBIDDEN, """{"message":"Resource not accessible"}""")))
    }

    @Test
    fun otherClientErrorIsNotUnavailable() {
        assertFalse(GitHubClient.isUnavailable(error(HttpStatus.UNAUTHORIZED, """{"message":"Bad credentials"}""")))
    }
}
