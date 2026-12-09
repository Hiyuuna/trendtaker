package io.github.hiyuuna.trendtaker.auth

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AccountRulesTest {

    @Test
    fun longPassphraseWithoutMixedCharactersIsAccepted() {
        assertNull(PasswordPolicy.problem("octocat", "blue river under old bridge", 15))
    }

    @Test
    fun lengthIsCountedInCharactersNotBytes() {
        // 한글은 UTF-8로 한 글자에 3바이트지만 한 글자로 센다.
        assertNull(PasswordPolicy.problem("octocat", "가나다라마바사아자차카타파하가", 15))
        assertEquals(PasswordProblem.TOO_SHORT, PasswordPolicy.problem("octocat", "가나다라마바사아자차카타파하", 15))
    }

    @Test
    fun shortTooLongSimpleAndCommonPasswordsAreRejected() {
        assertEquals(PasswordProblem.TOO_SHORT, PasswordPolicy.problem("octocat", "short pass", 15))
        assertEquals(PasswordProblem.TOO_LONG, PasswordPolicy.problem("octocat", "a b c d ".repeat(20), 15))
        assertEquals(PasswordProblem.TOO_SIMPLE, PasswordPolicy.problem("octocat", "abababababababab", 15))
        assertEquals(PasswordProblem.COMMON, PasswordPolicy.problem("octocat", "QwertyuiopAsdfgh", 15))
    }

    @Test
    fun passwordContainingUsernameIsRejected() {
        assertEquals(PasswordProblem.CONTAINS_USERNAME, PasswordPolicy.problem("octocat", "my name is OctoCat ok", 15))
    }

    @Test
    fun usernamesAreLowercaseAndLimited() {
        assertEquals("octo_cat", Username.normalize("  Octo_Cat "))
        assertTrue(Username.isValid("octo-cat_1"))
        assertFalse(Username.isValid("ab"))
        assertFalse(Username.isValid("_octocat"))
        assertFalse(Username.isValid("octo cat"))
        assertFalse(Username.isValid("a".repeat(21)))
        assertFalse(Username.isValid("admin"))
    }
}
