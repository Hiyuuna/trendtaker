package io.github.hiyuuna.trendtaker.pick

import io.github.hiyuuna.trendtaker.repo.RepoSnapshot
import org.junit.jupiter.api.Test
import java.time.Instant
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PickWeekAfterTest {

    private val pickedOn = LocalDate.of(2026, 12, 1)

    private fun snap(day: LocalDate, stars: Int) =
        RepoSnapshot(repoId = 1, capturedOn = day, stars = stars, forks = 0, openIssues = 0, capturedAt = Instant.EPOCH)

    @Test
    fun `일주일 뒤 기록과 고른 날의 별 차이`() {
        assertEquals(920, DailyPickService.weekAfter(1000, pickedOn, snap(pickedOn.plusDays(7), 1920)))
    }

    @Test
    fun `하루 빠진 6일 뒤 기록까지는 쓴다`() {
        assertEquals(800, DailyPickService.weekAfter(1000, pickedOn, snap(pickedOn.plusDays(6), 1800)))
    }

    @Test
    fun `아직 일주일이 안 지났거나 기록이 오래됐으면 없다`() {
        assertNull(DailyPickService.weekAfter(1000, pickedOn, snap(pickedOn.plusDays(3), 1300)))
        assertNull(DailyPickService.weekAfter(1000, pickedOn, null))
    }
}
