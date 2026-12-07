package io.github.hiyuuna.trendtaker.pick

import io.github.hiyuuna.trendtaker.trend.TrendCache
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.boot.context.event.ApplicationReadyEvent
import org.springframework.context.event.EventListener
import org.springframework.stereotype.Component

/** 배포 직후에도 바로 보이도록, 시작할 때 최신 수집일 몫이 없으면 한 번 고른다. */
@Component
@ConditionalOnProperty(name = ["trendtaker.pick-on-startup"], havingValue = "true", matchIfMissing = true)
class PickOnStartup(
    private val dailyPickService: DailyPickService,
    private val trendCache: TrendCache,
) {
    @EventListener(ApplicationReadyEvent::class)
    fun pick() {
        if (dailyPickService.pickSafely() != null) trendCache.evictAll()
    }
}
