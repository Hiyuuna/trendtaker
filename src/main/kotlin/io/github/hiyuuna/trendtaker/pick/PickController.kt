package io.github.hiyuuna.trendtaker.pick

import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import java.time.Instant

@RestController
class PickController(private val dailyPickService: DailyPickService) {

    // 목록은 수집 뒤까지 캐시되므로, 아직 공개 전인 몫은 요청할 때마다 시각을 보고 뺀다.
    @GetMapping("/picks")
    fun picks(@RequestParam(defaultValue = "30") limit: Int): List<PickItem> {
        val capped = limit.coerceIn(1, DailyPickService.MAX_LIMIT)
        val now = Instant.now()
        // 개수마다 캐시하면 limit만 바꾼 요청이 리포마다 스냅샷을 다시 찾는다. 늘 최대로 읽어 둔 목록 하나를 잘라 준다.
        return dailyPickService.recent(DailyPickService.MAX_READ)
            .filter { it.visibleFrom == null || !it.visibleFrom.isAfter(now) }
            .take(capped)
    }
}
