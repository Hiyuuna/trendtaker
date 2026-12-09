package io.github.hiyuuna.trendtaker.collect

import org.junit.jupiter.api.Test
import java.time.Duration
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CollectReportTest {

    private val elapsed = Duration.ofSeconds(192)

    @Test
    fun cleanCollectionShowsElapsedTime() {
        assertEquals(
            "수집 완료: 추적 100개, 새로 발견 3개, 실패 0개, 소요 3분 12초",
            CollectService.reportMessage(CollectResult(discovered = 3, tracked = 100, failed = 0), elapsed),
        )
    }

    @Test
    fun failuresWithoutOtherProblemsHaveNoEmptyParentheses() {
        assertEquals(
            "수집 일부 실패: 추적 98개, 새로 발견 0개, 실패 2개, 소요 3분 12초",
            CollectService.reportMessage(CollectResult(discovered = 0, tracked = 98, failed = 2), elapsed),
        )
    }

    @Test
    fun problemsAreListedInParentheses() {
        assertEquals(
            "수집 일부 실패: 추적 10개, 새로 발견 0개, 실패 0개, 소요 3분 12초 (탐색 오류, API 한도로 중단)",
            CollectService.reportMessage(
                CollectResult(discovered = 0, tracked = 10, failed = 0, discoverError = "down", stoppedByRateLimit = true),
                elapsed,
            ),
        )
    }

    @Test
    fun retryShowsAlreadyCapturedCount() {
        assertEquals(
            "재수집 완료: 추적 9개, 이미 수집 990개, 새로 발견 0개, 실패 0개, 소요 3분 12초",
            CollectService.reportMessage(CollectResult(discovered = 0, tracked = 9, failed = 0, alreadyCaptured = 990), elapsed),
        )
    }

    @Test
    fun onlyCollectionWithoutAnyProblemIsClean() {
        assertTrue(CollectService.isClean(CollectResult(discovered = 3, tracked = 100, failed = 0)))
        assertFalse(CollectService.isClean(CollectResult(discovered = 0, tracked = 98, failed = 2)))
        assertFalse(CollectService.isClean(CollectResult(discovered = 0, tracked = 10, failed = 0, discoverError = "down")))
        assertFalse(CollectService.isClean(CollectResult(discovered = 0, tracked = 10, failed = 0, stoppedByRateLimit = true)))
    }

    @Test
    fun pickMessageListsReposInSlotOrder() {
        assertEquals(
            "오늘의 리포 선정 (2026-12-09): 1) octo/a, 2) octo/b, 3) octo/c (6시간 간격으로 공개)",
            CollectService.pickMessage(LocalDate.parse("2026-12-09"), listOf("octo/a", "octo/b", "octo/c")),
        )
        assertEquals(
            "오늘의 리포 선정 (2026-12-09): 1) octo/a",
            CollectService.pickMessage(LocalDate.parse("2026-12-09"), listOf("octo/a")),
        )
    }
}
