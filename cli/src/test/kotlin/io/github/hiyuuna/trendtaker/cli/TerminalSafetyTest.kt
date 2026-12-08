package io.github.hiyuuna.trendtaker.cli

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class TerminalSafetyTest {

    @Test
    fun escapeSequenceInDescriptionIsRemoved() {
        val text = fitWidth("clears \u001B[2J screen", 40)

        assertFalse(text.contains('\u001B'))
        assertEquals("clears [2J screen", text)
    }

    @Test
    fun bidiOverrideIsRemoved() {
        assertEquals("abc txt.exe", fitWidth("abc\u202Etxt.exe", 40))
    }

    @Test
    fun wrappedCardTextHasNoControlCharacters() {
        val lines = wrap("title\u0007 with bell \u001B]8;;https://evil\u0007link", 20)

        assertFalse(lines.any { line -> line.any { it.isISOControl() } })
    }

    @Test
    fun onlyControlCharactersBecomeDash() {
        assertEquals("-", fitWidth("\u001B\u0007", 10))
    }

    @Test
    fun koreanTextIsKept() {
        assertEquals("한글 설명", fitWidth("한글 설명", 20))
    }
}
