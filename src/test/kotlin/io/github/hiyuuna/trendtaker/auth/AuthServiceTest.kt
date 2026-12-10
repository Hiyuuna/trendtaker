package io.github.hiyuuna.trendtaker.auth

import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

@SpringBootTest
@Transactional
class AuthServiceTest {

    @Autowired
    lateinit var authService: AuthService

    @Autowired
    lateinit var jdbc: JdbcTemplate

    private val password = "blue river under old bridge"

    companion object {
        private val ips = java.util.concurrent.atomic.AtomicInteger()
    }
    private val now = Instant.parse("2099-03-01T00:00:00Z")

    // 가입 횟수 제한이 IP마다 걸려서, 테스트끼리 영향을 주지 않게 매번 다른 IP를 쓴다.
    private fun signup(username: String, ip: String = "10.200.0.${ips.incrementAndGet()}"): String {
        val result = authService.signup(username, password, ip, now)
        assertIs<SignupResult.Created>(result)
        return result.token
    }

    @Test
    fun signupStoresOnlyHashesNotPasswordOrToken() {
        val token = signup("Hash-Check")

        val hash = jdbc.queryForObject("SELECT password_hash FROM users WHERE username = 'hash-check'", String::class.java)!!
        assertTrue(hash.startsWith("\$argon2id\$"))
        assertFalse(hash.contains(password))
        val stored = jdbc.queryForList("SELECT token_hash FROM sessions", ByteArray::class.java)
        assertTrue(stored.none { it.contentEquals(token.toByteArray()) })
        assertTrue(stored.any { it.contentEquals(AuthService.hashToken(token)) })
    }

    @Test
    fun sameUsernameInAnyCaseIsTaken() {
        signup("taken-name")

        assertEquals(SignupResult.Taken, authService.signup("TAKEN-NAME", password, "10.0.0.2", now))
    }

    @Test
    fun loginWithRightPasswordGivesNewSession() {
        val first = signup("login-ok")

        val result = authService.login("Login-OK", password, "10.0.0.3", now)

        assertIs<LoginResult.Success>(result)
        assertNotEquals(first, result.token)
        assertEquals("login-ok", authService.accountOf(result.token, now)?.username)
    }

    @Test
    fun wrongPasswordAndUnknownUserGiveTheSameAnswer() {
        signup("same-answer")

        assertEquals(LoginResult.Failed, authService.login("same-answer", "wrong password here!!", "10.0.0.4", now))
        assertEquals(LoginResult.Failed, authService.login("nobody-here", "wrong password here!!", "10.0.0.4", now))
    }

    @Test
    fun fiveFailuresLockTheUsername() {
        signup("lock-me")
        repeat(5) { authService.login("lock-me", "wrong password here!!", "10.0.1.$it", now) }

        assertEquals(LoginResult.TooManyAttempts, authService.login("lock-me", password, "10.0.2.1", now))
    }

    @Test
    fun signupsFromOneIpAreLimited() {
        repeat(5) { signup("many-$it", ip = "10.9.9.9") }

        assertEquals(SignupResult.TooManyAttempts, authService.signup("many-6", password, "10.9.9.9", now))
    }

    @Test
    fun expiredOrLoggedOutTokenIsRejected() {
        val token = signup("expire-me")

        assertNull(authService.accountOf(token, now.plusSeconds(31L * 24 * 3600)))
        authService.logout(token)
        assertNull(authService.accountOf(token, now))
    }

    @Test
    fun savedReposAreReplacedAndKeepFirstSavedTime() {
        val account = authService.accountOf(signup("saver"), now)!!

        authService.replaceSavedRepos(account, listOf("octo/one", "octo/two", "not a repo", "Octo/One"), now)
        val result = authService.replaceSavedRepos(account, listOf("octo/three", "octo/one"), now.plusSeconds(60))

        assertEquals(listOf("octo/three", "octo/one"), result)
    }

    @Test
    fun deletingAccountRemovesSessionsAndSavedRepos() {
        val token = signup("delete-me")
        val account = authService.accountOf(token, now)!!
        authService.replaceSavedRepos(account, listOf("octo/one"), now)

        assertFalse(authService.deleteAccount(account, "wrong password here!!"))
        assertTrue(authService.deleteAccount(account, password))

        assertNull(authService.accountOf(token, now))
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM saved_repos WHERE user_id = ?", Int::class.java, account.id))
    }

    @Test
    fun changingPasswordNeedsCurrentPasswordAndLogsOutOtherDevices() {
        val here = signup("change-pw")
        val elsewhere = (authService.login("change-pw", password, "10.3.0.1", now) as LoginResult.Success).token
        val account = authService.accountOf(here, now)!!
        val newPassword = "green lake behind the hill"

        assertEquals(PasswordChangeResult.WrongPassword, authService.changePassword(account, "wrong password here!!", newPassword, here, now))
        assertEquals(PasswordChangeResult.SameAsBefore, authService.changePassword(account, password, password, here, now))
        assertIs<PasswordChangeResult.WeakPassword>(authService.changePassword(account, password, "short", here, now))
        assertEquals(PasswordChangeResult.Changed, authService.changePassword(account, password, newPassword, here, now))

        assertEquals("change-pw", authService.accountOf(here, now)?.username)
        assertNull(authService.accountOf(elsewhere, now))
        assertEquals(LoginResult.Failed, authService.login("change-pw", password, "10.3.0.2", now))
        assertIs<LoginResult.Success>(authService.login("change-pw", newPassword, "10.3.0.3", now))
    }

    @Test
    fun sessionListMarksCurrentDeviceAndOnlyOwnerCanRevoke() {
        val mine = signup("devices-a")
        val other = (authService.login("devices-a", password, "10.4.0.1", now) as LoginResult.Success).token
        val stranger = authService.accountOf(signup("devices-b"), now)!!
        val account = authService.accountOf(mine, now)!!

        val sessions = authService.sessions(account, mine, now)
        assertEquals(2, sessions.size)
        assertEquals(1, sessions.count { it.current })
        val otherId = sessions.single { !it.current }.id

        assertFalse(authService.revokeSession(stranger, otherId))
        assertTrue(authService.revokeSession(account, otherId))
        assertNull(authService.accountOf(other, now))
    }

    @Test
    fun revokingOthersKeepsOnlyThisDevice() {
        val mine = signup("devices-c")
        repeat(2) { authService.login("devices-c", password, "10.5.0.$it", now) }
        val account = authService.accountOf(mine, now)!!

        assertEquals(2, authService.revokeOtherSessions(account, mine))

        assertEquals(listOf(true), authService.sessions(account, mine, now).map { it.current })
    }

    @Test
    fun notesBelongToSavedReposOnly() {
        val account = authService.accountOf(signup("note-owner"), now)!!
        authService.replaceSavedRepos(account, listOf("octo/noted", "octo/plain"), now)

        assertTrue(authService.setNote(account, "octo/noted", "  회사 프로젝트에 써 볼 것  "))
        assertFalse(authService.setNote(account, "octo/not-saved", "담지 않은 리포"))
        assertFalse(authService.setNote(account, "octo/plain", "가".repeat(501)))
        assertEquals(mapOf("octo/noted" to "회사 프로젝트에 써 볼 것"), authService.savedNotes(account))

        authService.replaceSavedRepos(account, listOf("octo/plain"), now)
        assertEquals(emptyMap(), authService.savedNotes(account))
    }
}
