package io.github.hiyuuna.trendtaker.ai

import io.github.hiyuuna.trendtaker.collect.CollectFinishedEvent
import org.junit.jupiter.api.Test
import org.springframework.boot.context.event.ApplicationReadyEvent
import org.springframework.context.event.EventListener
import kotlin.test.assertTrue

class AiSummaryEventsTest {

    @Test
    fun summariesRunAfterCollectionAndOnStartup() {
        val listener = AiSummaryService::class.java.getMethod("onCollectFinished").getAnnotation(EventListener::class.java)
        val events = listener.value.map { it.java } + listener.classes.map { it.java }

        assertTrue(CollectFinishedEvent::class.java in events)
        assertTrue(ApplicationReadyEvent::class.java in events)
    }
}
