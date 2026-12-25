package io.github.hiyuuna.trendtaker.metrics

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.ceil

data class RouteMinute(
    val route: String,
    val requests: Int,
    val errors4xx: Int,
    val errors5xx: Int,
    val p50: Int,
    val p95: Int,
    val p99: Int,
    val max: Int,
)

/**
 * 요청을 API 묶음별로 1분 동안 모았다가 한꺼번에 꺼낸다. 응답 시간은 묶음마다 최대 MAX_SAMPLES개까지만 그대로 두고,
 * 넘치면 무작위로 바꿔 넣어(저수지 샘플링) 메모리를 일정하게 쓴다. 요청 수와 오류 수는 모두 센다.
 */
class RequestMetrics {

    private class Bucket {
        var requests = 0
        var errors4xx = 0
        var errors5xx = 0
        var max = 0
        val samples = IntArray(MAX_SAMPLES)
        var sampled = 0

        @Synchronized
        fun record(ms: Int, status: Int) {
            requests++
            if (status in 400..499) errors4xx++
            if (status >= 500) errors5xx++
            if (ms > max) max = ms
            if (sampled < MAX_SAMPLES) {
                samples[sampled++] = ms
            } else {
                val slot = java.util.concurrent.ThreadLocalRandom.current().nextInt(requests)
                if (slot < MAX_SAMPLES) samples[slot] = ms
            }
        }

        @Synchronized
        fun summary(route: String): RouteMinute {
            val sorted = samples.copyOf(sampled).also { it.sort() }
            return RouteMinute(route, requests, errors4xx, errors5xx, percentile(sorted, 50.0), percentile(sorted, 95.0), percentile(sorted, 99.0), max)
        }
    }

    private val current = AtomicReference(ConcurrentHashMap<String, Bucket>())

    fun record(route: String, ms: Int, status: Int) {
        current.get().computeIfAbsent(route) { Bucket() }.record(ms, status)
    }

    /** 지금까지 모은 것을 꺼내고 새로 센다. */
    fun drain(): List<RouteMinute> =
        current.getAndSet(ConcurrentHashMap()).map { (route, bucket) -> bucket.summary(route) }.sortedBy { it.route }

    companion object {
        const val MAX_SAMPLES = 5_000

        /** 가장 가까운 순위 방식. p99는 정렬했을 때 위에서 1% 지점의 값이다. */
        fun percentile(sorted: IntArray, p: Double): Int {
            if (sorted.isEmpty()) return 0
            val rank = ceil(p / 100.0 * sorted.size).toInt().coerceIn(1, sorted.size)
            return sorted[rank - 1]
        }

        private val REPO_PAGE = Regex("^/repos/[^/]+/[^/]+$")

        /**
         * 주소를 정해진 묶음 이름으로 바꾼다. 리포 이름처럼 끝없이 다양한 값을 그대로 쓰면 행이 끝없이 늘어서,
         * 묶음은 이 목록으로만 정한다.
         */
        fun route(method: String, path: String): String = when {
            path == "/trending/rising" -> "trending_rising"
            path == "/trending/topics" -> "trending_topics"
            path.startsWith("/trending/languages") -> "trending_languages"
            path == "/trending" -> "trending"
            path == "/picks" -> "picks"
            path == "/search/suggest" -> "search_suggest"
            path == "/search" -> "search"
            path.startsWith("/repos/") && path.endsWith("/insights") -> "repo_insights"
            path.startsWith("/repos/") && path.endsWith("/history") -> "repo_history"
            REPO_PAGE.matches(path) -> "repo_detail"
            path.startsWith("/status") -> "status"
            path.startsWith("/chronicle") -> "chronicle"
            path == "/feed.xml" -> "feed"
            path == "/saved" -> "saved"
            path.startsWith("/auth/") -> "auth"
            path.startsWith("/me/") -> "me"
            path == "/presence" -> "presence"
            path == "/notices" || path == "/qna" -> "community_read"
            path == "/feedback" || path == "/repo-requests" -> "community_write"
            method == "GET" -> "static"
            else -> "other"
        }
    }
}
