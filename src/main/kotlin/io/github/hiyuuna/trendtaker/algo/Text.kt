package io.github.hiyuuna.trendtaker.algo

import java.util.PriorityQueue
import kotlin.math.abs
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

    /**
     * 편집 거리가 max 이하일 때만 그 값을, 넘으면 null을 돌려준다. 오타 교정은 거리가 0~2인 단어만 찾으므로
     * 끝까지 다 계산할 필요가 없다. 길이 차이가 max보다 크면 표를 만들지 않고 넘기고(거리는 길이 차이 이상),
     * 한 줄을 채운 뒤 그 줄의 최솟값이 max를 넘으면 멈춘다(아래 줄의 값은 위 줄 최솟값보다 작아지지 않는다).
     */
    fun levenshteinWithin(a: String, b: String, max: Int): Int? {
        if (abs(a.length - b.length) > max) return null
        if (a == b) return 0
        if (a.isEmpty() || b.isEmpty()) return maxOf(a.length, b.length).takeIf { it <= max }
        var previous = IntArray(b.length + 1) { it }
        var current = IntArray(b.length + 1)
        for (i in 1..a.length) {
            current[0] = i
            var rowMin = current[0]
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                current[j] = min(min(current[j - 1] + 1, previous[j] + 1), previous[j - 1] + cost)
                if (current[j] < rowMin) rowMin = current[j]
            }
            if (rowMin > max) return null
            val swap = previous
            previous = current
            current = swap
        }
        return previous[b.length].takeIf { it <= max }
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
            .mapNotNull { word -> levenshteinWithin(q, word.lowercase(), allowed)?.let { word to it } }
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
 *
 * 자식은 노드마다 HashMap을 두지 않고 첫 자식과 다음 형제로 잇는다. 리포 이름은 앞 몇 글자만 지나면 대부분 외길이라
 * 자식이 하나뿐인 노드가 수십만 개인데, 노드마다 빈 표를 만들면 이름 1만 개에 수십 MB가 든다.
 */
class Trie {
    private class Node(val char: Char) {
        var firstChild: Node? = null
        var nextSibling: Node? = null
        var word: String? = null
        var weight = 0L
        // 이 노드 아래(자기 포함)에 있는 단어 중 가장 큰 가중치. 아래를 다 뒤지지 않고 상한으로 쓴다.
        var best = Long.MIN_VALUE

        fun child(ch: Char): Node? {
            var node = firstChild
            while (node != null && node.char != ch) node = node.nextSibling
            return node
        }

        fun childOrNew(ch: Char): Node = child(ch) ?: Node(ch).also {
            it.nextSibling = firstChild
            firstChild = it
        }
    }

    private val root = Node('\u0000')

    /** key 경로에 word를 넣는다. 리포 이름(key)으로 찾아도 전체 이름(word)을 돌려주고 싶을 때 둘을 다르게 준다. */
    fun insert(word: String, weight: Long, key: String = word) {
        var node = root
        node.best = maxOf(node.best, weight)
        for (ch in key.lowercase()) {
            node = node.childOrNew(ch)
            node.best = maxOf(node.best, weight)
        }
        if (node.word == null || weight > node.weight) {
            node.word = word
            node.weight = weight
        }
    }

    /**
     * 접두어 아래 단어를 가중치 큰 순서(같으면 이름 순)로 limit개 돌려준다.
     * 예전에는 접두어 아래를 모두 모아 정렬했는데(짧은 접두어면 수천 개), 지금은 노드마다 적어 둔 최댓값(best)을
     * 상한으로 써서 큰 것부터 꺼낸다(분기 한정). 상한이 같으면 하위 트리를 먼저 펼쳐서, 같은 가중치 단어가
     * 모두 큐에 들어온 뒤 이름 순으로 나오게 한다. 그래서 결과는 전부 모아 정렬했을 때와 같다.
     */
    fun complete(prefix: String, limit: Int): List<String> {
        var node = root
        for (ch in prefix.lowercase()) node = node.child(ch) ?: return emptyList()
        if (limit <= 0 || node.best == Long.MIN_VALUE) return emptyList()
        val queue = PriorityQueue(
            compareByDescending<Entry> { it.bound }.thenBy { it.word != null }.thenBy { it.word },
        )
        queue.add(Entry(node.best, node, null))
        val result = LinkedHashSet<String>()
        while (queue.isNotEmpty() && result.size < limit) {
            val entry = queue.poll()
            if (entry.word != null) {
                result += entry.word
                continue
            }
            val current = entry.node
            current.word?.let { queue.add(Entry(current.weight, current, it)) }
            var child = current.firstChild
            while (child != null) {
                queue.add(Entry(child.best, child, null))
                child = child.nextSibling
            }
        }
        return result.toList()
    }

    private class Entry(val bound: Long, val node: Node, val word: String?)
}
