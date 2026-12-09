package io.github.hiyuuna.trendtaker.algo

/** 토픽 집합처럼 "무엇을 가졌는가"로 비슷한 리포를 찾는다. */
object Similarity {

    /** 자카드 유사도: 교집합 크기 / 합집합 크기. 둘 다 비면 0으로 본다. */
    fun <T> jaccard(a: Set<T>, b: Set<T>): Double {
        if (a.isEmpty() && b.isEmpty()) return 0.0
        val intersection = a.count { it in b }
        return intersection.toDouble() / (a.size + b.size - intersection)
    }

    /** 기준 집합과 자카드 유사도가 높은 순서로 k개를 고른다. 유사도 0은 빼고, 같으면 키 순서로 정한다. */
    fun <K : Comparable<K>, T> mostSimilar(target: Set<T>, candidates: Map<K, Set<T>>, k: Int): List<Pair<K, Double>> =
        candidates.map { (key, set) -> key to jaccard(target, set) }
            .filter { it.second > 0.0 }
            .sortedWith(compareByDescending<Pair<K, Double>> { it.second }.thenBy { it.first })
            .take(k)
}
