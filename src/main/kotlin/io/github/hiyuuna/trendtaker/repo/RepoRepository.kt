package io.github.hiyuuna.trendtaker.repo

import org.springframework.data.jpa.repository.JpaRepository

interface RepoRepository : JpaRepository<Repo, Long> {
    fun findFirstByFullNameIgnoreCaseOrderByUpdatedAtDesc(fullName: String): Repo?
}
