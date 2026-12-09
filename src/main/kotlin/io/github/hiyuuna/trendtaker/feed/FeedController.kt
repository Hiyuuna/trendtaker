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
    fun weekly(
        @RequestParam(required = false) language: String?,
        @RequestParam(required = false) topic: String?,
    ): ResponseEntity<String> {
        val feedLanguage = language?.trim()?.takeIf { it.isNotEmpty() }
        if (feedLanguage != null && feedLanguage.length > MAX_LANGUAGE_LENGTH) {
            throw ResponseStatusException(HttpStatus.BAD_REQUEST, "language must be at most $MAX_LANGUAGE_LENGTH characters")
        }
        // GitHub 토픽은 소문자, 숫자, 하이픈으로만 되어 있어서 그 밖의 값은 받지 않는다.
        val feedTopic = topic?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
        if (feedTopic != null && !TOPIC.matches(feedTopic)) {
            throw ResponseStatusException(HttpStatus.BAD_REQUEST, "topic must be lowercase letters, digits or hyphens, at most 50 characters")
        }
        return ResponseEntity.ok()
            .contentType(ATOM)
            .cacheControl(CacheControl.maxAge(Duration.ofHours(1)).cachePublic())
            .body(feedService.weekly(feedLanguage, feedTopic))
    }

    companion object {
        private const val MAX_LANGUAGE_LENGTH = 50
        private val TOPIC = Regex("^[a-z0-9][a-z0-9-]{0,49}$")
        private val ATOM = MediaType("application", "atom+xml", Charsets.UTF_8)
    }
}
