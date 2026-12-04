package io.github.hiyuuna.trendtaker.github

import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Component
import org.springframework.web.client.HttpClientErrorException
import org.springframework.web.client.RestClient
import java.time.Instant

class GitHubRateLimitException(val resetAt: Instant) :
    RuntimeException("GitHub rate limit exceeded until $resetAt")

@Component
class GitHubClient(
    @Value("\${github.token:}") token: String,
) {
    private val restClient = RestClient.builder()
        .baseUrl("https://api.github.com")
        .defaultHeader("Accept", "application/vnd.github+json")
        .defaultHeader("User-Agent", "trendtaker")
        .also { if (token.isNotBlank()) it.defaultHeader("Authorization", "Bearer $token") }
        .build()

    fun searchRepositories(query: String, perPage: Int = 10, page: Int = 1): SearchResponse {
        return call {
            restClient.get()
                .uri(
                    "/search/repositories?q={q}&sort=stars&order=desc&per_page={perPage}&page={page}",
                    query, perPage, page,
                )
                .retrieve()
                .body(SearchResponse::class.java)
        } ?: throw IllegalStateException("GitHub response body is empty")
    }

    fun getRepository(id: Long): GitHubRepo? {
        return try {
            call {
                restClient.get()
                    .uri("/repositories/{id}", id)
                    .retrieve()
                    .body(GitHubRepo::class.java)
            }
        } catch (e: HttpClientErrorException) {
            if (isUnavailable(e)) null else throw e
        }
    }

    private fun <T> call(request: () -> T): T {
        try {
            return request()
        } catch (e: HttpClientErrorException) {
            val status = e.statusCode.value()
            if (status == 403 || status == 429) {
                val headers = e.responseHeaders
                val retryAfter = headers?.getFirst("retry-after")?.toLongOrNull()
                val reset = headers?.getFirst("x-ratelimit-reset")?.toLongOrNull()
                val remaining = headers?.getFirst("x-ratelimit-remaining")
                if (retryAfter != null) throw GitHubRateLimitException(Instant.now().plusSeconds(retryAfter))
                if (remaining == "0" && reset != null) throw GitHubRateLimitException(Instant.ofEpochSecond(reset))
            }
            throw e
        }
    }

    companion object {
        fun isUnavailable(e: HttpClientErrorException): Boolean {
            val status = e.statusCode.value()
            return status == 404 || status == 451 ||
                (status == 403 && e.responseBodyAsString.contains("Repository access blocked"))
        }
    }
}
