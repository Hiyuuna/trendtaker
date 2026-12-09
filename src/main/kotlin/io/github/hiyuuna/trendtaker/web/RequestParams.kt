package io.github.hiyuuna.trendtaker.web

import org.springframework.http.HttpStatus
import org.springframework.web.server.ResponseStatusException
import java.time.LocalDate
import java.time.ZoneOffset

// 여러 컨트롤러가 같은 요청 값을 받아서, 다듬는 방법과 거절 문구를 한곳에 모았다.
object RequestParams {
    const val MAX_LANGUAGE_LENGTH = 50
    private val TOPIC = Regex("^[a-z0-9][a-z0-9-]{0,49}$")

    // 빈 값은 필터 없음으로 보고, 너무 긴 값은 거절한다.
    fun language(raw: String?): String? {
        val language = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (language.length > MAX_LANGUAGE_LENGTH) badRequest("language must be at most $MAX_LANGUAGE_LENGTH characters")
        return language
    }

    // GitHub 토픽은 소문자, 숫자, 하이픈으로만 되어 있어서 그 밖의 값은 받지 않는다.
    fun topic(raw: String?): String? {
        val topic = raw?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
        if (!TOPIC.matches(topic)) badRequest("topic must be lowercase letters, digits or hyphens, at most 50 characters")
        return topic
    }

    // 미래 날짜는 오늘과 같은 결과라서 null(최신)로 맞춘다. 값만 바꾼 요청으로 캐시를 비껴가지 못하게 하려는 것이다.
    fun pastDate(date: LocalDate?, today: LocalDate = LocalDate.now(ZoneOffset.UTC)): LocalDate? =
        date?.takeIf { !it.isAfter(today) }

    private fun badRequest(reason: String): Nothing = throw ResponseStatusException(HttpStatus.BAD_REQUEST, reason)
}
