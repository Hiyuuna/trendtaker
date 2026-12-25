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
 * 주간 리포트 한 편. 주간 상위 리포를 AI가 하나씩 풀어 쓴 글이고, 리포별 단락은 AiWeeklyItem에 둔다.
 * 화면은 저장된 것만 보여 주고, 요청할 때마다 AI를 부르지 않는다.
 * weekFrom, weekTo는 글이 본 순위의 기간이라 화면이 "언제 기준인지"를 같이 보여 줄 수 있다.
 * intro는 그 주 흐름 한두 문장이다. 검사에서 떨어지면 비워 두고 리포별 단락만 보여 준다.
 */
@Entity
@Table(name = "ai_weekly_summaries")
class AiWeeklySummary(
    val weekFrom: LocalDate,
    val weekTo: LocalDate,
    var intro: String?,
    var introEn: String?,
    var model: String,
    val createdAt: Instant,
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null,
)

/** 주간 리포트의 리포 하나에 대한 단락. signals는 단락이 기댄 근거 이름(쉼표로 구분)이다. */
@Entity
@Table(name = "ai_weekly_items")
class AiWeeklyItem(
    val weeklyId: Long,
    val weeklyRank: Int,
    val repoId: Long,
    val starsGained: Int,
    var body: String,
    var bodyEn: String?,
    var signals: String,
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null,
)

interface AiWeeklySummaryRepository : JpaRepository<AiWeeklySummary, Long> {
    /** 이 날 이후를 끝으로 하는 리포트가 있는지. 그 주 리포트를 이미 만들었는지 볼 때 쓴다. */
    fun existsByWeekToGreaterThanEqual(day: LocalDate): Boolean

    fun findTopByOrderByWeekToDesc(): AiWeeklySummary?

    fun findAllByWeekToBetweenOrderByWeekTo(from: LocalDate, to: LocalDate): List<AiWeeklySummary>
}

interface AiWeeklyItemRepository : JpaRepository<AiWeeklyItem, Long> {
    fun findAllByWeeklyIdOrderByWeeklyRank(weeklyId: Long): List<AiWeeklyItem>
}
