package io.github.hiyuuna.trendtaker.repo


import io.github.hiyuuna.trendtaker.github.GitHubRepo
import jakarta.persistence.Entity
import jakarta.persistence.Id
import jakarta.persistence.Table
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import java.time.Instant

@Entity
@Table(name = "repositories")
class Repo(
    @Id
    val id: Long,
    var fullName: String,
    var description: String?,
    var language: String?,
    var htmlUrl: String,
    @JdbcTypeCode(SqlTypes.JSON)
    var topics: List<String>,
    var fork: Boolean,
    var archived: Boolean,
    val createdAt: Instant,
    var pushedAt: Instant? = null,
    val firstSeenAt: Instant,
    var updatedAt: Instant,
    var license: String? = null,
    var ownerType: String? = null,
    var homepage: String? = null,
    var defaultBranch: String? = null,
    var hasDiscussions: Boolean? = null,
) {
    /** GitHub 응답에서 리포 자체 정보(라이선스, 소유자 종류 등)를 옮긴다. 탐색과 추적이 같은 규칙을 쓴다. */
    fun applyMetadata(item: GitHubRepo) {
        license = item.license?.spdxId?.take(MAX_LICENSE)
        ownerType = item.owner?.type?.take(MAX_OWNER_TYPE)
        homepage = item.homepage?.trim()?.takeIf { it.isNotEmpty() }?.take(MAX_HOMEPAGE)
        defaultBranch = item.defaultBranch?.take(MAX_BRANCH)
        hasDiscussions = item.hasDiscussions
    }

    companion object {
        const val MAX_LICENSE = 100
        const val MAX_OWNER_TYPE = 20
        const val MAX_HOMEPAGE = 500
        const val MAX_BRANCH = 255
    }
}