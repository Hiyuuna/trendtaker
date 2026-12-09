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

    // 가장 오래 안 찍은 리포가 앞(기록이 없는 리포가 맨 앞).
    private val STALEST: Comparator<Target> =
        compareBy<Target> { it.lastCollected ?: LocalDate.MIN }.thenBy { it.repoId }

    /**
     * 증가량 순서만 쓰면 한도에 걸리는 날마다 뒤쪽 리포는 계속 못 찍고, 못 찍으니 증가량도 0으로 남아 계속 뒤에 선다(기아).
     * 그래서 every개 중 한 자리는 가장 오래 안 찍은 리포에 준다. 두 큐에서 번갈아 꺼내고, 이미 고른 리포는 건너뛴다.
     * 기본값 3은 가상 데이터 리플레이(리포 4000개, 40일, 하루 예산 1000)에서 고른 값이다. 증가량만 쓰면 주간 상위 20개
     * 관측률이 약 32%, 열 자리 중 하나면 약 51%, 세 자리 중 하나면 약 79%였다.
     */
    fun orderWithAging(targets: Collection<Target>, budget: Int, every: Int = 3): List<Long> {
        require(every >= 2) { "every must be at least 2" }
        if (budget <= 0) return emptyList()
        val byGain = PriorityQueue(ORDER).apply { addAll(targets) }
        val byAge = PriorityQueue(STALEST).apply { addAll(targets) }
        val picked = LinkedHashSet<Long>()
        val limit = minOf(budget, targets.size)
        while (picked.size < limit) {
            val queue = if ((picked.size + 1) % every == 0) byAge else byGain
            val next = generateSequence { queue.poll() }.firstOrNull { it.repoId !in picked }
                ?: generateSequence { (if (queue === byAge) byGain else byAge).poll() }.firstOrNull { it.repoId !in picked }
                ?: break
            picked += next.repoId
        }
        return picked.toList()
    }
}
