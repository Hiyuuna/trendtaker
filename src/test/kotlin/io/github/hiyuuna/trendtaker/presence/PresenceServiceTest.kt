package io.github.hiyuuna.trendtaker.presence

import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

@SpringBootTest
@Transactional
class PresenceServiceTest {

    @Autowired
    lateinit var presenceService: PresenceService

    @Test
    fun fewTabsAreNotShownAndBadIdsAreRejected() {
        val response = presenceService.beat("presence-test-0000000001", "10.9.0.1")!!

        assertFalse(response.shown)
        assertNull(response.online)
        assertNull(presenceService.beat("bad id", "10.9.0.1"))
    }

    @Test
    fun savedCountsNeverGoDownAfterRestart() {
        val day = LocalDate.parse("2099-06-01")
        presenceService.save(DayCount(day, 40, 7))
        presenceService.save(DayCount(day, 5, 2))

        val saved = presenceService.recent(100_000).single { it.day == day }
        assertEquals(DayCount(day, 40, 7), saved)
    }
}
