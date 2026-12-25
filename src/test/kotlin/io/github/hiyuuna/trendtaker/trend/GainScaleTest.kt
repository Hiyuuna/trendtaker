package io.github.hiyuuna.trendtaker.trend

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

class GainScaleTest {

    @Test
    fun gainOverLongerGapIsCutToTheSpan() {
        // 8일 동안 +40은 7일 기준 35, 8일 동안 +400은 하루 기준 50이다.
        assertEquals(35, GainScale.toSpan(40, actualDays = 8, spanDays = 7))
        assertEquals(50, GainScale.toSpan(400, actualDays = 8, spanDays = 1))
    }

    @Test
    fun gainWithinTheSpanIsKept() {
        assertEquals(30, GainScale.toSpan(30, actualDays = 7, spanDays = 7))
        // 기록이 구간보다 짧아도 늘리지 않는다. 3일 동안 +30을 7일 치 70으로 부풀리면 없는 증가를 만든다.
        assertEquals(30, GainScale.toSpan(30, actualDays = 3, spanDays = 7))
    }

    @Test
    fun lossIsScaledTheSameWay() {
        assertEquals(-2, GainScale.toSpan(-16, actualDays = 8, spanDays = 1))
    }

    @Test
    fun smallGainOverLongGapRoundsToZero() {
        assertEquals(0, GainScale.toSpan(3, actualDays = 8, spanDays = 1))
    }

    @Test
    fun zeroSpanLeavesTheGainAsIs() {
        assertEquals(12, GainScale.toSpan(12, actualDays = 5, spanDays = 0))
    }
}
