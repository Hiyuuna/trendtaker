package io.github.hiyuuna.trendtaker.search

import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.server.ResponseStatusException

@RestController
class SearchController(private val searchService: SearchService) {

    @GetMapping("/search")
    fun search(
        @RequestParam q: String,
        @RequestParam(defaultValue = "20") limit: Int,
        @RequestParam(required = false) language: String?,
        @RequestParam(defaultValue = "true") trend: Boolean,
    ): SearchResponse {
        if (q.isBlank()) throw ResponseStatusException(HttpStatus.BAD_REQUEST, "q is blank")
        if (q.length > MAX_QUERY_LENGTH) {
            throw ResponseStatusException(HttpStatus.BAD_REQUEST, "q is longer than $MAX_QUERY_LENGTH characters")
        }
        return searchService.search(q.trim(), limit, language, trend)
    }

    companion object {
        const val MAX_QUERY_LENGTH = 100
    }
}
