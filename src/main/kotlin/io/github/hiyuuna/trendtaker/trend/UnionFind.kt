package io.github.hiyuuna.trendtaker.trend

class UnionFind(size: Int) {
    private val parent = IntArray(size) { it }
    private val rank = IntArray(size)

    fun find(x: Int): Int {
        var root = x
        while (parent[root] != root) root = parent[root]
        var node = x
        while (parent[node] != root) {
            val next = parent[node]
            parent[node] = root
            node = next
        }
        return root
    }

    fun union(a: Int, b: Int): Boolean {
        var rootA = find(a)
        var rootB = find(b)
        if (rootA == rootB) return false
        if (rank[rootA] < rank[rootB]) rootA = rootB.also { rootB = rootA }
        parent[rootB] = rootA
        if (rank[rootA] == rank[rootB]) rank[rootA]++
        return true
    }
}
