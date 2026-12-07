package io.github.hiyuuna.trendtaker.pick

import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.http.MediaType
import org.springframework.http.client.SimpleClientHttpRequestFactory
import org.springframework.stereotype.Component
import org.springframework.web.client.RestClient
import tools.jackson.databind.PropertyNamingStrategies
import tools.jackson.databind.annotation.JsonNaming

/**
 * 리포 설명을 한국어로 옮긴다. Cloudflare Workers AI의 번역 모델(m2m100)을 REST로 부른다.
 * 키가 없거나 호출이 실패하면 null을 돌려주고, 화면은 원문만 보여 준다.
 */
@Component
class CloudflareTranslator(
    @Value("\${cloudflare.account-id:}") private val accountId: String,
    @Value("\${cloudflare.ai-token:}") token: String,
) {
    private val log = LoggerFactory.getLogger(javaClass)
    private val enabled = accountId.isNotBlank() && token.isNotBlank()

    private val restClient = RestClient.builder()
        .baseUrl("https://api.cloudflare.com/client/v4")
        .requestFactory(
            SimpleClientHttpRequestFactory().apply {
                setConnectTimeout(5_000)
                setReadTimeout(20_000)
            },
        )
        .also { if (enabled) it.defaultHeader("Authorization", "Bearer $token") }
        .build()

    fun toKorean(text: String): String? {
        val source = text.trim().take(MAX_CHARS)
        if (!enabled || source.isEmpty()) return null
        return try {
            val response = restClient.post()
                .uri("/accounts/{account}/ai/run/@cf/meta/m2m100-1.2b", accountId)
                .contentType(MediaType.APPLICATION_JSON)
                .body(mapOf("text" to source, "source_lang" to "english", "target_lang" to "korean"))
                .retrieve()
                .body(TranslateResponse::class.java)
            response?.result?.translatedText?.trim()?.takeIf { it.isNotEmpty() }
        } catch (e: Exception) {
            log.warn("translate failed: {}", e.message)
            null
        }
    }

    data class TranslateResponse(val success: Boolean? = null, val result: TranslateResult? = null)

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy::class)
    data class TranslateResult(val translatedText: String? = null)

    companion object {
        private const val MAX_CHARS = 1000
    }
}
