package io.github.hiyuuna.trendtaker.cli

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

class BrowserTest {

    @Test
    fun opensSiteWithoutRepo() {
        assertEquals("https://trendtaker.dev", openTarget(null))
    }

    @Test
    fun opensGithubPageForRepo() {
        assertEquals("https://github.com/Hiyuuna/trendtaker", openTarget("Hiyuuna/trendtaker"))
        assertEquals("https://github.com/a-b/c.d_e", openTarget("a-b/c.d_e"))
    }

    @Test
    fun rejectsWrongRepoNames() {
        listOf("trendtaker", "a/b/c", "../etc", "a/b c", "a/b;rm", "https://evil.example", "").forEach {
            assertNull(openTarget(it), it)
        }
    }

    @Test
    fun picksBrowserCommandByOs() {
        val url = "https://trendtaker.dev"
        assertEquals(listOf("open", url), browserCommand(url, "Mac OS X"))
        assertEquals(listOf("rundll32", "url.dll,FileProtocolHandler", url), browserCommand(url, "Windows 11"))
        assertEquals(listOf("xdg-open", url), browserCommand(url, "Linux"))
    }

    @Test
    fun gainUsesLogoTeal() {
        assertSame(tealColor, gainColor)
    }
}
