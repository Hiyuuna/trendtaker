package io.github.hiyuuna.trendtaker.auth

import jakarta.servlet.http.HttpServletRequest

/**
 * 요청한 사람의 IP. 사이트 앞에 Cloudflare가 있어서 서버가 보는 주소는 Cloudflare 서버다.
 * Cloudflare가 실제 주소를 CF-Connecting-IP로 넘겨 주므로 그 값을 먼저 쓴다.
 * 이 헤더는 누구나 붙일 수 있어서, 서버가 Cloudflare를 거친 요청만 받을 때만 믿을 수 있다.
 * IP는 가입, 로그인 횟수를 셀 때 메모리에서만 쓰고 저장하지 않는다.
 */
object ClientIp {
    fun of(request: HttpServletRequest): String =
        request.getHeader("CF-Connecting-IP")?.trim()?.takeIf { it.isNotEmpty() }
            ?: request.getHeader("X-Real-IP")?.trim()?.takeIf { it.isNotEmpty() }
            ?: request.remoteAddr
}
