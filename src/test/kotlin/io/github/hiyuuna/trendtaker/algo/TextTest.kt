package io.github.hiyuuna.trendtaker.algo

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TextTest {

    @Test
    fun levenshteinClassicExample() {
        assertEquals(3, Text.levenshtein("kitten", "sitting"))
        assertEquals(0, Text.levenshtein("rust", "rust"))
        assertEquals(4, Text.levenshtein("", "rust"))
    }

    @Test
    fun typosAreForgivenByWordLength() {
        val dictionary = listOf("kubernetes", "react", "redux", "rust", "vector")

        assertEquals(listOf("kubernetes"), Text.closeMatches("kubernets", dictionary))
        assertEquals(listOf("react"), Text.closeMatches("reakt", dictionary))
        assertEquals(emptyList(), Text.closeMatches("rst", dictionary))
    }

    @Test
    fun trieCompletesByWeight() {
        val trie = Trie().apply {
            insert("react", 100)
            insert("redux", 50)
            insert("rust", 80)
            insert("React-Native", 70)
        }

        assertEquals(listOf("react", "React-Native", "redux"), trie.complete("re", 5))
        assertEquals(emptyList(), trie.complete("zz", 5))
    }

    @Test
    fun trieFindsFullNameByRepoName() {
        val trie = Trie().apply {
            insert("facebook/react", 230_000)
            insert("facebook/react", 230_000, key = "react")
            insert("denoland/deno", 100_000)
            insert("denoland/deno", 100_000, key = "deno")
        }

        assertEquals(listOf("facebook/react"), trie.complete("rea", 5))
        assertEquals(listOf("denoland/deno"), trie.complete("den", 5))
    }

    @Test
    fun mirrorWithSameDescriptionIsDuplicate() {
        assertEquals("react", Text.normalizeRepoName("someone/React-Mirror"))
        assertTrue(
            Text.isLikelyDuplicate(
                "facebook/react", "The library for web and native user interfaces",
                "someone/react-mirror", "The library for web and native user interfaces mirror",
            ),
        )
    }

    @Test
    fun sameNameDifferentProjectIsNotDuplicate() {
        assertFalse(
            Text.isLikelyDuplicate(
                "alice/awesome-list", "Curated list of Rust crates",
                "bob/awesome-list", "Photos of my cat",
            ),
        )
    }

    @Test
    fun `범위 안 편집 거리는 전체 계산과 같고, 넘으면 null`() {
        val words = listOf("", "a", "rust", "rusty", "trust", "kitten", "sitting", "kubernetes", "kubernets", "react", "reakt", "가나다")
        for (a in words) for (b in words) for (max in 0..3) {
            val full = Text.levenshtein(a, b)
            assertEquals(if (full <= max) full else null, Text.levenshteinWithin(a, b, max), "$a/$b/$max")
        }
    }

    @Test
    fun `자동완성은 전부 모아 정렬한 결과와 같다`() {
        val random = kotlin.random.Random(1)
        val words = (1..2000).map { i -> (1..random.nextInt(1, 7)).map { 'a' + random.nextInt(3) }.joinToString("") + "/$i" }
        val weights = words.associateWith { random.nextLong(0, 50) }
        val trie = Trie().apply { words.forEach { insert(it, weights.getValue(it)) } }
        for (prefix in listOf("", "a", "ab", "bca", "c", "aaaa")) for (limit in listOf(1, 5, 30)) {
            val expected = words.filter { it.startsWith(prefix) }
                .sortedWith(compareByDescending<String> { weights.getValue(it) }.thenBy { it })
                .take(limit)
            assertEquals(expected, trie.complete(prefix, limit), "$prefix/$limit")
        }
    }
}
