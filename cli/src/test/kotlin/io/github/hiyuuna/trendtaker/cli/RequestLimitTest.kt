package io.github.hiyuuna.trendtaker.cli

import kotlin.test.Test
import kotlin.test.assertEquals

class RequestLimitTest {

    @Test
    fun smallLimitsShareTheWebCache() {
        assertEquals(30, requestLimit(5))
        assertEquals(30, requestLimit(20))
        assertEquals(30, requestLimit(30))
    }

    @Test
    fun largerLimitsAreAskedAsIs() {
        assertEquals(50, requestLimit(50))
    }
}
