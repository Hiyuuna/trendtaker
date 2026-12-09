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
}
