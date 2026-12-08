package io.github.hiyuuna.trendtaker.trend

import org.springframework.format.annotation.DateTimeFormat
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.server.ResponseStatusException
import java.time.LocalDate
import java.time.ZoneOffset

@RestController
class TrendController(
    private val trendService: TrendService,
    private val risingService: RisingService,
    private val topicGroupService: TopicGroupService,
    private val languageTrendService: LanguageTrendService,
) {

    @GetMapping("/trending")
    fun trending(
        @RequestParam(defaultValue = "20") limit: Int,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) date: LocalDate?,
        @RequestParam(defaultValue = "day") period: String,
        @RequestParam(defaultValue = "gained") sort: String,
        @RequestParam(required = false) language: String?,
        @RequestParam(name = "new", defaultValue = "false") newOnly: Boolean,
    ): TrendResponse {
        val trendPeriod = TrendPeriod.from(period)
            ?: throw ResponseStatusException(HttpStatus.BAD_REQUEST, "period must be day, week or month")
        val trendSort = TrendSort.from(sort)
            ?: throw ResponseStatusException(HttpStatus.BAD_REQUEST, "sort must be gained, rate, forks, hot, issues or interest")
        val trendLanguage = language?.trim()?.takeIf { it.isNotEmpty() }
        if (trendLanguage != null && trendLanguage.length > MAX_LANGUAGE_LENGTH) {
            throw ResponseStatusException(HttpStatus.BAD_REQUEST, "language must be at most $MAX_LANGUAGE_LENGTH characters")
        }
        // 결과는 캐시되는데 키에 요청 값이 그대로 들어간다. 같은 결과가 나오는 값(100 넘는 limit, 미래 날짜)을
        // 먼저 맞춰 두지 않으면, 값만 바꾼 요청으로 캐시를 계속 비껴가며 무거운 계산을 시킬 수 있다.
        val trendDate = date?.takeIf { !it.isAfter(LocalDate.now(ZoneOffset.UTC)) }
        return trendService.trending(
            limit.coerceIn(1, TrendService.MAX_LIMIT), trendDate, trendPeriod, trendSort, trendLanguage, newOnly,
        )
    }

    @GetMapping("/trending/languages")
    fun languages(@RequestParam(defaultValue = "12") limit: Int): List<LanguageCount> =
        trendService.languages(limit.coerceIn(1, MAX_LANGUAGES))

    @GetMapping("/trending/languages/weekly")
    fun languageTrend(): LanguageTrendResponse = languageTrendService.weekly()

    @GetMapping("/trending/topics")
    fun topics(): TopicGroupResponse = topicGroupService.weekly()

    @GetMapping("/trending/rising")
    fun rising(@RequestParam(defaultValue = "20") limit: Int): RisingResponse =
        risingService.rising(limit.coerceIn(1, TrendService.MAX_LIMIT))

    companion object {
        private const val MAX_LANGUAGE_LENGTH = 50
        private const val MAX_LANGUAGES = 50
    }
}
