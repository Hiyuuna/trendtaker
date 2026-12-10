package io.github.hiyuuna.trendtaker.collect

import org.junit.jupiter.api.Test
import java.time.Instant
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PickHoldRuleTest {

    private fun result(tracked: Int, failed: Int, discoverError: String? = null, stopped: Boolean = false) =
        CollectResult(
            discovered = 0,
            tracked = tracked,
            failed = failed,
            discoverError = discoverError,
            stoppedByRateLimit = stopped,
        )

    @Test
    fun cleanCollectionIsPicked() {
        assertNull(PickHoldRule.reason(result(tracked = 100, failed = 0)))
    }

    @Test
    fun fewFailuresBelowThresholdArePicked() {
        assertNull(PickHoldRule.reason(result(tracked = 96, failed = 4)))
    }

    @Test
    fun failuresAtThresholdAreHeld() {
        assertEquals("수집 실패 5% (기준 5%)", PickHoldRule.reason(result(tracked = 95, failed = 5)))
    }

    @Test
    fun discoverErrorIsHeld() {
        assertEquals("탐색 오류", PickHoldRule.reason(result(tracked = 100, failed = 0, discoverError = "down")))
    }

    @Test
    fun rateLimitStopIsHeld() {
        assertEquals("API 한도로 중단", PickHoldRule.reason(result(tracked = 10, failed = 0, stopped = true)))
    }

    @Test
    fun emptyCollectionHasNoFailureRatio() {
        assertEquals(0.0, PickHoldRule.failureRatio(result(tracked = 0, failed = 0)))
        assertNull(PickHoldRule.reason(result(tracked = 0, failed = 0)))
    }

    @Test
    fun retryCountsAlreadyCapturedReposInDenominator() {
        // 같은 날 재수집: 앞에서 990개를 찍었고 이번에 10개 중 1개만 다시 실패했다. 하루 기준 0.1%라 고른다.
        val retry = CollectResult(discovered = 0, tracked = 9, failed = 1, alreadyCaptured = 990)

        assertNull(PickHoldRule.reason(retry))
    }

    private fun run(
        status: CollectStatus,
        tracked: Int = 0,
        failed: Int = 0,
        error: String? = null,
        alreadyCaptured: Int? = null,
    ) =
        CollectRun(
            startedAt = Instant.parse("2026-12-08T00:05:00Z"),
            status = status,
            tracked = tracked,
            failed = failed,
            alreadyCaptured = alreadyCaptured,
            stoppedByRateLimit = false,
            error = error,
        )

    @Test
    fun succeededRunIsPicked() {
        assertNull(PickHoldRule.reason(run(CollectStatus.SUCCEEDED, tracked = 100)))
    }

    @Test
    fun partialRunUsesSameThreshold() {
        assertNull(PickHoldRule.reason(run(CollectStatus.PARTIAL, tracked = 99, failed = 1)))
        assertEquals("수집 실패 10% (기준 5%)", PickHoldRule.reason(run(CollectStatus.PARTIAL, tracked = 90, failed = 10)))
        assertEquals("탐색 오류", PickHoldRule.reason(run(CollectStatus.PARTIAL, tracked = 100, error = "discover: down")))
    }

    @Test
    fun unfinishedRunIsHeld() {
        assertEquals("마지막 수집이 끝나지 않음", PickHoldRule.reason(run(CollectStatus.RUNNING)))
        assertEquals("마지막 수집이 끝나지 않음", PickHoldRule.reason(run(CollectStatus.FAILED)))
    }

    @Test
    fun savedRetryRunGivesSameAnswerAsRightAfterCollect() {
        // 재수집 직후에는 골랐는데, 서버를 다시 켠 뒤 기록만 보고 판단할 때 분모가 작아져 보류하면 안 된다.
        val result = CollectResult(discovered = 0, tracked = 9, failed = 1, alreadyCaptured = 990)
        val saved = run(CollectStatus.PARTIAL, tracked = 9, failed = 1, alreadyCaptured = 990)

        assertNull(PickHoldRule.reason(result))
        assertNull(PickHoldRule.reason(saved))
    }

    @Test
    fun oldRunWithoutAlreadyCapturedCountsAsZero() {
        assertEquals("수집 실패 10% (기준 5%)", PickHoldRule.reason(run(CollectStatus.PARTIAL, tracked = 9, failed = 1)))
    }
}
