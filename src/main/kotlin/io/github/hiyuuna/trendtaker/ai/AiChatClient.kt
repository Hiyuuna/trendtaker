package io.github.hiyuuna.trendtaker.ai

import org.springframework.beans.factory.annotation.Value
import org.springframework.http.MediaType
import org.springframework.http.client.SimpleClientHttpRequestFactory
import org.springframework.stereotype.Component
import org.springframework.web.client.RestClient
import java.time.Duration

/**
 * OpenAI 호환 채팅 API를 부른다. 기본은 Gemini API의 OpenAI 호환 주소다.
 * 주소, 모델, 키를 모두 설정으로 빼서 제공자가 종료되거나 바뀌어도 코드를 고치지 않는다.
 * 키는 서버 .env에만 두고, 비어 있으면 enabled가 false라 아무 요청도 보내지 않는다.
 */
@Component
class AiChatClient(
    @Value("\${ai.enabled:false}") enabledFlag: Boolean,
    @Value("\${ai.base-url:https://generativelanguage.googleapis.com/v1beta/openai}") baseUrl: String,
    @Value("\${ai.api-key:}") apiKey: String,
    @Value("\${ai.model:gemini-3.8-flash}") val model: String,
    @Value("\${ai.fallback-model:}") val fallbackModel: String,
    @Value("\${ai.read-timeout-ms:60000}") readTimeoutMs: Long,
) {
    val enabled = enabledFlag && apiKey.isNotBlank()

    private val restClient = RestClient.builder()
        .baseUrl(baseUrl.trimEnd('/'))
        .requestFactory(
            SimpleClientHttpRequestFactory().apply {
                setConnectTimeout(Duration.ofSeconds(10))
                setReadTimeout(Duration.ofMillis(readTimeoutMs))
            },
        )
        .also { if (apiKey.isNotBlank()) it.defaultHeader("Authorization", "Bearer $apiKey") }
        .build()

    /** 시스템 지시와 사용자 내용을 보내고 답 문자열을 받는다. 실패하면 예외를 그대로 던진다(재시도는 부르는 쪽이 정한다). */
    fun complete(model: String, system: String, user: String): String {
        check(enabled) { "ai is disabled" }
        val body = mapOf(
            "model" to model,
            // 근거를 문장으로 옮기는 일이라 깊게 생각할 필요가 없다. 응답 시간과 비용을 줄인다.
            "reasoning_effort" to "low",
            "messages" to listOf(
                mapOf("role" to "system", "content" to system),
                mapOf("role" to "user", "content" to user),
            ),
        )
        val response = restClient.post()
            .uri("/chat/completions")
            .contentType(MediaType.APPLICATION_JSON)
            .body(body)
            .retrieve()
            .body(ChatResponse::class.java)
        return response?.choices?.firstOrNull()?.message?.content?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("ai response is empty")
    }

    data class ChatResponse(val choices: List<Choice>? = null)

    data class Choice(val message: Message? = null)

    data class Message(val content: String? = null)
}
