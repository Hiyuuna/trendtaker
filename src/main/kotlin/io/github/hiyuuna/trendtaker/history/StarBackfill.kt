package io.github.hiyuuna.trendtaker.history

import io.github.hiyuuna.trendtaker.github.GitHubClient
import io.github.hiyuuna.trendtaker.github.GitHubRateLimitException
import io.github.hiyuuna.trendtaker.trend.TrendCache
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component
import org.springframework.stereotype.Service
import java.time.Instant
import java.util.concurrent.atomic.AtomicBoolean

data class BackfillResult(val repos: Int, val requests: Int, val stoppedByRateLimit: Boolean)

/**
 * 아직 채우지 않은 리포의 과거 별 추이를 GitHub에서 받아 채운다. 리포 하나에 최대 samples번만 요청하고,
 * 한 번에 reposPerRun개까지만 해서 수집이 쓰는 API 한도를 크게 줄이지 않는다. 한도에 걸리면 바로 멈추고 다음에 이어 한다.
 */
@Service
class StarBackfillService(
    private val gitHubClient: GitHubClient,
    private val store: StarHistoryStore,
    private val trendCache: TrendCache,
    @Value("\${backfill.repos-per-run:20}") private val reposPerRun: Int = 20,
    @Value("\${backfill.samples:20}") private val samples: Int = 20,
    @Value("\${backfill.page-cap:400}") private val pageCap: Int = 400,
) {
    private val log = LoggerFactory.getLogger(javaClass)
    private val running = AtomicBoolean(false)

    fun run(now: Instant = Instant.now()): BackfillResult? {
        if (!running.compareAndSet(false, true)) return null
        try {
            var repos = 0
            var requests = 0
            for (target in store.targets(reposPerRun)) {
                val starts = mutableListOf<PageStart>()
                var capped = StarSampling.isCapped(target.stars, pageCap)
                try {
                    for (page in StarSampling.pagesToSample(target.stars, samples, pageCap)) {
                        requests++
                        val at = gitHubClient.firstStarredAt(target.fullName, page)
                        if (at == null) {
                            // 빈 페이지나 거절된 페이지 뒤로는 더 받을 수 없다.
                            if (page > 1) capped = true
                            break
                        }
                        starts += PageStart(page, at)
                    }
                } catch (e: GitHubRateLimitException) {
                    log.warn("star backfill stopped by rate limit until {}", e.resetAt)
                    return BackfillResult(repos, requests, stoppedByRateLimit = true)
                } catch (e: Exception) {
                    log.warn("star backfill failed for {}: {}", target.fullName, e.message)
                    continue
                }
                store.replace(target.repoId, StarSampling.toDaily(starts), starts.size, capped, now)
                repos++
            }
            if (repos > 0) trendCache.evictDetail()
            return BackfillResult(repos, requests, stoppedByRateLimit = false)
        } finally {
            running.set(false)
        }
    }
}

@Component
class StarBackfillScheduler(private val service: StarBackfillService) {
    private val log = LoggerFactory.getLogger(javaClass)

    // 기본값 "-"는 꺼짐. 수집 API 사용량을 잰 뒤 BACKFILL_CRON으로 수집과 겹치지 않는 시각을 정해 켠다.
    @Scheduled(cron = "\${backfill.cron:-}", zone = "UTC")
    fun run() {
        try {
            val result = service.run() ?: return
            log.info("star backfill finished: repos={}, requests={}, stoppedByRateLimit={}", result.repos, result.requests, result.stoppedByRateLimit)
        } catch (e: Exception) {
            log.error("star backfill failed", e)
        }
    }
}
