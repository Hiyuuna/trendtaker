package io.github.hiyuuna.trendtaker.web

import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.stereotype.Component
import org.springframework.web.filter.OncePerRequestFilter

/**
 * 세미콜론이 든 주소를 돌려보낸다. Nginx는 "/collect;a=1"을 "/collect"와 다른 주소로 보지만 Spring은 세미콜론 뒤를 떼고 같은 주소로 본다.
 * 그래서 Nginx에서 주소로 막거나 따로 제한한 것을 그대로 지나갈 수 있다. 이 사이트는 그런 주소를 쓰지 않는다.
 */
@Component
class PlainPathOnly : OncePerRequestFilter() {

    override fun doFilterInternal(request: HttpServletRequest, response: HttpServletResponse, chain: FilterChain) {
        if (';' in request.requestURI) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST)
        } else {
            chain.doFilter(request, response)
        }
    }
}
