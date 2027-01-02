package io.github.hiyuuna.trendtaker.web

import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.stereotype.Component
import org.springframework.web.filter.OncePerRequestFilter

/**
 * 큰 요청 본문을 읽기 전에 돌려보낸다. 컨트롤러의 개수, 길이 검사는 JSON을 모두 객체로 만든 뒤에 돌아서,
 * 큰 목록을 여러 번 보내면 검사하기도 전에 힙이 찬다.
 * 가장 큰 정상 요청은 담은 리포 200개(이름마다 최대 140자, 약 29KB)라 그 두 배쯤을 한도로 둔다.
 */
@Component
class BodySizeLimit : OncePerRequestFilter() {

    override fun doFilterInternal(request: HttpServletRequest, response: HttpServletResponse, chain: FilterChain) {
        when {
            request.contentLengthLong > MAX_BYTES -> response.sendError(HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE)
            // 길이를 알리지 않고 나눠 보내는 본문은 끝까지 읽어 봐야 크기를 안다. Nginx는 본문을 모아 길이를 붙여 보내므로 정상 요청은 여기 걸리지 않는다.
            request.getHeader("Transfer-Encoding") != null -> response.sendError(HttpServletResponse.SC_LENGTH_REQUIRED)
            else -> chain.doFilter(request, response)
        }
    }

    companion object {
        const val MAX_BYTES = 64 * 1024L
    }
}
