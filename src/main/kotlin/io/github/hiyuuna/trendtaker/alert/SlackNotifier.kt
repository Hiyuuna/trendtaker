package io.github.hiyuuna.trendtaker.alert

import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.http.MediaType
import org.springframework.http.client.SimpleClientHttpRequestFactory
import org.springframework.stereotype.Component
import org.springframework.web.client.RestClient
import java.time.Duration

@Component
class SlackNotifier(
    @Value("\${alert.slack-webhook-url:}") private val webhookUrl: String,
) {
    private val log = LoggerFactory.getLogger(javaClass)
    private val restClient = RestClient.builder()
        .requestFactory(
            SimpleClientHttpRequestFactory().apply {
                setConnectTimeout(TIMEOUT)
                setReadTimeout(TIMEOUT)
            },
        )
        .build()

    fun send(text: String) {
        if (webhookUrl.isBlank()) return
        try {
            restClient.post()
                .uri(webhookUrl)
                .contentType(MediaType.APPLICATION_JSON)
                .body(mapOf("text" to "[trendtaker] $text"))
                .retrieve()
                .toBodilessEntity()
        } catch (e: Exception) {
            log.warn("slack notify failed: {}", e.javaClass.simpleName)
        }
    }

    companion object {
        private val TIMEOUT = Duration.ofSeconds(5)
    }
}
