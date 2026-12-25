package io.github.hiyuuna.trendtaker.trend

import kotlin.math.roundToInt

/**
 * 스냅샷 사이가 순위 구간보다 길 때 증가량을 구간 길이에 맞춘다.
 *
 * 쉬는 리포는 일주일에 한 번만 찍고, API 한도로 멈춘 날이나 실패한 날에도 빈 날이 생긴다.
 * 그러면 "오늘 값 - 직전 값"이 8일 치인데 일간 순위에는 하루치로 들어갔다. 주간도 12일 치가 7일 치로 들어갔다.
 * 급상승, 스트릭, 수집 우선순위는 이미 날짜 수로 나눠 쓰고 있어서, 순위 계산도 같은 방식으로 맞춘다.
 *
 * 실제 간격이 구간과 같거나 짧으면 그대로 둔다(늘리지 않는다). 짧은 기록을 길게 부풀리면 없는 증가를 만들게 된다.
 */
object GainScale {
    fun toSpan(gain: Int, actualDays: Long, spanDays: Long): Int =
        if (spanDays <= 0 || actualDays <= spanDays) gain
        else (gain.toDouble() * spanDays / actualDays).roundToInt()
}
