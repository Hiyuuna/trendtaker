package io.github.hiyuuna.trendtaker.trend

import io.github.hiyuuna.trendtaker.repo.RepoRepository
import org.springframework.cache.annotation.Cacheable
import org.springframework.stereotype.Service

/** 비슷한 리포와 미러를 찾을 때 필요한 값만 담는다. 엔티티 전체를 들고 있지 않는다. */
data class CatalogEntry(
    val id: Long,
    val fullName: String,
    val description: String?,
    val topics: Set<String>,
)

@Service
class RepoCatalog(private val repoRepository: RepoRepository) {

    // 리포 상세를 열 때마다 전체 리포를 DB에서 다시 읽던 것을, 수집 한 번에 한 번만 읽도록 캐시한다.
    // 수집이 끝나면 TrendCache.evictAll()이 다른 캐시와 함께 비운다.
    @Cacheable(TrendCache.CATALOG, sync = true)
    fun entries(): List<CatalogEntry> =
        // GitHub에서 사라진 리포를 비슷한 리포나 미러로 추천하면 없는 페이지로 보내게 된다.
        // 전체 리포 엔티티를 한꺼번에 올리지 않게 나눠 읽는다.
        repoRepository.findPresentIds().chunked(READ_CHUNK).flatMap { ids ->
            repoRepository.findAllById(ids).map { CatalogEntry(it.id, it.fullName, it.description, it.topics.toSet()) }
        }

    companion object {
        private const val READ_CHUNK = 500
    }
}
