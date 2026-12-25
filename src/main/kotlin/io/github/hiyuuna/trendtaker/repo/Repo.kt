package io.github.hiyuuna.trendtaker.repo


import io.github.hiyuuna.trendtaker.github.GitHubRepo
import jakarta.persistence.CollectionTable
import jakarta.persistence.Column
import jakarta.persistence.ElementCollection
import jakarta.persistence.Entity
import jakarta.persistence.FetchType
import jakarta.persistence.Id
import jakarta.persistence.JoinColumn
import jakarta.persistence.OrderColumn
import jakarta.persistence.Table
import org.hibernate.annotations.Fetch
import org.hibernate.annotations.FetchMode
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
    // 토픽은 repo_topics 테이블에 한 행씩 둔다(제1정규형). 순서는 GitHub가 준 그대로 topic_order로 지킨다.
    // 화면과 수집이 트랜잭션 밖에서 읽어서 함께 불러오고(EAGER), 여러 리포를 읽을 때는 토픽을 한 번의 쿼리로 가져온다(SUBSELECT).
    @ElementCollection(fetch = FetchType.EAGER)
    @Fetch(FetchMode.SUBSELECT)
    @CollectionTable(name = "repo_topics", joinColumns = [JoinColumn(name = "repo_id")])
    @OrderColumn(name = "topic_order")
    @Column(name = "topic")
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
    // GitHub에서 찾을 수 없다고 마지막으로 확인한 시각(삭제, 비공개 전환, 차단). 다시 찾으면 null로 돌린다.
    var goneAt: Instant? = null,
) {
    /** GitHub 응답에서 리포 자체 정보(라이선스, 소유자 종류 등)를 옮긴다. 탐색과 추적이 같은 규칙을 쓴다. */
    fun applyMetadata(item: GitHubRepo) {
        license = item.license?.spdxId?.take(MAX_LICENSE)
        ownerType = item.owner?.type?.take(MAX_OWNER_TYPE)
        homepage = item.homepage?.trim()?.takeIf { it.isNotEmpty() }?.take(MAX_HOMEPAGE)
        defaultBranch = item.defaultBranch?.take(MAX_BRANCH)
        hasDiscussions = item.hasDiscussions
    }

    /**
     * GitHub 응답으로 리포 정보(이름, 설명, 언어, 토픽, 보관 여부, 마지막 push 시각 등)를 맞춘다. 하나라도 바뀌었으면 true.
     * 토픽은 바뀐 경우에만 다시 쓴다. 목록을 통째로 바꾸면 repo_topics 행을 지우고 다시 넣기 때문이다.
     */
    fun applyListing(item: GitHubRepo): Boolean {
        val before = listing()
        fullName = item.fullName
        description = item.description
        language = item.language
        htmlUrl = item.htmlUrl
        if (topics != item.topics) topics = item.topics
        fork = item.fork
        archived = item.archived
        pushedAt = item.pushedAt
        applyMetadata(item)
        return before != listing()
    }

    private fun listing(): List<Any?> = listOf(
        fullName, description, language, htmlUrl, topics.toList(), fork, archived, pushedAt,
        license, ownerType, homepage, defaultBranch, hasDiscussions,
    )

    companion object {
        const val MAX_LICENSE = 100
        const val MAX_OWNER_TYPE = 20
        const val MAX_HOMEPAGE = 500
        const val MAX_BRANCH = 255
    }
}