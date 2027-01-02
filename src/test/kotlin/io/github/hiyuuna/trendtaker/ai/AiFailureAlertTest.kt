package io.github.hiyuuna.trendtaker.ai

import io.github.hiyuuna.trendtaker.alert.SlackNotifier
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.times
import org.mockito.Mockito.verify
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.web.client.HttpClientErrorException
import java.time.LocalDate
import kotlin.test.assertEquals

class AiFailureAlertTest {

    private val slackNotifier = mock(SlackNotifier::class.java)
    private val alert = AiFailureAlert(slackNotifier)
    private val today = LocalDate.parse("2099-02-09")

    @Test
    fun sameKindIsSentOncePerDay() {
        alert.report("daily", "HTTP 429", today)
        alert.report("daily", "HTTP 429", today)
        verify(slackNotifier, times(1)).alert("daily 실패: HTTP 429")

        alert.report("daily", "HTTP 429", today.plusDays(1))
        verify(slackNotifier, times(2)).alert("daily 실패: HTTP 429")
    }

    @Test
    fun differentKindsAreSentSeparately() {
        alert.report("daily", "HTTP 429", today)
        alert.report("weekly", "HTTP 429", today)

        verify(slackNotifier).alert("daily 실패: HTTP 429")
        verify(slackNotifier).alert("weekly 실패: HTTP 429")
    }

    @Test
    fun causeDoesNotCarryTheResponseBody() {
        val e = HttpClientErrorException.create(
            HttpStatus.TOO_MANY_REQUESTS, "quota", HttpHeaders(), "project secret".toByteArray(), null,
        )

        assertEquals("HTTP 429", AiFailureAlert.causeOf(e))
        assertEquals("IllegalStateException", AiFailureAlert.causeOf(IllegalStateException("detail")))
    }
}
