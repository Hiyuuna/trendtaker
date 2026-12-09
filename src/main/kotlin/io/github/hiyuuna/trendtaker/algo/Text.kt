package io.github.hiyuuna.trendtaker.algo

import kotlin.math.min

/** 검색어 오타 허용과 리포 이름 비교에 쓰는 문자열 알고리즘. */
object Text {

    /**
     * 레벤슈타인 편집 거리. 한 글자 넣기, 빼기, 바꾸기를 몇 번 하면 같아지는지 센다.
     * 동적 계획법으로 O(|a| x |b|) 시간, 행 두 개만 써서 O(|b|) 메모리로 계산한다.
     */
    fun levenshtein(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        var previous = IntArray(b.length + 1) { it }
        var current = IntArray(b.length + 1)
        for (i in 1..a.length) {
            current[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                current[j] = min(min(current[j - 1] + 1, previous[j] + 1), previous[j - 1] + cost)
            }
            val swap = previous
            previous = current
            current = swap
        }
        return previous[b.length]
    }

    /** 오타를 몇 글자까지 봐줄지. 짧은 단어에 오타를 많이 허용하면 엉뚱한 단어가 걸려서 길이에 따라 정한다. */
    fun allowedTypos(word: String): Int = when {
        word.length <= 3 -> 0
        word.length <= 7 -> 1
        else -> 2
    }

    /** 사전 단어 중 검색어와 편집 거리가 허용 범위 안인 것을 가까운 순서로 돌려준다. */
    fun closeMatches(query: String, dictionary: Collection<String>, limit: Int = 5): List<String> {
        val q = query.lowercase()
        val allowed = allowedTypos(q)
        return dictionary.asSequence()
            .map { it to levenshtein(q, it.lowercase()) }
            .filter { it.second <= allowed }
            .sortedWith(compareBy<Pair<String, Int>> { it.second }.thenBy { it.first })
            .take(limit)
            .map { it.first }
            .toList()
    }

    private val MIRROR_SUFFIX = Regex("(-|_|\\.)(mirror|fork|clone|copy|backup)$|\\.git$")
    private val NON_ALNUM = Regex("[^a-z0-9]")

    /** 리포 이름 부분만 소문자로 바꾸고, 미러나 포크임을 뜻하는 꼬리와 기호를 지운다. */
    fun normalizeRepoName(fullName: String): String =
        fullName.substringAfter('/').lowercase().replace(MIRROR_SUFFIX, "").replace(NON_ALNUM, "")

    fun tokens(text: String?): Set<String> =
        text.orEmpty().lowercase().split(Regex("[^a-z0-9가-힣]+")).filter { it.length >= 2 }.toSet()

    /**
     * 중복, 미러 리포 판단. 정규화한 이름이 같고 설명 단어 자카드 유사도가 기준 이상이면 같은 프로젝트로 본다.
     * 이름만 같은 다른 프로젝트(예: 여러 사람이 만든 "awesome-list")를 거르려고 설명도 같이 본다.
     */
    fun isLikelyDuplicate(
        firstName: String, firstDescription: String?,
        secondName: String, secondDescription: String?,
        minDescriptionSimilarity: Double = 0.6,
    ): Boolean {
        if (firstName.equals(secondName, ignoreCase = true)) return false
        if (normalizeRepoName(firstName) != normalizeRepoName(secondName)) return false
        return Similarity.jaccard(tokens(firstDescription), tokens(secondDescription)) >= minDescriptionSimilarity
    }
}

/**
 * 자동완성용 트라이. 글자마다 노드를 따라 내려가서 접두사가 같은 단어를 한 번에 찾는다.
 * 각 단어에 가중치(예: 별 수)를 주고, 접두사로 찾은 단어를 가중치 높은 순서로 돌려준다.
 */
class Trie {
    private class Node {
        val children = HashMap<Char, Node>()
        var word: String? = null
        var weight = 0L
    }

    private val root = Node()

    /** key 경로에 word를 넣는다. 리포 이름(key)으로 찾아도 전체 이름(word)을 돌려주고 싶을 때 둘을 다르게 준다. */
    fun insert(word: String, weight: Long, key: String = word) {
        var node = root
        for (ch in key.lowercase()) node = node.children.getOrPut(ch) { Node() }
        if (node.word == null || weight > node.weight) {
            node.word = word
            node.weight = weight
        }
    }

    fun complete(prefix: String, limit: Int): List<String> {
        var node = root
        for (ch in prefix.lowercase()) node = node.children[ch] ?: return emptyList()
        val found = ArrayList<Node>()
        val stack = ArrayDeque<Node>().apply { addLast(node) }
        while (stack.isNotEmpty()) {
            val current = stack.removeLast()
            if (current.word != null) found += current
            current.children.values.forEach { stack.addLast(it) }
        }
        return found.sortedWith(compareByDescending<Node> { it.weight }.thenBy { it.word })
            .map { it.word!! }
            .distinct()
            .take(limit)
    }
}
