package io.github.hiyuuna.trendtaker.pick

import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

@RestController
class PickController(private val dailyPickService: DailyPickService) {

    @GetMapping("/picks")
    fun picks(@RequestParam(defaultValue = "30") limit: Int): List<PickItem> =
        dailyPickService.recent(limit.coerceIn(1, DailyPickService.MAX_LIMIT))
}
