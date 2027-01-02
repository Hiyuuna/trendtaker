package io.github.hiyuuna.trendtaker.auth

import io.github.hiyuuna.trendtaker.repo.RepoName
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Service
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.Duration
import java.time.Instant
import java.util.Base64

sealed interface SignupResult {
    data class Created(val token: String) : SignupResult
    data object InvalidUsername : SignupResult
    data class WeakPassword(val problem: PasswordProblem) : SignupResult
    data object Taken : SignupResult
    data object TooManyAttempts : SignupResult
}

sealed interface PasswordChangeResult {
    data object Changed : PasswordChangeResult
    data object WrongPassword : PasswordChangeResult
    data class WeakPassword(val problem: PasswordProblem) : PasswordChangeResult
    data object SameAsBefore : PasswordChangeResult
    data object TooManyAttempts : PasswordChangeResult
}

enum class SavedChange { DONE, INVALID, FULL }

data class SessionInfo(val id: Long, val createdAt: Instant, val lastUsedAt: Instant?, val current: Boolean)

sealed interface LoginResult {
    data class Success(val token: String) : LoginResult
    data object Failed : LoginResult
    data object TooManyAttempts : LoginResult
}

/**
 * 가입, 로그인, 로그아웃, 탈퇴와 담은 리포 동기화.
 * 로그인 토큰은 256비트 무작위 값이고, 브라우저 쿠키에만 원문이 있다. 서버는 SHA-256 해시만 저장한다.
 */
@Service
class AuthService(
    private val store: AuthStore,
    private val passwords: Passwords,
    @Value("\${auth.password-min-length:15}") private val minPasswordLength: Int = 15,
    @Value("\${auth.session-days:30}") sessionDays: Long = 30,
) {
    private val random = SecureRandom()
    private val sessionLength = Duration.ofDays(sessionDays)

    // 봇이 계정을 대량으로 만들지 못하게 IP당 가입 횟수를 제한한다. 다계정 자체는 막지 않는다.
    private val signupsPerIp = AttemptLimiter(limit = 5, window = Duration.ofHours(1))
    // 한 아이디에 비밀번호를 계속 대입하지 못하게 5번 틀리면 15분 동안 막는다.
    private val failuresPerUsername = AttemptLimiter(limit = 5, window = Duration.ofMinutes(15))
    // 여러 아이디를 돌아가며 대입하는 것도 막으려고 IP당 실패 횟수도 센다.
    private val failuresPerIp = AttemptLimiter(limit = 30, window = Duration.ofMinutes(15))

    val passwordMinLength: Int get() = minPasswordLength

    fun signup(rawUsername: String, password: String, ip: String, now: Instant = Instant.now()): SignupResult {
        if (signupsPerIp.isBlocked(ip)) return SignupResult.TooManyAttempts
        val username = Username.normalize(rawUsername)
        if (!Username.isValid(username)) return SignupResult.InvalidUsername
        PasswordPolicy.problem(username, password, minPasswordLength)?.let { return SignupResult.WeakPassword(it) }
        if (!signupsPerIp.tryTake(ip)) return SignupResult.TooManyAttempts
        val id = store.createAccount(username, passwords.hash(password), now) ?: return SignupResult.Taken
        return SignupResult.Created(newSession(id, now))
    }

    fun login(rawUsername: String, password: String, ip: String, now: Instant = Instant.now()): LoginResult {
        val username = Username.normalize(rawUsername)
        if (password.length > PasswordPolicy.MAX_LENGTH * 2) return LoginResult.Failed
        // 가입할 수 없는 모양의 아이디는 계정이 없다. 횟수도 세지 않는다. 받은 문자열을 그대로 기억하면
        // 아주 긴 아이디를 계속 보내서 힙을 채울 수 있다. 걸리는 시간은 다른 실패와 같게 해시를 한 번 계산한다.
        val known = username.takeIf(Username::isValid)
        if (!failuresPerIp.tryTake(ip)) return LoginResult.TooManyAttempts
        if (known != null && !failuresPerUsername.tryTake(known)) {
            failuresPerIp.giveBack(ip)
            return LoginResult.TooManyAttempts
        }
        val account = known?.let(store::findByUsername)
        // 없는 아이디여도 해시를 한 번 계산해서, 응답 시간으로 아이디가 있는지 알 수 없게 한다.
        val matched = try {
            passwords.matches(password, account?.passwordHash)
        } catch (e: Exception) {
            // 몰려서 확인하지 못한 것은 틀린 것이 아니다.
            failuresPerIp.giveBack(ip)
            known?.let(failuresPerUsername::giveBack)
            throw e
        }
        if (!matched || account == null) return LoginResult.Failed
        failuresPerIp.giveBack(ip)
        failuresPerUsername.reset(username)
        val upgraded = if (passwords.needsUpgrade(account.passwordHash)) passwords.hash(password) else null
        store.recordLogin(account.id, now, upgraded)
        return LoginResult.Success(newSession(account.id, now))
    }

    fun accountOf(token: String?, now: Instant = Instant.now()): Account? {
        val hash = token?.let(::hashToken) ?: return null
        val account = store.findSessionAccount(hash, now) ?: return null
        store.touchSession(hash, now)
        return account
    }

    /** 로그인된 기기 목록. 지금 요청한 기기를 표시한다. */
    fun sessions(account: Account, currentToken: String?, now: Instant = Instant.now()): List<SessionInfo> {
        val current = currentToken?.let(::hashToken)
        return store.sessions(account.id, now).map { row ->
            SessionInfo(row.id, row.createdAt, row.lastUsedAt, current != null && row.tokenHash.contentEquals(current))
        }
    }

    /** 다른 사람의 세션 번호를 넣어도 지워지지 않는다. 지웠으면 true. */
    fun revokeSession(account: Account, sessionId: Long): Boolean = store.deleteSessionById(account.id, sessionId) > 0

    fun revokeOtherSessions(account: Account, currentToken: String?): Int =
        store.deleteOtherSessions(account.id, currentToken?.let(::hashToken))

    /**
     * 현재 비밀번호를 확인하고 바꾼다. 틀린 횟수는 로그인과 같은 제한을 쓴다(훔친 세션으로 비밀번호를 대입하지 못하게).
     * 바꾸면 지금 기기를 빼고 모두 로그아웃시킨다. 비밀번호가 새서 바꾸는 경우가 많기 때문이다.
     */
    fun changePassword(
        account: Account,
        currentPassword: String,
        newPassword: String,
        currentToken: String?,
        now: Instant = Instant.now(),
    ): PasswordChangeResult {
        val confirmed = confirmPassword(account, currentPassword) ?: return PasswordChangeResult.TooManyAttempts
        if (!confirmed) return PasswordChangeResult.WrongPassword
        if (newPassword == currentPassword) return PasswordChangeResult.SameAsBefore
        PasswordPolicy.problem(account.username, newPassword, minPasswordLength)?.let { return PasswordChangeResult.WeakPassword(it) }
        // 확인하는 동안 다른 기기에서 먼저 바꿨으면 지금 알고 있는 비밀번호는 옛것이다.
        if (!store.changePassword(account.id, account.passwordHash, passwords.hash(newPassword), now)) return PasswordChangeResult.WrongPassword
        store.deleteOtherSessions(account.id, currentToken?.let(::hashToken))
        return PasswordChangeResult.Changed
    }

    fun logout(token: String?) {
        token?.let(::hashToken)?.let(store::deleteSession)
    }

    /**
     * 비밀번호를 한 번 더 확인하고 계정과 담은 리포를 바로 지운다.
     * 틀린 횟수는 로그인, 비밀번호 바꾸기와 같은 제한을 쓴다. 여기만 제한이 없으면 훔친 세션으로
     * 이 확인 창에 비밀번호를 끝없이 대입할 수 있다. 막힌 동안에는 맞는 비밀번호도 받지 않는다.
     */
    fun deleteAccount(account: Account, password: String): Boolean {
        if (confirmPassword(account, password) != true) return false
        store.deleteAccount(account.id)
        failuresPerUsername.reset(account.username)
        return true
    }

    /** 로그인한 사람의 비밀번호를 한 번 더 확인한다. 틀린 횟수를 다 썼으면 확인하지 않고 null. */
    private fun confirmPassword(account: Account, password: String): Boolean? {
        if (!failuresPerUsername.tryTake(account.username)) return null
        val matched = try {
            passwords.matches(password, account.passwordHash)
        } catch (e: Exception) {
            failuresPerUsername.giveBack(account.username)
            throw e
        }
        if (matched) failuresPerUsername.giveBack(account.username)
        return matched
    }

    fun savedRepos(account: Account): List<String> = store.savedRepos(account.id)

    fun savedNotes(account: Account): Map<String, String> = store.savedNotes(account.id)

    /**
     * 담은 리포에 나만 보는 메모를 단다. 빈 메모는 지운다. 너무 길거나 담지 않은 리포면 false.
     * 메모는 화면에서 글자 그대로만 보여 주므로 HTML을 따로 거르지 않는다.
     */
    fun setNote(account: Account, fullName: String, note: String?): Boolean {
        val text = note?.trim()?.takeIf { it.isNotEmpty() }
        if (text != null && text.codePointCount(0, text.length) > MAX_NOTE) return false
        return store.setNote(account.id, fullName.trim(), text) > 0
    }

    /** 잘못된 이름과 중복을 빼고 앞에서부터 최대 개수까지만 저장한다. 저장한 목록을 돌려준다. */
    fun replaceSavedRepos(account: Account, names: List<String>, now: Instant = Instant.now()): List<String> {
        val valid = names.map { it.trim() }
            .filter { name -> name.split("/").let { it.size == 2 && RepoName.isPlausible(it[0], it[1]) } }
            .distinctBy { it.lowercase() }
            .take(MAX_SAVED)
        store.replaceSavedRepos(account.id, valid, now)
        return store.savedRepos(account.id)
    }

    /**
     * 리포 하나를 담거나 뺀다. 화면은 바뀐 것만 이 방법으로 보낸다.
     *
     * 예전에는 화면이 담을 때마다 목록 전체를 보내고(replaceSavedRepos) 서버가 거기 없는 리포를 지웠다.
     * 그러면 기기 A에서 담은 뒤, 그 전부터 열려 있던 기기 B에서 하나를 담는 순간 B의 옛 목록이 A에서 담은 리포를 지운다.
     * 메모도 같은 행이라 같이 사라졌다. 하나씩 담고 빼면 다른 기기에서 바꾼 것은 건드리지 않는다.
     */
    fun addSavedRepo(account: Account, fullName: String, now: Instant = Instant.now()): SavedChange {
        val name = fullName.trim()
        if (!name.split("/").let { it.size == 2 && RepoName.isPlausible(it[0], it[1]) }) return SavedChange.INVALID
        return if (store.addSavedRepo(account.id, name, MAX_SAVED, now)) SavedChange.DONE else SavedChange.FULL
    }

    /** 담지 않은 리포를 빼 달라고 해도 결과는 같으므로 성공으로 본다. */
    fun removeSavedRepo(account: Account, fullName: String) {
        store.removeSavedRepo(account.id, fullName.trim())
    }

    fun deleteExpiredSessions(now: Instant = Instant.now()): Int = store.deleteExpiredSessions(now)

    private fun newSession(userId: Long, now: Instant): String {
        val bytes = ByteArray(TOKEN_BYTES).also(random::nextBytes)
        val token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
        store.createSession(hashToken(token), userId, now, now.plus(sessionLength))
        store.keepRecentSessions(userId, MAX_SESSIONS)
        return token
    }

    companion object {
        const val TOKEN_BYTES = 32
        const val MAX_SAVED = 200
        const val MAX_SESSIONS = 20
        const val MAX_NOTE = 500

        fun hashToken(token: String): ByteArray =
            MessageDigest.getInstance("SHA-256").digest(token.toByteArray(Charsets.US_ASCII))
    }
}
