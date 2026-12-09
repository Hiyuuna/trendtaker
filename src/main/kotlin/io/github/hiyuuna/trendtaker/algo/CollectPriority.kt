package io.github.hiyuuna.trendtaker.algo

import java.time.LocalDate
import java.util.PriorityQueue

/**
 * 수집 순서 정하기. API 한도가 모자라 일부만 수집할 수 있을 때, 최근 별이 많이 는 리포(순위에 영향이 큰 리포)부터
 * 가져오고, 같으면 마지막으로 수집한 지 오래된 리포를 먼저 가져온다. 우선순위 큐로 상위 budget개를 꺼낸다.
 */
object CollectPriority {

    data class Target(val repoId: Long, val recentGain: Int, val lastCollected: LocalDate?)

    private val ORDER: Comparator<Target> =
        compareByDescending<Target> { it.recentGain }
            .thenBy { it.lastCollected ?: LocalDate.MIN }
            .thenBy { it.repoId }

    fun order(targets: Collection<Target>, budget: Int): List<Long> {
        if (budget <= 0) return emptyList()
        val queue = PriorityQueue(ORDER)
        queue.addAll(targets)
        val result = ArrayList<Long>(minOf(budget, targets.size))
        while (result.size < budget && queue.isNotEmpty()) result += queue.poll().repoId
        return result
    }
}
