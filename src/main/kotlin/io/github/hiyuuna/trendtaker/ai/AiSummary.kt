package io.github.hiyuuna.trendtaker.ai

import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Table
import org.springframework.data.jpa.repository.JpaRepository
import java.time.Instant
import java.time.LocalDate

/**
 * 리포 하나가 그날 왜 떴는지에 대한 AI 요약. 화면은 저장된 것만 보여 주고, 요청할 때마다 AI를 부르지 않는다.
 * signals는 AI에게 보낸 근거 중 요약이 실제로 쓴 항목(쉼표로 구분)이라, 문장이 무엇에 기대는지 확인할 수 있다.
 * visibleFrom은 아직 공개되지 않은 오늘의 리포가 요약 때문에 미리 드러나지 않게, 그 시각 전에는 내보내지 않는다.
 */
@Entity
@Table(name = "ai_summaries")
class AiSummary(
    val repoId: Long,
    val summarizedOn: LocalDate,
    var summary: String,
    var signals: String,
    var model: String,
    val createdAt: Instant,
    val visibleFrom: Instant? = null,
    var summaryEn: String? = null,
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null,
)

interface AiSummaryRepository : JpaRepository<AiSummary, Long> {
    fun existsBySummarizedOn(summarizedOn: LocalDate): Boolean

    fun findAllBySummarizedOn(summarizedOn: LocalDate): List<AiSummary>

    fun findTopByOrderBySummarizedOnDesc(): AiSummary?

    /** 이 리포의 지난 요약 중 가장 최근 것. 정해 둔 "이유 없음" 문장은 summary 인자로 넘겨 건너뛴다. */
    fun findTopByRepoIdAndSummarizedOnBetweenAndSummaryNotOrderBySummarizedOnDesc(
        repoId: Long,
        from: LocalDate,
        to: LocalDate,
        summary: String,
    ): AiSummary?

    /** 이 리포가 한 기간에 받은 일간 요약을 최근 것부터. 주간 리포트가 그 주의 판단을 근거로 쓸 때 읽는다. */
    fun findAllByRepoIdAndSummarizedOnBetweenOrderBySummarizedOnDesc(repoId: Long, from: LocalDate, to: LocalDate): List<AiSummary>
}
