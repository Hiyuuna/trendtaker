package io.github.hiyuuna.trendtaker.web

import org.springframework.core.MethodParameter
import org.springframework.http.CacheControl
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpMethod
import org.springframework.http.MediaType
import org.springframework.http.converter.HttpMessageConverter
import org.springframework.http.server.ServerHttpRequest
import org.springframework.http.server.ServerHttpResponse
import org.springframework.web.bind.annotation.ControllerAdvice
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyAdvice
import java.time.Duration

/**
 * 순위 데이터는 하루에 한 번 수집할 때만 바뀌어서, 정상 응답은 브라우저가 잠깐 다시 써도 된다.
 * 탭을 오갈 때마다 같은 요청이 서버까지 오지 않게 짧은 공개 캐시 시간을 붙인다.
 * 컨트롤러가 직접 정한 값(피드 등)은 건드리지 않고, 상태 확인(/status)은 항상 새로 받게 한다.
 * 오류 응답은 Spring의 오류 컨트롤러를 거쳐서 이 클래스가 붙이지 않는다.
 */
@ControllerAdvice(basePackages = ["io.github.hiyuuna.trendtaker"])
class ApiCacheHeaders : ResponseBodyAdvice<Any> {

    override fun supports(returnType: MethodParameter, converterType: Class<out HttpMessageConverter<*>>): Boolean = true

    override fun beforeBodyWrite(
        body: Any?,
        returnType: MethodParameter,
        selectedContentType: MediaType,
        selectedConverterType: Class<out HttpMessageConverter<*>>,
        request: ServerHttpRequest,
        response: ServerHttpResponse,
    ): Any? {
        if (request.method != HttpMethod.GET || response.headers.getFirst(HttpHeaders.CACHE_CONTROL) != null) return body
        val cacheControl = if (request.uri.path == STATUS_PATH) CacheControl.noStore() else PUBLIC
        response.headers.cacheControl = cacheControl.headerValue
        return body
    }

    companion object {
        const val STATUS_PATH = "/status"
        val PUBLIC: CacheControl = CacheControl.maxAge(Duration.ofMinutes(5)).cachePublic()
    }
}
