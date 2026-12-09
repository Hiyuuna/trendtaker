package io.github.hiyuuna.trendtaker.web

import org.junit.jupiter.api.Test
import org.springframework.web.server.ResponseStatusException
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class RequestParamsTest {

    @Test
    fun `빈 언어는 필터 없음, 앞뒤 공백은 지운다`() {
        assertNull(RequestParams.language(null))
        assertNull(RequestParams.language("   "))
        assertEquals("Kotlin", RequestParams.language(" Kotlin "))
    }

    @Test
    fun `너무 긴 언어는 거절한다`() {
        assertEquals("a".repeat(50), RequestParams.language("a".repeat(50)))
        assertFailsWith<ResponseStatusException> { RequestParams.language("a".repeat(51)) }
    }

    @Test
    fun `토픽은 소문자로 맞추고 허용 문자 밖이면 거절한다`() {
        assertEquals("machine-learning", RequestParams.topic(" Machine-Learning "))
        assertNull(RequestParams.topic(""))
        assertFailsWith<ResponseStatusException> { RequestParams.topic("-leading") }
        assertFailsWith<ResponseStatusException> { RequestParams.topic("a b") }
        assertFailsWith<ResponseStatusException> { RequestParams.topic("a".repeat(51)) }
    }

    @Test
    fun `미래 날짜는 최신으로 맞춘다`() {
        val today = LocalDate.of(2026, 12, 8)
        assertEquals(today, RequestParams.pastDate(today, today))
        assertEquals(today.minusDays(3), RequestParams.pastDate(today.minusDays(3), today))
        assertNull(RequestParams.pastDate(today.plusDays(1), today))
        assertNull(RequestParams.pastDate(null, today))
    }
}
