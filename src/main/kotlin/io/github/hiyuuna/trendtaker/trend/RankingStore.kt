package io.github.hiyuuna.trendtaker.trend

import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Component
import org.springframework.transaction.support.TransactionTemplate
import java.sql.Date
import java.sql.Timestamp
import java.sql.Types
import java.time.Instant
import java.time.LocalDate

/** 순위 후보를 구간(to, from)별로 저장하고 읽는다. 저장이 실패해도 순위는 그대로 계산하면 되니 오류를 밖으로 던지지 않는다. */
@Component
class RankingStore(
    private val jdbc: JdbcTemplate,
    private val tx: TransactionTemplate,
    // 테스트는 스냅샷을 바꿔 가며 순위를 다시 보므로 저장분을 쓰지 않는다(test 설정에서 끔).
    @Value("\${ranking.store.enabled:true}") private val enabled: Boolean,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    fun load(to: LocalDate, from: LocalDate): List<Gain>? = if (!enabled) null else try {
        val done = jdbc.queryForObject(
            "SELECT COUNT(*) FROM ranking_store_runs WHERE to_day = ? AND from_day = ?",
            Int::class.java, Date.valueOf(to), Date.valueOf(from),
        ) ?: 0
        if (done == 0) null else jdbc.query(
            """
            SELECT repo_id, stars, gained, forks_gained, issues_gained, watchers, watchers_gained
            FROM ranking_store WHERE to_day = ? AND from_day = ?
            """.trimIndent(),
            { rs, _ ->
                Gain(
                    rs.getLong(1), rs.getInt(2), rs.getInt(3), rs.getInt(4), rs.getInt(5),
                    rs.getObject(6) as Int?, rs.getObject(7) as Int?,
                )
            },
            Date.valueOf(to), Date.valueOf(from),
        )
    } catch (e: Exception) {
        log.warn("ranking store read failed for {}..{}: {}", from, to, e.message)
        null
    }

    /** 같은 구간을 지우고 새로 넣은 뒤 완료 표시를 남긴다. 한 트랜잭션이라 반쯤 저장된 후보를 읽는 일이 없다. */
    fun save(to: LocalDate, from: LocalDate, gains: List<Gain>) {
        if (!enabled) return
        try {
            tx.executeWithoutResult {
                delete(to, from)
                jdbc.batchUpdate(
                    """
                    INSERT INTO ranking_store
                      (to_day, from_day, repo_id, stars, gained, forks_gained, issues_gained, watchers, watchers_gained)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """.trimIndent(),
                    gains, BATCH,
                ) { ps, g ->
                    ps.setDate(1, Date.valueOf(to))
                    ps.setDate(2, Date.valueOf(from))
                    ps.setLong(3, g.repoId)
                    ps.setInt(4, g.stars)
                    ps.setInt(5, g.gained)
                    ps.setInt(6, g.forksGained)
                    ps.setInt(7, g.issuesGained)
                    if (g.watchers == null) ps.setNull(8, Types.INTEGER) else ps.setInt(8, g.watchers)
                    if (g.watchersGained == null) ps.setNull(9, Types.INTEGER) else ps.setInt(9, g.watchersGained)
                }
                jdbc.update(
                    "INSERT INTO ranking_store_runs (to_day, from_day, repo_count, created_at) VALUES (?, ?, ?, ?)",
                    Date.valueOf(to), Date.valueOf(from), gains.size, Timestamp.from(Instant.now()),
                )
            }
        } catch (e: Exception) {
            log.warn("ranking store write failed for {}..{}: {}", from, to, e.message)
        }
    }

    /** 그날 스냅샷이 바뀌었으니(수집, 재수집) 그날을 기준일로 하는 저장분을 버린다. */
    fun forgetDay(to: LocalDate) {
        if (!enabled) return
        try {
            tx.executeWithoutResult {
                jdbc.update("DELETE FROM ranking_store_runs WHERE to_day = ?", Date.valueOf(to))
                jdbc.update("DELETE FROM ranking_store WHERE to_day = ?", Date.valueOf(to))
            }
        } catch (e: Exception) {
            log.warn("ranking store forget failed for {}: {}", to, e.message)
        }
    }

    /** 기준일이 before보다 오래된 저장분을 지운다. */
    fun prune(before: LocalDate) {
        if (!enabled) return
        try {
            jdbc.update("DELETE FROM ranking_store_runs WHERE to_day < ?", Date.valueOf(before))
            jdbc.update("DELETE FROM ranking_store WHERE to_day < ?", Date.valueOf(before))
        } catch (e: Exception) {
            log.warn("ranking store prune failed: {}", e.message)
        }
    }

    private fun delete(to: LocalDate, from: LocalDate) {
        jdbc.update("DELETE FROM ranking_store_runs WHERE to_day = ? AND from_day = ?", Date.valueOf(to), Date.valueOf(from))
        jdbc.update("DELETE FROM ranking_store WHERE to_day = ? AND from_day = ?", Date.valueOf(to), Date.valueOf(from))
    }

    companion object {
        private const val BATCH = 1000
    }
}
