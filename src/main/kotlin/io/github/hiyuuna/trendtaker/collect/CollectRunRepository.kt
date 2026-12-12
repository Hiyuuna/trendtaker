package io.github.hiyuuna.trendtaker.collect

import org.springframework.data.jpa.repository.JpaRepository
import java.time.Instant

interface CollectRunRepository : JpaRepository<CollectRun, Long> {
    fun findTopByOrderByStartedAtDesc(): CollectRun?

    fun findTop14ByOrderByStartedAtDesc(): List<CollectRun>

    fun findTopByStatusInOrderByStartedAtDesc(statuses: Collection<CollectStatus>): CollectRun?

    fun findByStartedAtGreaterThanEqualAndStartedAtLessThan(from: Instant, to: Instant): List<CollectRun>

    fun findByStatusAndStartedAtBefore(status: CollectStatus, startedAt: Instant): List<CollectRun>
}
