package io.github.hiyuuna.trendtaker.cli

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class TrendResponse(
    val from: String? = null,
    val to: String? = null,
    val items: List<TrendItem> = emptyList(),
)

@Serializable
data class TrendItem(
    val rank: Int,
    val fullName: String,
    val htmlUrl: String,
    val stars: Int,
    val gained: Int,
)

@Serializable
data class SearchResponse(
    val query: String = "",
    val items: List<SearchItem> = emptyList(),
)

@Serializable
data class SearchItem(
    val rank: Int,
    val fullName: String,
    val htmlUrl: String,
    val description: String? = null,
    val language: String? = null,
    val stars: Int,
    val gained: Int,
    val score: Float,
)

@Serializable
data class PickItem(
    val pickedOn: String,
    val fullName: String,
    val description: String? = null,
    val descriptionKo: String? = null,
    val language: String? = null,
    val topics: List<String> = emptyList(),
    val createdAt: String? = null,
    val source: String = "daily",
    val sourceRank: Int = 0,
    val stars: Int = 0,
    val gained: Int = 0,
    val ratio: Double? = null,
    val gained7d: Int? = null,
    val forksGained: Int? = null,
    val forksGained7d: Int? = null,
    val openPrs: Int? = null,
    val openIssues: Int? = null,
    val sponsors: Int? = null,
)

@Serializable
data class StreakResponse(
    val day: String? = null,
    val items: List<StreakItem> = emptyList(),
)

/** tier는 TOP(상위 10위) 또는 RANK(상위 100위). 끝난 스트릭은 active가 false이고 며칠 동안 흐리게 남는다. */
@Serializable
data class StreakItem(
    val fullName: String,
    val tier: String,
    val days: Int,
    val startedOn: String,
    val lastOn: String,
    val active: Boolean,
)

@Serializable
data class AiSummaryResponse(
    val day: String? = null,
    val model: String? = null,
    val items: List<AiSummaryItem> = emptyList(),
)

@Serializable
data class AiSummaryItem(
    val fullName: String,
    val summary: String,
    val signals: List<String> = emptyList(),
)

/** 서버 API 클라이언트. 요청마다 연결을 새로 만들고 끝나면 닫는다. */
class TrendClient(private val server: String) {

    private val base = server.trimEnd('/')

    suspend fun picks(limit: Int): List<PickItem> = request { client ->
        client.get("$base/picks") {
            parameter("limit", limit)
        }.body()
    }

    /**
     * 서버는 요청 값마다 따로 캐시한다. 웹 첫 화면과 같은 limit(30)으로 물으면 이미 계산해 둔 캐시를 같이 쓰므로,
     * 30개 이하는 30개를 받아 앞에서 자른다. 다른 limit으로 물으면 캐시가 비어 있어 처음부터 계산해야 한다.
     */
    suspend fun trending(limit: Int, date: String? = null): TrendResponse {
        val asked = requestLimit(limit)
        val response: TrendResponse = request { client ->
            client.get("$base/trending") {
                parameter("limit", asked)
                if (date != null) parameter("date", date)
            }.body()
        }
        return response.copy(items = response.items.take(limit))
    }

    suspend fun search(query: String, limit: Int, language: String? = null): SearchResponse = request { client ->
        client.get("$base/search") {
            parameter("q", query)
            parameter("limit", limit)
            if (language != null) parameter("language", language)
        }.body()
    }

    suspend fun streaks(): StreakResponse = request { client ->
        client.get("$base/trending/streaks").body()
    }

    suspend fun aiSummaries(): AiSummaryResponse = request { client ->
        client.get("$base/ai/summaries").body()
    }

    private suspend fun <T> request(block: suspend (HttpClient) -> T): T {
        val client = HttpClient(CIO) {
            expectSuccess = true
            install(HttpTimeout) {
                connectTimeoutMillis = CONNECT_TIMEOUT_MS
                requestTimeoutMillis = REQUEST_TIMEOUT_MS
                socketTimeoutMillis = REQUEST_TIMEOUT_MS
            }
            install(ContentNegotiation) {
                json(Json { ignoreUnknownKeys = true })
            }
        }
        try {
            return block(client)
        } finally {
            client.close()
        }
    }
}

/** 웹 첫 화면이 쓰는 순위 개수. 서버가 수집 뒤 이 값으로 캐시를 미리 채운다. */
const val SHARED_TREND_LIMIT = 30

fun requestLimit(limit: Int): Int = maxOf(limit, SHARED_TREND_LIMIT)

private const val CONNECT_TIMEOUT_MS = 5_000L
private const val REQUEST_TIMEOUT_MS = 15_000L
