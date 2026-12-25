package io.github.hiyuuna.trendtaker.auth

import jakarta.servlet.http.HttpServletRequest
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.http.CacheControl
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseCookie
import org.springframework.http.ResponseEntity
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RestController
import java.time.Duration

data class Credentials(val username: String = "", val password: String = "")

data class PasswordConfirm(val password: String = "")

data class PasswordChange(val currentPassword: String = "", val newPassword: String = "")

data class SessionView(val id: Long, val createdAt: java.time.Instant, val lastUsedAt: java.time.Instant?, val current: Boolean)

data class SavedList(val repos: List<String> = emptyList(), val notes: Map<String, String> = emptyMap())

data class SavedOne(val fullName: String = "")

data class NoteRequest(val fullName: String = "", val note: String? = null)

data class AuthState(val username: String?, val passwordMinLength: Int)

data class AuthError(val error: String, val detail: String? = null)

/**
 * 로그인 API. auth.enabled=true일 때만 만들어진다(기본 꺼짐).
 * 응답은 모두 no-store로 브라우저나 Cloudflare에 남지 않게 하고,
 * 바꾸는 요청은 Origin이 우리 사이트일 때만 받아서 다른 사이트가 사용자 몰래 요청을 보내지 못하게 한다(CSRF).
 */
@RestController
@ConditionalOnProperty(name = ["auth.enabled"], havingValue = "true")
class AuthController(
    private val authService: AuthService,
    @Value("\${trendtaker.public-url:https://trendtaker.dev}") publicUrl: String,
    @Value("\${auth.extra-origins:}") extraOrigins: String,
    @Value("\${auth.session-days:30}") private val sessionDays: Long = 30,
) {
    private val allowedOrigins: Set<String> =
        (listOf(publicUrl) + extraOrigins.split(",")).map { it.trim().trimEnd('/') }.filter { it.isNotEmpty() }.toSet()

    @GetMapping("/auth/me")
    fun me(request: HttpServletRequest): ResponseEntity<AuthState> =
        noStore(HttpStatus.OK).body(AuthState(authService.accountOf(tokenOf(request))?.username, authService.passwordMinLength))

    @PostMapping("/auth/signup")
    fun signup(@RequestBody body: Credentials, request: HttpServletRequest): ResponseEntity<Any> {
        checkOrigin(request)?.let { return it }
        return when (val result = authService.signup(body.username, body.password, ClientIp.of(request))) {
            is SignupResult.Created -> withSession(HttpStatus.CREATED, result.token, AuthState(Username.normalize(body.username), authService.passwordMinLength))
            SignupResult.InvalidUsername -> error(HttpStatus.BAD_REQUEST, "invalid_username")
            is SignupResult.WeakPassword -> error(HttpStatus.BAD_REQUEST, "weak_password", result.problem.name.lowercase())
            SignupResult.Taken -> error(HttpStatus.CONFLICT, "username_taken")
            SignupResult.TooManyAttempts -> error(HttpStatus.TOO_MANY_REQUESTS, "too_many_attempts")
        }
    }

    @PostMapping("/auth/login")
    fun login(@RequestBody body: Credentials, request: HttpServletRequest): ResponseEntity<Any> {
        checkOrigin(request)?.let { return it }
        return when (val result = authService.login(body.username, body.password, ClientIp.of(request))) {
            is LoginResult.Success -> withSession(HttpStatus.OK, result.token, AuthState(Username.normalize(body.username), authService.passwordMinLength))
            // 아이디가 없는지 비밀번호가 틀렸는지 구분하지 않는다.
            LoginResult.Failed -> error(HttpStatus.UNAUTHORIZED, "invalid_credentials")
            LoginResult.TooManyAttempts -> error(HttpStatus.TOO_MANY_REQUESTS, "too_many_attempts")
        }
    }

    @PostMapping("/auth/logout")
    fun logout(request: HttpServletRequest): ResponseEntity<Any> {
        checkOrigin(request)?.let { return it }
        authService.logout(tokenOf(request))
        return noStore(HttpStatus.NO_CONTENT).header(HttpHeaders.SET_COOKIE, clearCookie()).build()
    }

    @PostMapping("/auth/delete")
    fun delete(@RequestBody body: PasswordConfirm, request: HttpServletRequest): ResponseEntity<Any> {
        checkOrigin(request)?.let { return it }
        val account = authService.accountOf(tokenOf(request)) ?: return error(HttpStatus.UNAUTHORIZED, "not_logged_in")
        if (!authService.deleteAccount(account, body.password)) return error(HttpStatus.UNAUTHORIZED, "invalid_credentials")
        return noStore(HttpStatus.NO_CONTENT).header(HttpHeaders.SET_COOKIE, clearCookie()).build()
    }

    /** 비밀번호 바꾸기. 바꾸면 지금 기기만 남기고 모두 로그아웃된다. */
    @PostMapping("/auth/password")
    fun changePassword(@RequestBody body: PasswordChange, request: HttpServletRequest): ResponseEntity<Any> {
        checkOrigin(request)?.let { return it }
        val token = tokenOf(request)
        val account = authService.accountOf(token) ?: return error(HttpStatus.UNAUTHORIZED, "not_logged_in")
        return when (val result = authService.changePassword(account, body.currentPassword, body.newPassword, token)) {
            PasswordChangeResult.Changed -> noStore(HttpStatus.NO_CONTENT).build()
            PasswordChangeResult.WrongPassword -> error(HttpStatus.UNAUTHORIZED, "invalid_credentials")
            PasswordChangeResult.SameAsBefore -> error(HttpStatus.BAD_REQUEST, "same_password")
            is PasswordChangeResult.WeakPassword -> error(HttpStatus.BAD_REQUEST, "weak_password", result.problem.name.lowercase())
            PasswordChangeResult.TooManyAttempts -> error(HttpStatus.TOO_MANY_REQUESTS, "too_many_attempts")
        }
    }

    /** 로그인된 기기 목록. 날짜만 보여 주고 기기 정보는 없다. */
    @GetMapping("/me/sessions")
    fun sessions(request: HttpServletRequest): ResponseEntity<Any> {
        val token = tokenOf(request)
        val account = authService.accountOf(token) ?: return error(HttpStatus.UNAUTHORIZED, "not_logged_in")
        val list = authService.sessions(account, token).map { SessionView(it.id, it.createdAt, it.lastUsedAt, it.current) }
        return noStore(HttpStatus.OK).body(list)
    }

    @DeleteMapping("/me/sessions/{id}")
    fun revokeSession(@PathVariable id: Long, request: HttpServletRequest): ResponseEntity<Any> {
        checkOrigin(request)?.let { return it }
        val account = authService.accountOf(tokenOf(request)) ?: return error(HttpStatus.UNAUTHORIZED, "not_logged_in")
        if (!authService.revokeSession(account, id)) return error(HttpStatus.NOT_FOUND, "no_session")
        return noStore(HttpStatus.NO_CONTENT).build()
    }

    /** 지금 기기만 남기고 모든 기기에서 로그아웃. */
    @PostMapping("/me/sessions/revoke-others")
    fun revokeOthers(request: HttpServletRequest): ResponseEntity<Any> {
        checkOrigin(request)?.let { return it }
        val token = tokenOf(request)
        val account = authService.accountOf(token) ?: return error(HttpStatus.UNAUTHORIZED, "not_logged_in")
        authService.revokeOtherSessions(account, token)
        return noStore(HttpStatus.NO_CONTENT).build()
    }

    @GetMapping("/me/saved")
    fun saved(request: HttpServletRequest): ResponseEntity<Any> {
        val account = authService.accountOf(tokenOf(request)) ?: return error(HttpStatus.UNAUTHORIZED, "not_logged_in")
        return noStore(HttpStatus.OK).body(SavedList(authService.savedRepos(account), authService.savedNotes(account)))
    }

    /** 담은 리포 하나의 메모를 바꾼다. 빈 메모는 지운다. */
    @PutMapping("/me/notes")
    fun setNote(@RequestBody body: NoteRequest, request: HttpServletRequest): ResponseEntity<Any> {
        checkOrigin(request)?.let { return it }
        val account = authService.accountOf(tokenOf(request)) ?: return error(HttpStatus.UNAUTHORIZED, "not_logged_in")
        if (!authService.setNote(account, body.fullName, body.note)) return error(HttpStatus.BAD_REQUEST, "note_rejected")
        return noStore(HttpStatus.NO_CONTENT).build()
    }

    @PutMapping("/me/saved")
    fun replaceSaved(@RequestBody body: SavedList, request: HttpServletRequest): ResponseEntity<Any> {
        checkOrigin(request)?.let { return it }
        val account = authService.accountOf(tokenOf(request)) ?: return error(HttpStatus.UNAUTHORIZED, "not_logged_in")
        if (body.repos.size > AuthService.MAX_SAVED) return error(HttpStatus.BAD_REQUEST, "too_many_repos")
        val repos = authService.replaceSavedRepos(account, body.repos)
        return noStore(HttpStatus.OK).body(SavedList(repos, authService.savedNotes(account)))
    }

    /** 리포 하나를 담는다. 목록 전체를 보내는 PUT과 달리 다른 기기에서 담은 리포를 건드리지 않는다. */
    @PostMapping("/me/saved/add")
    fun addSaved(@RequestBody body: SavedOne, request: HttpServletRequest): ResponseEntity<Any> {
        checkOrigin(request)?.let { return it }
        val account = authService.accountOf(tokenOf(request)) ?: return error(HttpStatus.UNAUTHORIZED, "not_logged_in")
        return when (authService.addSavedRepo(account, body.fullName)) {
            SavedChange.DONE -> noStore(HttpStatus.OK).body(SavedList(authService.savedRepos(account), authService.savedNotes(account)))
            SavedChange.INVALID -> error(HttpStatus.BAD_REQUEST, "invalid_repo")
            SavedChange.FULL -> error(HttpStatus.BAD_REQUEST, "too_many_repos")
        }
    }

    @PostMapping("/me/saved/remove")
    fun removeSaved(@RequestBody body: SavedOne, request: HttpServletRequest): ResponseEntity<Any> {
        checkOrigin(request)?.let { return it }
        val account = authService.accountOf(tokenOf(request)) ?: return error(HttpStatus.UNAUTHORIZED, "not_logged_in")
        authService.removeSavedRepo(account, body.fullName)
        return noStore(HttpStatus.OK).body(SavedList(authService.savedRepos(account), authService.savedNotes(account)))
    }

    private fun checkOrigin(request: HttpServletRequest): ResponseEntity<Any>? {
        val origin = request.getHeader(HttpHeaders.ORIGIN)?.trimEnd('/')
        return if (origin != null && origin in allowedOrigins) null else error(HttpStatus.FORBIDDEN, "bad_origin")
    }

    private fun tokenOf(request: HttpServletRequest): String? =
        request.cookies?.firstOrNull { it.name == COOKIE }?.value?.takeIf { it.isNotBlank() }

    private fun withSession(status: HttpStatus, token: String, body: AuthState): ResponseEntity<Any> =
        noStore(status).header(HttpHeaders.SET_COOKIE, sessionCookie(token, Duration.ofDays(sessionDays))).body(body)

    private fun noStore(status: HttpStatus) = ResponseEntity.status(status).cacheControl(CacheControl.noStore())

    private fun error(status: HttpStatus, code: String, detail: String? = null): ResponseEntity<Any> =
        noStore(status).body(AuthError(code, detail))

    companion object {
        // __Host- 이름은 브라우저가 Secure, Path=/, 도메인 없음일 때만 받아 준다. 하위 도메인이 덮어쓰지 못한다.
        const val COOKIE = "__Host-tt_session"

        fun sessionCookie(token: String, maxAge: Duration): String =
            ResponseCookie.from(COOKIE, token)
                .httpOnly(true)
                .secure(true)
                .sameSite("Lax")
                .path("/")
                .maxAge(maxAge)
                .build()
                .toString()

        fun clearCookie(): String = sessionCookie("", Duration.ZERO)
    }
}

/** 만료된 로그인 토큰을 한 시간마다 지운다. */
@Component
@ConditionalOnProperty(name = ["auth.enabled"], havingValue = "true")
class SessionCleanup(private val authService: AuthService) {
    private val log = LoggerFactory.getLogger(javaClass)

    @Scheduled(cron = "0 20 * * * *", zone = "UTC")
    fun run() {
        val removed = authService.deleteExpiredSessions()
        if (removed > 0) log.info("expired sessions removed: {}", removed)
    }
}
