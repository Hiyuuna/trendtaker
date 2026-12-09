package io.github.hiyuuna.trendtaker.collect

import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import org.springframework.transaction.annotation.Transactional
import java.time.Instant

interface CollectFailureRepository : JpaRepository<CollectFailure, Long> {
    fun findByRunIdOrderByIdAsc(runId: Long): List<CollectFailure>

    @Transactional
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from CollectFailure f where f.occurredAt < :before")
    fun deleteOlderThan(@Param("before") before: Instant): Int
}
