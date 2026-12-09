package io.github.hiyuuna.trendtaker.history

import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.core.RowMapper
import org.springframework.stereotype.Repository
import org.springframework.transaction.annotation.Transactional
import java.sql.Date
import java.sql.Timestamp
import java.time.Instant

data class BackfillTarget(val repoId: Long, val fullName: String, val stars: Int)

/** 추정한 별 추이는 화면 그래프에만 쓰고 순위 계산에는 쓰지 않아서, JPA 엔티티 없이 SQL로 다룬다. */
@Repository
class StarHistoryStore(private val jdbc: JdbcTemplate) {

    fun points(repoId: Long): List<EstimatedPoint> =
        jdbc.query(
            "SELECT day, stars FROM star_history WHERE repo_id = ? ORDER BY day",
            RowMapper { rs, _ -> EstimatedPoint(rs.getDate("day").toLocalDate(), rs.getInt("stars")) },
            repoId,
        )

    /** 가장 최근 수집 날에 찍힌 리포 중 아직 채우지 않은 것을, 별이 많은 순서로 고른다. */
    fun targets(limit: Int): List<BackfillTarget> =
        jdbc.query(
            """
            SELECT r.id, r.full_name, s.stars
            FROM repositories r
            JOIN repo_snapshots s ON s.repo_id = r.id
                AND s.captured_on = (SELECT MAX(captured_on) FROM repo_snapshots)
            LEFT JOIN star_history_fills f ON f.repo_id = r.id
            WHERE f.repo_id IS NULL
            ORDER BY s.stars DESC, r.id
            LIMIT ?
            """.trimIndent(),
            RowMapper { rs, _ -> BackfillTarget(rs.getLong("id"), rs.getString("full_name"), rs.getInt("stars")) },
            limit,
        )

    /** 한 리포의 추이를 통째로 바꾸고 채운 기록을 남긴다. 중간에 실패하면 둘 다 되돌린다. */
    @Transactional
    fun replace(repoId: Long, points: List<EstimatedPoint>, requests: Int, capped: Boolean, now: Instant) {
        jdbc.update("DELETE FROM star_history WHERE repo_id = ?", repoId)
        if (points.isNotEmpty()) {
            jdbc.batchUpdate(
                "INSERT INTO star_history (repo_id, day, stars) VALUES (?, ?, ?)",
                points.map { arrayOf<Any>(repoId, Date.valueOf(it.date), it.stars) },
            )
        }
        jdbc.update(
            """
            INSERT INTO star_history_fills (repo_id, filled_at, requests, capped) VALUES (?, ?, ?, ?)
            ON DUPLICATE KEY UPDATE filled_at = VALUES(filled_at), requests = VALUES(requests), capped = VALUES(capped)
            """.trimIndent(),
            repoId, Timestamp.from(now), requests, capped,
        )
    }

}
