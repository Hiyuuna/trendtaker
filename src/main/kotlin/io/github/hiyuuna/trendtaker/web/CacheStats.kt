package io.github.hiyuuna.trendtaker.web

import org.springframework.cache.CacheManager
import org.springframework.cache.caffeine.CaffeineCache
import org.springframework.http.CacheControl
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RestController

data class CacheStat(
    val name: String,
    val requests: Long,
    val hits: Long,
    val misses: Long,
    val hitRate: Double?,
    val evictions: Long,
    val size: Long,
)

/**
 * 메모리 캐시가 실제로 DB 조회를 얼마나 줄이는지 본다. 적중률이 높을수록 같은 순위 요청이 DB까지 가지 않는다.
 * 숫자는 서버를 켠 뒤부터 센 값이라, 다시 켜면 0부터 시작한다.
 */
@RestController
class CacheStatsController(private val cacheManager: CacheManager) {

    @GetMapping("/status/caches")
    fun caches(): ResponseEntity<List<CacheStat>> {
        val stats = cacheManager.cacheNames.sorted().mapNotNull { name ->
            val cache = cacheManager.getCache(name) as? CaffeineCache ?: return@mapNotNull null
            val native = cache.nativeCache
            val s = native.stats()
            CacheStat(
                name = name,
                requests = s.requestCount(),
                hits = s.hitCount(),
                misses = s.missCount(),
                hitRate = if (s.requestCount() == 0L) null else Math.round(s.hitRate() * 1000) / 1000.0,
                evictions = s.evictionCount(),
                size = native.estimatedSize(),
            )
        }
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(stats)
    }
}
