package io.github.hiyuuna.trendtaker.collect

import io.github.hiyuuna.trendtaker.repo.RepoSnapshot
import org.junit.jupiter.api.Test
import java.time.Instant
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertNull

class UntrackedReasonTest {

    private val day = LocalDate.parse("2026-12-12")
    private val at = Instant.parse("2026-12-12T00:10:00Z")

    private fun snap(day: String, stars: Int) =
        RepoSnapshot(repoId = 1, capturedOn = LocalDate.parse(day), stars = stars, forks = 0, openIssues = 0, capturedAt = at)

    // 30일 전 100개, 이틀 전에도 100개: 별이 늘지 않아 수집이 쉬어 가는 리포
    private val flatOld = snap("2026-11-10", 100)
    private val flatRecent = snap("2026-12-10", 100)
    private val grown = snap("2026-12-11", 180)

    private fun reason(
        failed: Boolean = false,
        rateLimited: Boolean = false,
        watchedLongEnough: Boolean = true,
        addedAfterRun: Boolean = false,
        gone: Boolean = false,
        current: RepoSnapshot? = flatRecent,
    ) = UntrackedService.reasonOf(failed, rateLimited, watchedLongEnough, addedAfterRun, gone, flatOld, current, day)

    @Test
    fun failureRecordComesFirst() {
        assertEquals(UntrackedReason.FAILED, reason(failed = true, rateLimited = true, gone = true))
    }

    @Test
    fun repoWithoutStarGrowthIsQuiet() {
        assertEquals(UntrackedReason.QUIET, reason())
    }

    @Test
    fun goneRepoIsCountedApartFromReasons() {
        assertNull(reason(gone = true))
    }

    @Test
    fun repoAddedAfterTheRunWaitsForItsFirstCollect() {
        assertEquals(UntrackedReason.NEW, reason(watchedLongEnough = false, addedAfterRun = true, current = null))
    }

    @Test
    fun newlyWatchedRepoIsNotQuietEvenIfFlat() {
        // 30일을 채우지 않았으면 쉬어 가지 않으므로, 빠졌다면 404로 건너뛴 리포다.
        assertNull(reason(watchedLongEnough = false))
    }

    @Test
    fun growingRepoMissedOnRateLimitedDay() {
        assertEquals(UntrackedReason.RATE_LIMITED, reason(rateLimited = true, current = grown))
    }

    @Test
    fun growingRepoMissedOnNormalDayIsGone() {
        assertNull(reason(current = grown))
    }
}
