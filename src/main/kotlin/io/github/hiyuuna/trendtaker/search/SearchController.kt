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
        val searchLanguage = language?.trim()?.takeIf { it.isNotEmpty() }
        if (searchLanguage != null && searchLanguage.length > MAX_LANGUAGE_LENGTH) {
            throw ResponseStatusException(HttpStatus.BAD_REQUEST, "language must be at most $MAX_LANGUAGE_LENGTH characters")
        }
        return searchService.search(q.trim(), limit, searchLanguage, trend)
    }

    @GetMapping("/search/suggest")
    fun suggest(@RequestParam prefix: String, @RequestParam(defaultValue = "8") limit: Int): List<String> {
        val text = prefix.trim()
        if (text.isEmpty() || text.length > MAX_QUERY_LENGTH) return emptyList()
        return searchService.suggest(text, limit)
    }

    companion object {
        const val MAX_QUERY_LENGTH = 100
        private const val MAX_LANGUAGE_LENGTH = 50
    }
}
