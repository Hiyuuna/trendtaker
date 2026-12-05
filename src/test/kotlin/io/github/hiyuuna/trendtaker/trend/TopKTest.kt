package io.github.hiyuuna.trendtaker.trend

import org.junit.jupiter.api.Test
import kotlin.random.Random
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TopKTest {

    private data class Item(val id: Long, val gained: Int, val stars: Int)

    private val order = compareByDescending<Item> { it.gained }.thenByDescending { it.stars }.thenBy { it.id }

    @Test
    fun matchesFullSortWithTies() {
        val random = Random(42)
        repeat(200) {
            val items = List(random.nextInt(0, 300)) { index ->
                Item(index.toLong(), random.nextInt(0, 10), random.nextInt(0, 5))
            }.shuffled(random)
            for (k in listOf(1, 5, 20, 100, 500)) {
                assertEquals(items.sortedWith(order).take(k), items.topK(k, order))
            }
        }
    }

    @Test
    fun emptyWhenKIsZeroOrListIsEmpty() {
        assertTrue(listOf(Item(1, 1, 1)).topK(0, order).isEmpty())
        assertTrue(emptyList<Item>().topK(10, order).isEmpty())
    }
}
