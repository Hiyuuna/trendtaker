package io.github.hiyuuna.trendtaker.pick

import io.github.hiyuuna.trendtaker.collect.CollectRunRepository
import io.github.hiyuuna.trendtaker.collect.PickHoldRule
import io.github.hiyuuna.trendtaker.trend.TrendCache
import org.slf4j.LoggerFactory
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.boot.context.event.ApplicationReadyEvent
import org.springframework.context.event.EventListener
import org.springframework.core.annotation.Order
import org.springframework.stereotype.Component

/** 배포 직후에도 바로 보이도록, 시작할 때 최신 수집일 몫이 없으면 한 번 고르고, 값이 빠진 예전 몫을 채운다. */
@Component
@ConditionalOnProperty(name = ["trendtaker.pick-on-startup"], havingValue = "true", matchIfMissing = true)
class PickOnStartup(
    private val dailyPickService: DailyPickService,
    private val trendCache: TrendCache,
    private val collectRunRepository: CollectRunRepository,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    // 화면이 바로 쓰는 것(검색 5, 순위 캐시 10, 오늘의 리포 15, 연대기 20)을 먼저 하고, 오래 걸릴 수 있는 AI 요청은 뒤에 한다.
    @EventListener(ApplicationReadyEvent::class)
    @Order(15)
    fun pick() {
        // 수집 때 보류한 날을 재시작하면서 골라 버리지 않도록, 마지막 수집에 같은 기준을 적용한다.
        val holdReason = collectRunRepository.findTopByOrderByStartedAtDesc()?.let { PickHoldRule.reason(it) }
        if (holdReason != null) log.warn("startup pick held: {}", holdReason)
        val picked = holdReason == null && dailyPickService.pickSafely() != null
        val filled = dailyPickService.fillMissingSafely()
        if (picked || filled > 0) trendCache.evictPicks()
    }
}
