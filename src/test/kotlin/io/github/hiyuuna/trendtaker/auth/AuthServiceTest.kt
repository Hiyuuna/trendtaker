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
import kotlin.test.assertNotNull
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
    fun addingFromAStaleDeviceDoesNotDropWhatAnotherDeviceSaved() {
        // 기기 B는 목록이 비어 있을 때 화면을 열어 뒀다. 그 뒤 기기 A가 하나를 담고 메모를 달았다.
        val account = authService.accountOf(signup("two-devices"), now)!!
        assertEquals(SavedChange.DONE, authService.addSavedRepo(account, "octo/from-a", now))
        assertTrue(authService.setNote(account, "octo/from-a", "A에서 단 메모"))

        // B가 자기가 담은 것 하나만 보낸다. 목록 전체를 보내던 때는 여기서 A의 리포와 메모가 지워졌다.
        assertEquals(SavedChange.DONE, authService.addSavedRepo(account, "octo/from-b", now.plusSeconds(60)))

        assertEquals(listOf("octo/from-b", "octo/from-a"), authService.savedRepos(account))
        assertEquals(mapOf("octo/from-a" to "A에서 단 메모"), authService.savedNotes(account))
    }

    @Test
    fun savingOneRepoChecksNameAndLimitAndKeepsFirstSavedTime() {
        val account = authService.accountOf(signup("save-one"), now)!!

        assertEquals(SavedChange.INVALID, authService.addSavedRepo(account, "not a repo name", now))
        assertEquals(SavedChange.DONE, authService.addSavedRepo(account, "octo/one", now))
        // 다시 담아도 처음 담은 날짜가 바뀌지 않는다(목록 순서가 뒤바뀌지 않는다).
        assertEquals(SavedChange.DONE, authService.addSavedRepo(account, "octo/two", now.plusSeconds(60)))
        assertEquals(SavedChange.DONE, authService.addSavedRepo(account, "OCTO/one", now.plusSeconds(120)))
        assertEquals(listOf("octo/two", "octo/one"), authService.savedRepos(account))

        authService.removeSavedRepo(account, "octo/one")
        authService.removeSavedRepo(account, "octo/never-saved")
        assertEquals(listOf("octo/two"), authService.savedRepos(account))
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
    fun wrongPasswordsOnAccountDeletionAreLimitedLikeLogin() {
        // 탈퇴 확인 창에서도 다섯 번 틀리면 막힌다. 막힌 동안에는 맞는 비밀번호로도 지워지지 않는다.
        val token = signup("delete-limit")
        val account = authService.accountOf(token, now)!!
        repeat(5) { assertFalse(authService.deleteAccount(account, "wrong password here!!")) }

        assertFalse(authService.deleteAccount(account, password))
        assertNotNull(authService.accountOf(token, now))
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

    @Test
    fun namesThatCannotExistAreCountedOnlyByIp() {
        val long = "x".repeat(60_000)
        repeat(30) { assertEquals(LoginResult.Failed, authService.login(long, password, "10.0.5.1", now)) }

        // 아이디로는 막히지 않고(기억하지 않고), 같은 IP의 실패 횟수로만 막힌다.
        assertEquals(LoginResult.TooManyAttempts, authService.login(long, password, "10.0.5.1", now))
        assertEquals(LoginResult.Failed, authService.login(long, password, "10.0.5.2", now))
    }

    @Test
    fun successfulLoginsDoNotUseUpAttempts() {
        signup("often-here")

        repeat(8) { assertIs<LoginResult.Success>(authService.login("often-here", password, "10.0.6.1", now)) }
    }

    @Test
    fun onlyRecentSessionsAreKept() {
        val first = signup("many-logins")
        var last = first
        repeat(AuthService.MAX_SESSIONS + 2) { i ->
            val result = authService.login("many-logins", password, "10.0.7.1", now.plusSeconds(i + 1L))
            last = assertIs<LoginResult.Success>(result).token
        }

        val account = assertNotNull(authService.accountOf(last, now.plusSeconds(100)))
        assertEquals(AuthService.MAX_SESSIONS, authService.sessions(account, last, now.plusSeconds(100)).size)
        assertNull(authService.accountOf(first, now.plusSeconds(100)))
    }

    @Test
    fun passwordAlreadyChangedElsewhereIsNotOverwritten() {
        val token = signup("two-devices")
        val seenByBoth = assertNotNull(authService.accountOf(token, now))

        assertEquals(PasswordChangeResult.Changed, authService.changePassword(seenByBoth, password, "$password one", token, now))
        // 두 번째 기기는 바뀌기 전에 읽은 계정으로 같은 일을 한다.
        assertEquals(PasswordChangeResult.WrongPassword, authService.changePassword(seenByBoth, password, "$password two", token, now))
        assertIs<LoginResult.Success>(authService.login("two-devices", "$password one", "10.0.8.1", now))
    }
}
