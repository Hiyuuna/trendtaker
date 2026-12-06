package io.github.hiyuuna.trendtaker.trend

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class UnionFindTest {

    @Test
    fun unionJoinsSetsAndFindReturnsSameRoot() {
        val unionFind = UnionFind(5)

        assertTrue(unionFind.union(0, 1))
        assertTrue(unionFind.union(1, 2))
        assertTrue(unionFind.union(3, 4))

        assertEquals(unionFind.find(0), unionFind.find(2))
        assertEquals(unionFind.find(3), unionFind.find(4))
        assertNotEquals(unionFind.find(0), unionFind.find(3))
    }

    @Test
    fun unionOfSameSetReturnsFalse() {
        val unionFind = UnionFind(3)
        unionFind.union(0, 1)
        unionFind.union(1, 2)

        assertFalse(unionFind.union(0, 2))
    }

    @Test
    fun longChainStaysCorrect() {
        val size = 10_000
        val unionFind = UnionFind(size)
        for (i in 1 until size) unionFind.union(i - 1, i)

        val root = unionFind.find(0)
        assertTrue((0 until size).all { unionFind.find(it) == root })
    }
}
