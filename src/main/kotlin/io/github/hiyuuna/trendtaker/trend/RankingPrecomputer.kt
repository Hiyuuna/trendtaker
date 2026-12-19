package io.github.hiyuuna.trendtaker.trend

import io.github.hiyuuna.trendtaker.collect.CollectFinishedEvent
import org.slf4j.LoggerFactory
import org.springframework.context.event.EventListener
import org.springframework.core.annotation.Order
import org.springframework.stereotype.Component

/** 수집이 끝나면 일간, 주간, 월간 순위 후보를 한 번 계산해 저장한다. 화면은 이 저장분만 읽는다. */
@Component
class RankingPrecomputer(private val trendService: TrendService) {
    private val log = LoggerFactory.getLogger(javaClass)

    @EventListener(CollectFinishedEvent::class)
    @Order(0)
    fun onCollectFinished() {
        val started = System.nanoTime()
        try {
            trendService.precompute()
            log.info("ranking candidates stored in {} ms", (System.nanoTime() - started) / 1_000_000)
        } catch (e: Exception) {
            // 실패해도 화면이 요청 때 계산하면 되니 다른 작업은 계속한다.
            log.warn("ranking precompute failed: {}", e.message)
        }
    }
}
