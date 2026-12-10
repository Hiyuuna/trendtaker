package io.github.hiyuuna.trendtaker.alert

import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.http.MediaType
import org.springframework.http.client.SimpleClientHttpRequestFactory
import org.springframework.stereotype.Component
import org.springframework.web.client.RestClient
import java.time.Duration

/**
 * 완료처럼 매일 오는 알림(send)과 바로 봐야 하는 알림(alert)을 다른 채널로 보낸다.
 * 정상 알림에 섞여 장애를 놓치지 않게 하려는 것이다. 장애 채널 웹훅이 없으면 기본 웹훅으로 보낸다.
 */
@Component
class SlackNotifier(
    @Value("\${alert.slack-webhook-url:}") private val webhookUrl: String,
    @Value("\${alert.slack-alert-webhook-url:}") private val alertWebhookUrl: String,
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

    /** 정상 완료처럼 기록용 알림. */
    fun send(text: String) = post(webhookUrl, text)

    /** 실패, 보류처럼 바로 봐야 하는 알림. */
    fun alert(text: String) = post(alertWebhookUrl.ifBlank { webhookUrl }, text)

    private fun post(url: String, text: String) {
        if (url.isBlank()) return
        try {
            restClient.post()
                .uri(url)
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
