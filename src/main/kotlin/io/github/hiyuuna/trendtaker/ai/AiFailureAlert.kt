package io.github.hiyuuna.trendtaker.ai

import io.github.hiyuuna.trendtaker.alert.SlackNotifier
import org.springframework.stereotype.Component
import org.springframework.web.client.RestClientResponseException
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.concurrent.ConcurrentHashMap

/**
 * AI 글을 끝내 못 만들었을 때 장애 채널로 알린다. 실패해도 화면에는 숫자만 보이고 오류가 없어서, 알리지 않으면 모르고 지나간다.
 * 같은 날 재수집 때마다 다시 실패할 수 있어 종류마다 하루 한 번만 보낸다.
 */
@Component
class AiFailureAlert(private val slackNotifier: SlackNotifier) {
    private val lastSent = ConcurrentHashMap<String, LocalDate>()

    fun report(kind: String, cause: String, today: LocalDate = LocalDate.now(ZoneOffset.UTC)) {
        if (lastSent.put(kind, today) == today) return
        slackNotifier.alert("$kind 실패: $cause")
    }

    companion object {
        const val REJECTED = "답이 검사를 통과하지 못함"

        /** 오류 본문에는 계정이나 프로젝트 정보가 섞일 수 있어 상태 코드나 오류 이름만 쓴다. */
        fun causeOf(e: Exception): String =
            if (e is RestClientResponseException) "HTTP ${e.statusCode.value()}" else e.javaClass.simpleName
    }
}
