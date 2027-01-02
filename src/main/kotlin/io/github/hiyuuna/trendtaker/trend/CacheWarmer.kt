package io.github.hiyuuna.trendtaker.trend

import io.github.hiyuuna.trendtaker.collect.CollectFinishedEvent
import org.slf4j.LoggerFactory
import org.springframework.context.event.EventListener
import org.springframework.core.annotation.Order
import org.springframework.stereotype.Component

/**
 * 수집이 끝나면 캐시가 통째로 비워진다. 그 뒤 첫 방문자가 순위 계산을 기다리지 않도록,
 * 첫 화면이 부르는 요청을 서버가 먼저 한 번 계산해 캐시를 채워 둔다.
 * 캐시 키가 요청 값으로 만들어지므로, 웹과 똑같은 값으로 컨트롤러를 거쳐 부른다.
 */
@Component
class CacheWarmer(
    private val trendController: TrendController,
    private val streakService: StreakService,
    private val ownerRankService: OwnerRankService,
    private val risingService: RisingService,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    // 순위 후보 저장(RankingPrecomputer)이 먼저 끝난 뒤 저장분을 읽어 캐시를 채운다.
    @EventListener(CollectFinishedEvent::class)
    @Order(10)
    fun onCollectFinished() {
        // 웹 첫 화면: 일간, 별 증가순, 30개, 언어와 새 리포 필터 없음
        warm("trending") { trendController.trending(WEB_LIMIT, null, "day", "gained", null, false) }
        warm("streaks") { streakService.streaks() }
        // 급상승은 개수와 상관없이 최대로 계산한 결과 하나를 같이 쓴다.
        warm("rising") { risingService.rising(TrendService.MAX_LIMIT) }
        // 주간 순위 계산도 캐시에 올려 둔다. 주인별, 토픽, 언어 트렌드가 이 계산을 같이 쓴다.
        warm("owners") { ownerRankService.weekly() }
    }

    private fun warm(name: String, block: () -> Unit) {
        val started = System.nanoTime()
        try {
            block()
            log.info("{} cache warmed in {} ms", name, (System.nanoTime() - started) / 1_000_000)
        } catch (e: Exception) {
            // 미리 채우기가 실패해도 첫 요청이 계산하면 되니 다른 작업은 멈추지 않는다.
            log.warn("{} cache warm-up failed: {}", name, e.message)
        }
    }

    companion object {
        const val WEB_LIMIT = 30
    }
}
