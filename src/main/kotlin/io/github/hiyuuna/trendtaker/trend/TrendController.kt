package io.github.hiyuuna.trendtaker.trend

import org.springframework.format.annotation.DateTimeFormat
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.server.ResponseStatusException
import java.time.LocalDate

@RestController
class TrendController(
    private val trendService: TrendService,
    private val risingService: RisingService,
    private val topicGroupService: TopicGroupService,
) {

    @GetMapping("/trending")
    fun trending(
        @RequestParam(defaultValue = "20") limit: Int,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) date: LocalDate?,
        @RequestParam(defaultValue = "day") period: String,
        @RequestParam(defaultValue = "gained") sort: String,
    ): TrendResponse {
        val trendPeriod = TrendPeriod.from(period)
            ?: throw ResponseStatusException(HttpStatus.BAD_REQUEST, "period must be day, week or month")
        val trendSort = TrendSort.from(sort)
            ?: throw ResponseStatusException(HttpStatus.BAD_REQUEST, "sort must be gained, rate, forks, hot, issues or interest")
        return trendService.trending(limit, date, trendPeriod, trendSort)
    }

    @GetMapping("/trending/topics")
    fun topics(): TopicGroupResponse = topicGroupService.weekly()

    @GetMapping("/trending/rising")
    fun rising(@RequestParam(defaultValue = "20") limit: Int): RisingResponse = risingService.rising(limit)
}
