package io.github.hiyuuna.trendtaker.community

import io.github.hiyuuna.trendtaker.auth.AuthController
import io.github.hiyuuna.trendtaker.auth.AuthService
import io.github.hiyuuna.trendtaker.auth.ClientIp
import jakarta.servlet.http.HttpServletRequest
import org.springframework.beans.factory.annotation.Value
import org.springframework.http.CacheControl
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RestController

data class FeedbackRequest(val kind: String = "", val body: String = "", val publicOk: Boolean = false)

data class RepoRequestBody(val fullName: String = "")

data class CommunityResult(val result: String, val requesters: Int? = null)

@RestController
class CommunityController(
    private val communityService: CommunityService,
    private val authService: AuthService,
    @Value("\${trendtaker.public-url:https://trendtaker.dev}") publicUrl: String,
    @Value("\${auth.extra-origins:}") extraOrigins: String,
) {
    private val allowedOrigins: Set<String> =
        (listOf(publicUrl) + extraOrigins.split(",")).map { it.trim().trimEnd('/') }.filter { it.isNotEmpty() }.toSet()

    @GetMapping("/notices")
    fun notices(): List<Notice> = communityService.notices()

    @GetMapping("/qna")
    fun qna(): List<QnaItem> = communityService.qna()

    /** 로그인한 사람이 자기가 보낸 글과 답변을 본다. */
    @GetMapping("/me/feedback")
    fun mine(request: HttpServletRequest): ResponseEntity<Any> {
        val account = authService.accountOf(tokenOf(request))
            ?: return ResponseEntity.status(HttpStatus.UNAUTHORIZED).cacheControl(CacheControl.noStore()).body(CommunityResult("not_logged_in"))
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(communityService.myFeedback(account.id))
    }

    @PostMapping("/feedback")
    fun feedback(@RequestBody body: FeedbackRequest, request: HttpServletRequest): ResponseEntity<CommunityResult> {
        if (!originAllowed(request)) return reply(HttpStatus.FORBIDDEN, "bad_origin")
        val userId = authService.accountOf(tokenOf(request))?.id
        return when (communityService.submitFeedback(body.kind, body.body, body.publicOk, userId, ClientIp.of(request))) {
            FeedbackResult.Saved -> reply(HttpStatus.CREATED, "saved")
            FeedbackResult.Invalid -> reply(HttpStatus.BAD_REQUEST, "invalid")
            FeedbackResult.TooMany -> reply(HttpStatus.TOO_MANY_REQUESTS, "too_many")
        }
    }

    @PostMapping("/repo-requests")
    fun requestRepo(@RequestBody body: RepoRequestBody, request: HttpServletRequest): ResponseEntity<CommunityResult> {
        if (!originAllowed(request)) return reply(HttpStatus.FORBIDDEN, "bad_origin")
        return when (val result = communityService.requestRepo(body.fullName, ClientIp.of(request))) {
            is RepoRequestResult.Requested -> ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore())
                .body(CommunityResult("requested", result.requesters))
            RepoRequestResult.AlreadyTracked -> reply(HttpStatus.OK, "already_tracked")
            RepoRequestResult.NotFound -> reply(HttpStatus.NOT_FOUND, "not_found")
            RepoRequestResult.Invalid -> reply(HttpStatus.BAD_REQUEST, "invalid")
            RepoRequestResult.TooMany -> reply(HttpStatus.TOO_MANY_REQUESTS, "too_many")
            RepoRequestResult.TryLater -> reply(HttpStatus.SERVICE_UNAVAILABLE, "try_later")
        }
    }

    // 다른 사이트에서 사용자 몰래 글이나 제보를 보내지 못하게 한다.
    private fun originAllowed(request: HttpServletRequest): Boolean {
        val origin = request.getHeader(HttpHeaders.ORIGIN)?.trimEnd('/') ?: return false
        return origin in allowedOrigins
    }

    private fun tokenOf(request: HttpServletRequest): String? =
        request.cookies?.firstOrNull { it.name == AuthController.COOKIE }?.value?.takeIf { it.isNotBlank() }

    private fun reply(status: HttpStatus, code: String): ResponseEntity<CommunityResult> =
        ResponseEntity.status(status).cacheControl(CacheControl.noStore()).body(CommunityResult(code))
}
