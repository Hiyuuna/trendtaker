package io.github.hiyuuna.trendtaker.feed

import io.github.hiyuuna.trendtaker.web.RequestParams
import org.springframework.http.CacheControl
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import java.time.Duration

@RestController
class FeedController(private val feedService: FeedService) {

    @GetMapping("/feed.xml")
    fun weekly(
        @RequestParam(required = false) language: String?,
        @RequestParam(required = false) topic: String?,
    ): ResponseEntity<String> {
        val feedLanguage = RequestParams.language(language)
        val feedTopic = RequestParams.topic(topic)
        return ResponseEntity.ok()
            .contentType(ATOM)
            .cacheControl(CacheControl.maxAge(Duration.ofHours(1)).cachePublic())
            .body(feedService.weekly(feedLanguage, feedTopic))
    }

    companion object {
        private val ATOM = MediaType("application", "atom+xml", Charsets.UTF_8)
    }
}
