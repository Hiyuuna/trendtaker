package io.github.hiyuuna.trendtaker.collect

import io.github.hiyuuna.trendtaker.repo.RepoSnapshot
import org.junit.jupiter.api.Test
import java.time.Instant
import java.time.LocalDate
import kotlin.test.assertEquals

class UntrackedReasonTest {

    private val day = LocalDate.parse("2026-12-12")
    private val at = Instant.parse("2026-12-12T00:10:00Z")

    private fun snap(day: String, stars: Int) =
        RepoSnapshot(repoId = 1, capturedOn = LocalDate.parse(day), stars = stars, forks = 0, openIssues = 0, capturedAt = at)

    // 30일 전 100개, 이틀 전에도 100개: 별이 늘지 않아 수집이 쉬어 가는 리포
    private val flatOld = snap("2026-11-10", 100)
    private val flatRecent = snap("2026-12-10", 100)

    @Test
    fun failureRecordComesFirst() {
        val reason = UntrackedService.reasonOf(true, true, true, flatOld, flatRecent, day)
        assertEquals(UntrackedReason.FAILED, reason)
    }

    @Test
    fun repoWithoutStarGrowthIsQuiet() {
        val reason = UntrackedService.reasonOf(false, false, true, flatOld, flatRecent, day)
        assertEquals(UntrackedReason.QUIET, reason)
    }

    @Test
    fun newlyWatchedRepoIsNotQuietEvenIfFlat() {
        val reason = UntrackedService.reasonOf(false, false, false, flatOld, flatRecent, day)
        assertEquals(UntrackedReason.GONE, reason)
    }

    @Test
    fun growingRepoMissedOnRateLimitedDay() {
        val reason = UntrackedService.reasonOf(false, true, true, flatOld, snap("2026-12-11", 180), day)
        assertEquals(UntrackedReason.RATE_LIMITED, reason)
    }

    @Test
    fun growingRepoMissedOnNormalDayIsGone() {
        val reason = UntrackedService.reasonOf(false, false, true, flatOld, snap("2026-12-11", 180), day)
        assertEquals(UntrackedReason.GONE, reason)
    }
}
