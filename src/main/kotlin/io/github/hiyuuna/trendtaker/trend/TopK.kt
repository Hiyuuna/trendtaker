package io.github.hiyuuna.trendtaker.trend

import java.util.PriorityQueue

fun <T> List<T>.topK(k: Int, order: Comparator<in T>): List<T> {
    if (k <= 0 || isEmpty()) return emptyList()
    val heap = PriorityQueue<T>(minOf(k, size) + 1, order.reversed())
    for (item in this) {
        heap.offer(item)
        if (heap.size > k) heap.poll()
    }
    val result = ArrayList<T>(heap.size)
    while (heap.isNotEmpty()) result.add(heap.poll())
    result.reverse()
    return result
}
