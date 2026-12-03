package io.github.hiyuuna.trendtaker.collect

import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Table
import java.time.Instant

enum class CollectStage { DISCOVER, TRACK }

@Entity
@Table(name = "collect_failures")
class CollectFailure(
    val runId: Long,
    @Enumerated(EnumType.STRING)
    val stage: CollectStage,
    val repoId: Long?,
    val statusCode: Int?,
    val error: String,
    val occurredAt: Instant,
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null,
)
