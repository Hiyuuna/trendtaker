package io.github.hiyuuna.trendtaker.feed

import org.springframework.http.CacheControl
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.server.ResponseStatusException
import java.time.Duration

@RestController
class FeedController(private val feedService: FeedService) {

    @GetMapping("/feed.xml")
    fun weekly(@RequestParam(required = false) language: String?): ResponseEntity<String> {
        val feedLanguage = language?.trim()?.takeIf { it.isNotEmpty() }
        if (feedLanguage != null && feedLanguage.length > MAX_LANGUAGE_LENGTH) {
            throw ResponseStatusException(HttpStatus.BAD_REQUEST, "language must be at most $MAX_LANGUAGE_LENGTH characters")
        }
        return ResponseEntity.ok()
            .contentType(ATOM)
            .cacheControl(CacheControl.maxAge(Duration.ofHours(1)).cachePublic())
            .body(feedService.weekly(feedLanguage))
    }

    companion object {
        private const val MAX_LANGUAGE_LENGTH = 50
        private val ATOM = MediaType("application", "atom+xml", Charsets.UTF_8)
    }
}
