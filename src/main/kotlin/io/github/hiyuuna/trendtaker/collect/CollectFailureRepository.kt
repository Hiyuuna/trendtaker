package io.github.hiyuuna.trendtaker.collect

import org.springframework.data.jpa.repository.JpaRepository

interface CollectFailureRepository : JpaRepository<CollectFailure, Long> {
    fun findByRunIdOrderByIdAsc(runId: Long): List<CollectFailure>
}
