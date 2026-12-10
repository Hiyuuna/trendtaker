package io.github.hiyuuna.trendtaker.repo

import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param

interface RepoRepository : JpaRepository<Repo, Long> {
    fun findFirstByFullNameIgnoreCaseOrderByUpdatedAtDesc(fullName: String): Repo?

    /** 이름은 소문자로 넘긴다. GitHub 이름은 대소문자를 구분하지 않는다. */
    @Query("select r from Repo r where lower(r.fullName) in :names")
    fun findAllByLowerFullNameIn(@Param("names") names: Collection<String>): List<Repo>
}
