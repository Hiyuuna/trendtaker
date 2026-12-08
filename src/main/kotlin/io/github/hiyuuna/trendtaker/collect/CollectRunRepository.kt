package io.github.hiyuuna.trendtaker.collect

import org.springframework.data.jpa.repository.JpaRepository

interface CollectRunRepository : JpaRepository<CollectRun, Long> {
    fun findTopByOrderByStartedAtDesc(): CollectRun?

    fun findTopByStatusInOrderByStartedAtDesc(statuses: Collection<CollectStatus>): CollectRun?
}
