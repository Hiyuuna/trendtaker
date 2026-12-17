package io.github.hiyuuna.trendtaker.github

import com.github.benmanes.caffeine.cache.Cache
import com.github.benmanes.caffeine.cache.Caffeine
import org.springframework.beans.factory.annotation.Value
import org.springframework.http.client.SimpleClientHttpRequestFactory
import org.springframework.stereotype.Component
import org.springframework.web.client.HttpClientErrorException
import org.springframework.web.client.RestClient
import tools.jackson.databind.PropertyNamingStrategies
import tools.jackson.databind.annotation.JsonNaming
import java.time.Duration
import java.time.Instant
import java.util.concurrent.atomic.AtomicLong

class GitHubRateLimitException(val resetAt: Instant) :
    RuntimeException("GitHub rate limit exceeded until $resetAt")

@Component
class GitHubClient(
    @Value("\${github.token:}") private val token: String,
    @Value("\${github.api-url:https://api.github.com}") baseUrl: String = "https://api.github.com",
    @Value("\${github.read-timeout-ms:30000}") readTimeoutMs: Long = 30_000,
    @Value("\${github.etag-cache-size:10000}") etagCacheSize: Int = 10_000,
) {
    private val log = org.slf4j.LoggerFactory.getLogger(javaClass)

    // 서버가 켜진 뒤 GitHub에 보낸 요청 수와 그중 304로 끝난 수. 수집 전후 값의 차이로 수집 한 번의 요청 수를 잰다.
    private val requests = AtomicLong()
    private val notModified = AtomicLong()

    fun requestCount(): Long = requests.get()

    fun notModifiedCount(): Long = notModified.get()

    // 기본 클라이언트는 읽기 시간 제한이 없어서, GitHub 응답이 멈추면 수집이 끝나지 않고
    // running 플래그도 풀리지 않는다. 시간을 넘기면 예외로 끝나 실패 한 건으로 기록된다.
    private val restClient = RestClient.builder()
        .requestFactory(
            SimpleClientHttpRequestFactory().apply {
                setConnectTimeout(CONNECT_TIMEOUT)
                setReadTimeout(Duration.ofMillis(readTimeoutMs))
            },
        )
        .baseUrl(baseUrl)
        .defaultHeader("Accept", "application/vnd.github+json")
        .defaultHeader("User-Agent", "trendtaker")
        .also { if (token.isNotBlank()) it.defaultHeader("Authorization", "Bearer $token") }
        .build()

    init {
        // 토큰이 없으면 시간당 60번만 요청할 수 있어서, 수집이 시작하자마자 한도에 걸린다. 설정 실수를 시작할 때 알린다.
        if (token.isBlank()) log.warn("github.token is empty: GitHub allows only 60 requests per hour without a token")
    }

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

    // 리포 정보는 하루 한 번 다시 받는데, 바뀌지 않은 리포가 많다. 지난번 ETag를 If-None-Match로 보내서
    // 304가 오면 저장해 둔 값을 그대로 쓴다. GitHub는 토큰을 붙인 요청의 304를 시간당 한도에서 빼 준다.
    // 수집은 매일 같은 순서로 전체를 한 바퀴 돈다. LRU는 리포 수가 크기를 넘는 순간 다음 날 차례가 오기 전에
    // 모두 밀려나 적중이 0이 되므로, 빈도를 보고 넣을지 정하는 Caffeine(W-TinyLFU)을 쓴다.
    // 이틀 동안 안 쓴 항목(건너뛴 리포, 사라진 리포)은 비운다.
    private val etags: Cache<Long, Tagged> = Caffeine.newBuilder()
        .maximumSize(etagCacheSize.toLong())
        .expireAfterAccess(Duration.ofDays(2))
        .build()

    private data class Tagged(val etag: String, val repo: GitHubRepo)

    fun getRepository(id: Long): GitHubRepo? {
        val cached = etags.getIfPresent(id)
        return try {
            call {
                val response = restClient.get()
                    .uri("/repositories/{id}", id)
                    .also { spec -> cached?.let { spec.header("If-None-Match", it.etag) } }
                    .retrieve()
                    .toEntity(GitHubRepo::class.java)
                if (response.statusCode.value() == NOT_MODIFIED && cached != null) {
                    notModified.incrementAndGet()
                    cached.repo
                } else {
                    val repo = response.body
                    val etag = response.headers.getFirst("ETag")
                    if (repo != null && etag != null) etags.put(id, Tagged(etag, repo)) else etags.invalidate(id)
                    repo
                }
            }
        } catch (e: HttpClientErrorException) {
            etags.invalidate(id)
            if (isUnavailable(e)) null else throw e
        }
    }

    /** 이름으로 리포를 찾는다. 없거나 볼 수 없는 리포면 null. 리포 제보를 확인할 때 쓴다. */
    fun getRepositoryByName(fullName: String): GitHubRepo? {
        val parts = fullName.split("/")
        if (parts.size != 2) return null
        return try {
            call {
                restClient.get()
                    .uri("/repos/{owner}/{name}", parts[0], parts[1])
                    .retrieve()
                    .body(GitHubRepo::class.java)
            }
        } catch (e: HttpClientErrorException) {
            if (isUnavailable(e)) null else throw e
        }
    }

    /**
     * 별을 누른 사람 목록의 한 페이지에서 첫 별이 눌린 시각을 받는다. 별 누른 시각은 star+json 형식으로 요청해야 온다.
     * 빈 페이지, 사라진 리포는 null. GitHub는 이 목록의 앞쪽 일부 페이지만 보여 주고 그 뒤는 422로 거절해서,
     * 그때도 null을 돌려주고 부르는 쪽이 거기서 멈추게 한다.
     */
    fun firstStarredAt(fullName: String, page: Int): Instant? {
        val parts = fullName.split("/")
        if (parts.size != 2) return null
        return try {
            call {
                restClient.get()
                    .uri("/repos/{owner}/{name}/stargazers?per_page={perPage}&page={page}", parts[0], parts[1], STARGAZERS_PER_PAGE, page)
                    .header("Accept", "application/vnd.github.star+json")
                    .retrieve()
                    .body(Array<Stargazer>::class.java)
            }?.firstOrNull()?.starredAt
        } catch (e: HttpClientErrorException) {
            if (isUnavailable(e) || e.statusCode.value() == PAGINATION_LIMITED) null else throw e
        }
    }

    /**
     * 하루 한 번 고른 리포의 열린 PR·이슈 수와 주인의 후원자 수를 GraphQL로 가져온다.
     * GraphQL은 토큰이 있어야 하므로, 없거나 실패하면 null.
     */
    fun repoExtras(fullName: String): RepoExtras? {
        if (token.isBlank()) return null
        val parts = fullName.split("/")
        if (parts.size != 2) return null
        return try {
            requests.incrementAndGet()
            val body = mapOf(
                "query" to EXTRAS_QUERY,
                "variables" to mapOf("owner" to parts[0], "name" to parts[1]),
            )
            val node = restClient.post()
                .uri("/graphql")
                .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve()
                .body(GraphQlResponse::class.java)
                ?.data?.repository ?: return null
            RepoExtras(
                openPrs = node.pullRequests?.totalCount,
                openIssues = node.issues?.totalCount,
                sponsors = node.owner?.sponsorshipsAsMaintainer?.totalCount,
            )
        } catch (e: Exception) {
            log.warn("repo extras failed for {}: {}", fullName, e.message)
            null
        }
    }

    /**
     * 가장 최근 정식 릴리스(초안, 사전 공개 제외). AI 요약의 근거로 하루 몇 개 리포에만 쓴다.
     * 릴리스가 없거나 볼 수 없는 리포면 null. 다른 오류도 요약을 막지 않도록 null로 돌린다(한도는 그대로 위로 올린다).
     */
    fun latestRelease(fullName: String): GitHubRelease? {
        val parts = fullName.split("/")
        if (parts.size != 2) return null
        return try {
            call {
                restClient.get()
                    .uri("/repos/{owner}/{name}/releases/latest", parts[0], parts[1])
                    .retrieve()
                    .body(GitHubRelease::class.java)
            }
        } catch (e: GitHubRateLimitException) {
            throw e
        } catch (e: Exception) {
            if (e !is HttpClientErrorException || !isUnavailable(e)) log.warn("latest release failed for {}: {}", fullName, e.message)
            null
        }
    }

    /** README 원문 앞부분. raw 형식으로 받아 maxChars까지만 남긴다. 없으면 null. */
    fun readmeHead(fullName: String, maxChars: Int): String? {
        val parts = fullName.split("/")
        if (parts.size != 2) return null
        return try {
            call {
                restClient.get()
                    .uri("/repos/{owner}/{name}/readme", parts[0], parts[1])
                    .header("Accept", "application/vnd.github.raw+json")
                    .retrieve()
                    .body(String::class.java)
            }?.take(maxChars)
        } catch (e: GitHubRateLimitException) {
            throw e
        } catch (e: Exception) {
            if (e !is HttpClientErrorException || !isUnavailable(e)) log.warn("readme failed for {}: {}", fullName, e.message)
            null
        }
    }

    private fun <T> call(request: () -> T): T {
        // 실패한 요청도 한도를 쓰므로 보내기 전에 센다.
        requests.incrementAndGet()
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
        private const val NOT_MODIFIED = 304
        private const val PAGINATION_LIMITED = 422
        const val STARGAZERS_PER_PAGE = 100
        private val CONNECT_TIMEOUT = Duration.ofSeconds(10)

        private val EXTRAS_QUERY = """
            query(${'$'}owner: String!, ${'$'}name: String!) {
              repository(owner: ${'$'}owner, name: ${'$'}name) {
                pullRequests(states: OPEN) { totalCount }
                issues(states: OPEN) { totalCount }
                owner {
                  ... on User { sponsorshipsAsMaintainer(first: 1) { totalCount } }
                  ... on Organization { sponsorshipsAsMaintainer(first: 1) { totalCount } }
                }
              }
            }
        """.trimIndent()

        fun isUnavailable(e: HttpClientErrorException): Boolean {
            val status = e.statusCode.value()
            return status == 404 || status == 451 ||
                (status == 403 && e.responseBodyAsString.contains("Repository access blocked"))
        }
    }
}

@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy::class)
data class Stargazer(val starredAt: Instant? = null)

data class RepoExtras(val openPrs: Int?, val openIssues: Int?, val sponsors: Int?)

@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy::class)
data class GitHubRelease(val tagName: String? = null, val name: String? = null, val publishedAt: Instant? = null)

data class GraphQlResponse(val data: GraphQlData? = null)

data class GraphQlData(val repository: GraphQlRepository? = null)

data class GraphQlRepository(
    val pullRequests: GraphQlCount? = null,
    val issues: GraphQlCount? = null,
    val owner: GraphQlOwner? = null,
)

data class GraphQlOwner(val sponsorshipsAsMaintainer: GraphQlCount? = null)

data class GraphQlCount(val totalCount: Int? = null)
