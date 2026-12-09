package io.github.hiyuuna.trendtaker.algo

import kotlin.math.abs

/** 별 증가 같은 일별 숫자를 다룰 때 쓰는 기본 통계. 모두 입력을 바꾸지 않는 순수 함수다. */
object Statistics {

    fun median(values: List<Double>): Double {
        require(values.isNotEmpty()) { "values is empty" }
        val sorted = values.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2
    }

    /**
     * 수정 Z 점수(Iglewicz, Hoaglin). 평균, 표준편차 대신 중앙값과 MAD(중앙값 절대 편차)를 써서
     * 별을 몰아 받은 하루 같은 극단값 하나에 기준이 끌려가지 않는다. 보통 3.5를 넘으면 이상치로 본다.
     * 값이 거의 다 같아 MAD가 0이면 흩어짐을 잴 수 없어서 모두 0을 돌려준다.
     */
    fun modifiedZScores(values: List<Double>): List<Double> {
        if (values.isEmpty()) return emptyList()
        val med = median(values)
        val mad = median(values.map { abs(it - med) })
        if (mad == 0.0) return values.map { 0.0 }
        return values.map { MAD_SCALE * (it - med) / mad }
    }

    fun outlierIndexes(values: List<Double>, threshold: Double = OUTLIER_Z): List<Int> =
        modifiedZScores(values).withIndex().filter { it.value > threshold }.map { it.index }

    /** 지수 가중 이동평균. alpha가 클수록 최근 값에 민감하다. 첫 값은 그대로 시작점이 된다. */
    fun ewma(values: List<Double>, alpha: Double): List<Double> {
        require(alpha in 0.0..1.0) { "alpha must be between 0 and 1" }
        val result = ArrayList<Double>(values.size)
        for (value in values) {
            result += if (result.isEmpty()) value else alpha * value + (1 - alpha) * result.last()
        }
        return result
    }

    /** 최소제곱 직선의 기울기. 하루에 별이 평균 몇 개씩 더 빨리 늘고 있는지(가속도)를 본다. */
    fun slope(xs: List<Double>, ys: List<Double>): Double {
        require(xs.size == ys.size && xs.size >= 2) { "need at least two points" }
        val mx = xs.average()
        val my = ys.average()
        var num = 0.0
        var den = 0.0
        for (i in xs.indices) {
            num += (xs[i] - mx) * (ys[i] - my)
            den += (xs[i] - mx) * (xs[i] - mx)
        }
        return if (den == 0.0) 0.0 else num / den
    }

    /**
     * 홀트 이중 지수평활로 horizon일 뒤 값을 예측한다. 수준(level)과 추세(trend)를 따로 평활해서,
     * 꾸준히 늘어나는 흐름이면 직선처럼 이어서 예측한다.
     */
    fun holtForecast(values: List<Double>, alpha: Double, beta: Double, horizon: Int): Double {
        require(values.size >= 2) { "need at least two values" }
        var level = values[0]
        var trend = values[1] - values[0]
        for (value in values.drop(1)) {
            val previous = level
            level = alpha * value + (1 - alpha) * (level + trend)
            trend = beta * (level - previous) + (1 - beta) * trend
        }
        return level + horizon * trend
    }

    /** 백분위 순위(중간 순위 방식). 같은 값은 절반만 아래로 센다. 상위 몇 %인지 보여 줄 때 쓴다. */
    fun percentileRank(value: Double, values: List<Double>): Double {
        if (values.isEmpty()) return 0.0
        val below = values.count { it < value }
        val equal = values.count { it == value }
        return (below + equal / 2.0) / values.size * 100
    }

    const val MAD_SCALE = 0.6745
    const val OUTLIER_Z = 3.5
}
