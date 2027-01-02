package io.github.hiyuuna.trendtaker.collect

import jakarta.servlet.http.HttpServletRequest
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RestController

@RestController
@ConditionalOnProperty(name = ["collect.manual-enabled"], havingValue = "true")
class CollectController(private val collectService: CollectService) {

    @PostMapping("/collect")
    fun collect(request: HttpServletRequest): ResponseEntity<CollectResult> {
        // 서버나 개발 컴퓨터 안에서 바로 부를 때만 받는다. Nginx를 거친 요청에는 이 머리말이 붙어 있으므로 밖에서 온 것이다.
        if (request.getHeader("X-Forwarded-For") != null) return ResponseEntity.notFound().build()
        val result = collectService.collect() ?: return ResponseEntity.status(HttpStatus.CONFLICT).build()
        return ResponseEntity.ok(result)
    }
}
