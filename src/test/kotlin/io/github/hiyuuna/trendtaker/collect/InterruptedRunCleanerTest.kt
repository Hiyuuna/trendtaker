package io.github.hiyuuna.trendtaker.collect

import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@SpringBootTest
@Transactional
class InterruptedRunCleanerTest {

    @Autowired
    lateinit var cleaner: InterruptedRunCleaner

    @Autowired
    lateinit var collectRunRepository: CollectRunRepository

    @Test
    fun runningRunFromBeforeStartIsClosedAsFailed() {
        val stuck = collectRunRepository.save(CollectRun(startedAt = Instant.parse("2026-11-01T00:05:00Z")))
        val done = collectRunRepository.save(
            CollectRun(startedAt = Instant.parse("2026-11-02T00:05:00Z"), status = CollectStatus.SUCCEEDED),
        )

        // 로컬 DB에 예전 RUNNING 기록이 남아 있을 수 있어서 개수는 1개 이상만 본다.
        assertTrue(cleaner.closeInterrupted() >= 1)

        val closed = collectRunRepository.findById(stuck.id!!).get()
        assertEquals(CollectStatus.FAILED, closed.status)
        assertEquals(InterruptedRunCleaner.INTERRUPTED, closed.error)
        assertNotNull(closed.finishedAt)
        assertEquals(CollectStatus.SUCCEEDED, collectRunRepository.findById(done.id!!).get().status)
    }
}
