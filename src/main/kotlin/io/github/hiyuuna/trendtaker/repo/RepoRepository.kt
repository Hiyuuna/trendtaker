package io.github.hiyuuna.trendtaker.repo

import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.time.Instant

interface RepoRepository : JpaRepository<Repo, Long> {
    /**
     * 대소문자를 가리지 않고 찾는다. full_name 열의 정렬 규칙(utf8mb4_0900_ai_ci)이 이미 대소문자를 구분하지 않는다.
     * IgnoreCase나 lower()를 붙이면 열을 함수로 감싸 인덱스를 못 쓰고 표 전체를 훑게 된다.
     */
    fun findFirstByFullNameOrderByUpdatedAtDesc(fullName: String): Repo?

    /** 위와 같은 이유로 대소문자를 가리지 않는다. */
    @Query("select r from Repo r where r.fullName in :names")
    fun findAllByFullNames(@Param("names") names: Collection<String>): List<Repo>

    /**
     * 순위 후보를 거를 때 쓰는 네 칸만 읽는다. Repo를 통째로 읽으면 토픽(EAGER)과 설명까지 같이 불러와서,
     * 후보 수천 개를 거를 때마다 repo_topics 수만 행을 읽었다.
     */
    @Query("select r.id as id, r.language as language, r.createdAt as createdAt, r.pushedAt as pushedAt from Repo r where r.id in :ids")
    fun findFilterRows(@Param("ids") ids: Collection<Long>): List<RepoFilterRow>

    @Query("select r.id as id, r.language as language, r.createdAt as createdAt, r.pushedAt as pushedAt from Repo r")
    fun findAllFilterRows(): List<RepoFilterRow>

    // 주인별 순위는 이름과 주인 종류만 쓰므로, 주간 후보 리포 수천 개를 엔티티(토픽, 설명)로 읽지 않는다.
    @Query("select r.id as id, r.fullName as fullName, r.ownerType as ownerType from Repo r where r.id in :ids")
    fun findOwnerRows(@Param("ids") ids: Collection<Long>): List<RepoOwnerRow>

    // 쉬는 리포를 가릴 때는 처음 본 시각만 쓴다.
    @Query("select r.id as id, r.firstSeenAt as firstSeenAt from Repo r")
    fun findWatchRows(): List<RepoWatchRow>

    // 빠진 리포를 이유별로 셀 때는 이 세 칸만 쓴다. 엔티티로 읽으면 전체 리포의 설명과 토픽까지 같이 불러온다.
    @Query("select r.id as id, r.firstSeenAt as firstSeenAt, r.goneAt as goneAt from Repo r")
    fun findTrackingRows(): List<RepoTrackingRow>

    // GitHub에서 사라진 리포는 검색에 내보내지 않는다. 눌러도 없는 페이지로 간다.
    @Query("select r.id from Repo r where r.archived = false and r.goneAt is null order by r.id")
    fun findSearchableIds(): List<Long>

    @Query("select r.id from Repo r where r.goneAt is null order by r.id")
    fun findPresentIds(): List<Long>

    @Query("select distinct r.language from Repo r where r.language is not null")
    fun findLanguages(): List<String>
}

interface RepoFilterRow {
    val id: Long
    val language: String?
    val createdAt: Instant
    val pushedAt: Instant?
}

interface RepoOwnerRow {
    val id: Long
    val fullName: String
    val ownerType: String?
}

interface RepoTrackingRow {
    val id: Long
    val firstSeenAt: Instant
    val goneAt: Instant?
}

interface RepoWatchRow {
    val id: Long
    val firstSeenAt: Instant
}
