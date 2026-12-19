package io.github.hiyuuna.trendtaker.collect

import io.github.hiyuuna.trendtaker.repo.RepoSnapshot
import org.junit.jupiter.api.Test
import java.time.Instant
import java.time.LocalDate
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class InactiveRecheckTest {

    private val today = LocalDate.of(2026, 12, 8)

    private fun snap(day: LocalDate, stars: Int) =
        RepoSnapshot(repoId = 1, capturedOn = day, stars = stars, forks = 0, openIssues = 0, capturedAt = Instant.EPOCH)

    @Test
    fun `어제 찍은 기록이 30일 전과 같으면 건너뛴다`() {
        assertTrue(CollectService.isInactive(snap(today.minusDays(30), 80), snap(today.minusDays(1), 80), today))
    }

    @Test
    fun `별이 늘었으면 건너뛰지 않는다`() {
        assertFalse(CollectService.isInactive(snap(today.minusDays(30), 80), snap(today.minusDays(1), 81), today))
    }

    @Test
    fun `건너뛰기 시작한 뒤 최신 기록과 30일 전 기록이 같은 옛 스냅샷이 되어도 일주일마다 다시 가져온다`() {
        val stale = snap(today.minusDays(40), 80)
        assertFalse(CollectService.isInactive(stale, stale, today))
        val lastWeek = snap(today.minusDays(CollectService.RECHECK_DAYS), 80)
        assertTrue(CollectService.isInactive(snap(today.minusDays(40), 80), lastWeek, today))
    }

    @Test
    fun `기록이 모자라면 건너뛰지 않는다`() {
        assertFalse(CollectService.isInactive(null, snap(today.minusDays(1), 80), today))
        assertFalse(CollectService.isInactive(snap(today.minusDays(30), 80), null, today))
    }

    @Test
    fun `기준 개수보다 적게 늘면 쉬고 기준만큼 늘면 수집한다`() {
        val old = snap(today.minusDays(7), 80)

        assertTrue(CollectService.isInactive(old, snap(today.minusDays(1), 89), today, minGain = 10))
        assertFalse(CollectService.isInactive(old, snap(today.minusDays(1), 90), today, minGain = 10))
    }

    @Test
    fun `쉬는 리포가 검색에 걸려도 별이 기준 넘게 늘면 다시 찍는다`() {
        val last = snap(today.minusDays(3), 100)

        assertTrue(CollectService.stillQuiet(last, 109, minGain = 10))
        assertFalse(CollectService.stillQuiet(last, 110, minGain = 10))
        assertFalse(CollectService.stillQuiet(null, 500, minGain = 10))
    }
}
