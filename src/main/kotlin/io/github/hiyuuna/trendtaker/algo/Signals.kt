package io.github.hiyuuna.trendtaker.algo

import kotlin.math.max

/** 일별 별 증가 흐름에서 "언제부터 달라졌는지" 같은 신호를 찾는다. */
object Signals {

    data class ChangePoint(val startedAt: Int, val detectedAt: Int)

    /**
     * 한쪽(증가 방향) CUSUM 변화점 탐지. 앞 baseline개 값의 평균을 평소 수준으로 두고,
     * 평소보다 drift 이상 큰 부분만 누적해서 threshold를 넘으면 변화로 본다.
     * 누적이 마지막으로 0이었던 다음 날을 급상승이 시작된 날로 돌려준다. 변화가 없으면 null.
     */
    fun cusum(values: List<Double>, baseline: Int, drift: Double, threshold: Double): ChangePoint? {
        require(baseline in 1 until values.size) { "baseline must leave at least one value to check" }
        val target = values.take(baseline).average()
        var sum = 0.0
        var lastZero = baseline - 1
        for (i in baseline until values.size) {
            sum = max(0.0, sum + values[i] - target - drift)
            if (sum == 0.0) lastZero = i
            if (sum > threshold) return ChangePoint(startedAt = lastZero + 1, detectedAt = i)
        }
        return null
    }
}
