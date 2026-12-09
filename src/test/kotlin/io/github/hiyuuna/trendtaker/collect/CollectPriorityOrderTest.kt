package io.github.hiyuuna.trendtaker.collect

import io.github.hiyuuna.trendtaker.algo.CollectPriority
import io.github.hiyuuna.trendtaker.repo.RepoSnapshot
import org.junit.jupiter.api.Test
import java.time.Instant
import java.time.LocalDate
import kotlin.test.assertEquals

class CollectPriorityOrderTest {

    private val today = LocalDate.of(2026, 12, 8)

    private fun snap(id: Long, day: LocalDate, stars: Int) =
        RepoSnapshot(repoId = id, capturedOn = day, stars = stars, forks = 0, openIssues = 0, capturedAt = Instant.EPOCH)

    @Test
    fun `최근 7일 별 증가가 큰 리포부터, 같으면 오래 안 찍은 리포부터 가져온다`() {
        val latest = mapOf(
            1L to snap(1, today.minusDays(1), 150),
            2L to snap(2, today.minusDays(1), 1000),
            3L to snap(3, today.minusDays(3), 40),
            4L to snap(4, today.minusDays(1), 40),
        )
        val weekAgo = mapOf(
            1L to snap(1, today.minusDays(7), 100),
            2L to snap(2, today.minusDays(7), 990),
            3L to snap(3, today.minusDays(9), 40),
            4L to snap(4, today.minusDays(7), 40),
        )
        val targets = CollectService.priorityTargets(listOf(1L, 2L, 3L, 4L, 5L), latest, weekAgo)

        // 기록 간격이 6일이라 7일 기준으로 맞추면 1번은 +50 → +58, 2번은 +10 → +12다.
        assertEquals(listOf(58, 12, 0, 0, 0), targets.map { it.recentGain })
        // 5번은 스냅샷이 없는 새 리포라 가장 오래 안 찍은 것으로 보고, 3번은 4번보다 오래 안 찍었다.
        assertEquals(listOf(1L, 2L, 5L, 3L, 4L), CollectPriority.order(targets, targets.size))
    }

    @Test
    fun `7일 전 기록이 최신 기록과 같은 날이면 증가량은 0이다`() {
        val only = snap(1, today.minusDays(10), 70)
        val targets = CollectService.priorityTargets(listOf(1L), mapOf(1L to only), mapOf(1L to only))
        assertEquals(0, targets.single().recentGain)
    }

    @Test
    fun `간격이 7일보다 길면 7일 기준으로 맞춘다`() {
        val latest = mapOf(1L to snap(1, today.minusDays(1), 190), 2L to snap(2, today.minusDays(1), 200))
        val old = mapOf(1L to snap(1, today.minusDays(8), 100), 2L to snap(2, today.minusDays(13), 100))
        val targets = CollectService.priorityTargets(listOf(1L, 2L), latest, old)
        // 1번: 7일간 +90, 2번: 12일간 +100이라 7일 기준 +58
        assertEquals(listOf(90, 58), targets.map { it.recentGain })
    }

    @Test
    fun `세 자리 중 한 자리는 가장 오래 못 찍은 리포에 준다`() {
        val targets = (1L..30L).map { id ->
            CollectPriority.Target(id, recentGain = (100 - id).toInt(), lastCollected = today.minusDays(if (id == 30L) 20 else 1))
        }
        val order = CollectPriority.orderWithAging(targets, 10, every = 10)
        assertEquals(10, order.size)
        assertEquals(30L, order[9])
        assertEquals((1L..9L).toList(), order.take(9))
        // 기본값(세 자리마다 하나)이면 세 번째 자리에 가장 오래된 30번이 온다.
        assertEquals(listOf(1L, 2L, 30L), CollectPriority.orderWithAging(targets, 3))
        assertEquals(30, CollectPriority.orderWithAging(targets, 100).toSet().size)
    }
}
