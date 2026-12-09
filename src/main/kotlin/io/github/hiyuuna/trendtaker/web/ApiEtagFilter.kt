package io.github.hiyuuna.trendtaker.web

import jakarta.servlet.http.HttpServletRequest
import org.springframework.stereotype.Component
import org.springframework.web.filter.ShallowEtagHeaderFilter

/**
 * 순위 API 응답 본문으로 ETag를 만든다. 캐시 시간(5분)이 지난 뒤 브라우저가 If-None-Match로 다시 물으면,
 * 내용이 같을 때 본문 없이 304만 돌려줘서 전송량을 줄인다. 하루 한 번 바뀌는 데이터라 대부분 304가 된다.
 */
@Component
class ApiEtagFilter : ShallowEtagHeaderFilter() {

    override fun shouldNotFilter(request: HttpServletRequest): Boolean =
        request.method != "GET" || API_PREFIXES.none { request.requestURI.startsWith(it) }

    companion object {
        val API_PREFIXES = listOf("/trending", "/picks", "/repos/", "/search")
    }
}
