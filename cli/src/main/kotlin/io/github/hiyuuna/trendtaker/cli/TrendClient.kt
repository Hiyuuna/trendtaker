package io.github.hiyuuna.trendtaker.cli

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.cio.CIO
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

class TrendClient(private val server: String) {

    suspend fun trending(limit: Int, date: String? = null): TrendResponse = request { client ->
        client.get("${server.trimEnd('/')}/trending") {
            parameter("limit", limit)
            if (date != null) parameter("date", date)
        }.body()
    }

    suspend fun search(query: String, limit: Int, language: String? = null): SearchResponse = request { client ->
        client.get("${server.trimEnd('/')}/search") {
            parameter("q", query)
            parameter("limit", limit)
            if (language != null) parameter("language", language)
        }.body()
    }

    private suspend fun <T> request(block: suspend (HttpClient) -> T): T {
        val client = HttpClient(CIO) {
            expectSuccess = true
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
