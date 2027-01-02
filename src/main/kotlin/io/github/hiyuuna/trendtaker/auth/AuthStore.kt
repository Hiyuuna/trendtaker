package io.github.hiyuuna.trendtaker.auth

import org.springframework.dao.DuplicateKeyException
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.core.RowMapper
import org.springframework.jdbc.support.GeneratedKeyHolder
import org.springframework.stereotype.Repository
import org.springframework.transaction.annotation.Transactional
import java.sql.Statement
import java.sql.Timestamp
import java.time.Instant

data class Account(val id: Long, val username: String, val passwordHash: String)

/** 로그인된 기기 한 줄. 토큰 해시 대신 번호로 가리키고, 기기 정보는 날짜뿐이다. */
data class SessionRow(val id: Long, val tokenHash: ByteArray, val createdAt: Instant, val lastUsedAt: Instant?)

/** 계정, 로그인 토큰, 담은 리포를 SQL로 다룬다. 순위 계산과 상관없는 테이블이라 JPA 엔티티로 만들지 않았다. */
@Repository
class AuthStore(private val jdbc: JdbcTemplate) {

    private val accountMapper = RowMapper { rs, _ -> Account(rs.getLong("id"), rs.getString("username"), rs.getString("password_hash")) }

    /** 같은 아이디가 이미 있으면 null. 동시에 같은 아이디로 가입해도 유니크 키가 하나만 남긴다. */
    fun createAccount(username: String, passwordHash: String, now: Instant): Long? {
        val keys = GeneratedKeyHolder()
        return try {
            jdbc.update({ con ->
                con.prepareStatement(
                    "INSERT INTO users (username, password_hash, created_at) VALUES (?, ?, ?)",
                    Statement.RETURN_GENERATED_KEYS,
                ).apply {
                    setString(1, username)
                    setString(2, passwordHash)
                    setTimestamp(3, Timestamp.from(now))
                }
            }, keys)
            keys.key?.toLong()
        } catch (e: DuplicateKeyException) {
            null
        }
    }

    fun findByUsername(username: String): Account? =
        jdbc.query("SELECT id, username, password_hash FROM users WHERE username = ?", accountMapper, username).firstOrNull()

    fun findById(id: Long): Account? =
        jdbc.query("SELECT id, username, password_hash FROM users WHERE id = ?", accountMapper, id).firstOrNull()

    fun recordLogin(id: Long, now: Instant, newHash: String?) {
        if (newHash == null) {
            jdbc.update("UPDATE users SET last_login_at = ? WHERE id = ?", Timestamp.from(now), id)
        } else {
            jdbc.update("UPDATE users SET last_login_at = ?, password_hash = ? WHERE id = ?", Timestamp.from(now), newHash, id)
        }
    }

    /** 탈퇴. 로그인 토큰과 담은 리포는 외래 키(ON DELETE CASCADE)로 함께 지워진다. */
    fun deleteAccount(id: Long) {
        jdbc.update("DELETE FROM users WHERE id = ?", id)
    }

    fun createSession(tokenHash: ByteArray, userId: Long, now: Instant, expiresAt: Instant) {
        jdbc.update(
            "INSERT INTO sessions (token_hash, user_id, created_at, expires_at) VALUES (?, ?, ?, ?)",
            tokenHash, userId, Timestamp.from(now), Timestamp.from(expiresAt),
        )
    }

    /** 최근에 쓴 기기 keep개만 남긴다. 로그인을 되풀이해서 세션 행을 끝없이 늘리지 못하게 한다. */
    fun keepRecentSessions(userId: Long, keep: Int): Int =
        jdbc.update(
            """
            DELETE FROM sessions WHERE user_id = ? AND id NOT IN (
              SELECT id FROM (
                SELECT id FROM sessions WHERE user_id = ?
                ORDER BY COALESCE(last_used_at, created_at) DESC, id DESC LIMIT ?
              ) recent
            )
            """.trimIndent(),
            userId, userId, keep,
        )

    /** 만료되지 않은 토큰의 계정. */
    fun findSessionAccount(tokenHash: ByteArray, now: Instant): Account? =
        jdbc.query(
            """
            SELECT u.id, u.username, u.password_hash
            FROM sessions s JOIN users u ON u.id = s.user_id
            WHERE s.token_hash = ? AND s.expires_at > ?
            """.trimIndent(),
            accountMapper, tokenHash, Timestamp.from(now),
        ).firstOrNull()

    /** 마지막으로 쓴 시각을 남긴다. 요청마다 쓰지 않게, 기록이 없거나 한 시간보다 오래됐을 때만 바꾼다. */
    fun touchSession(tokenHash: ByteArray, now: Instant) {
        jdbc.update(
            "UPDATE sessions SET last_used_at = ? WHERE token_hash = ? AND (last_used_at IS NULL OR last_used_at < ?)",
            Timestamp.from(now), tokenHash, Timestamp.from(now.minusSeconds(3600)),
        )
    }

    fun sessions(userId: Long, now: Instant): List<SessionRow> =
        jdbc.query(
            """
            SELECT id, token_hash, created_at, last_used_at FROM sessions
            WHERE user_id = ? AND expires_at > ?
            ORDER BY COALESCE(last_used_at, created_at) DESC, id DESC
            """.trimIndent(),
            RowMapper { rs, _ ->
                SessionRow(
                    rs.getLong("id"),
                    rs.getBytes("token_hash"),
                    rs.getTimestamp("created_at").toInstant(),
                    rs.getTimestamp("last_used_at")?.toInstant(),
                )
            },
            userId, Timestamp.from(now),
        )

    /** 자기 세션만 지울 수 있게 사용자 번호를 같이 건다. 지운 개수를 돌려준다. */
    fun deleteSessionById(userId: Long, sessionId: Long): Int =
        jdbc.update("DELETE FROM sessions WHERE id = ? AND user_id = ?", sessionId, userId)

    /** 지금 쓰는 세션만 남기고 이 사용자의 나머지 세션을 지운다. */
    fun deleteOtherSessions(userId: Long, keepTokenHash: ByteArray?): Int =
        if (keepTokenHash == null) {
            jdbc.update("DELETE FROM sessions WHERE user_id = ?", userId)
        } else {
            jdbc.update("DELETE FROM sessions WHERE user_id = ? AND token_hash <> ?", userId, keepTokenHash)
        }

    /** 확인한 비밀번호(oldHash)가 그사이 바뀌지 않았을 때만 바꾼다. 바꿨으면 true. */
    fun changePassword(userId: Long, oldHash: String, newHash: String, now: Instant): Boolean =
        jdbc.update(
            "UPDATE users SET password_hash = ?, password_changed_at = ? WHERE id = ? AND password_hash = ?",
            newHash, Timestamp.from(now), userId, oldHash,
        ) > 0

    /**
     * 같은 계정의 담은 목록을 한 번에 한 요청만 바꾸게 한다. 기기 두 대가 동시에 저장하면 둘 다 "아직 없는 리포"로 보고 넣다가
     * 한쪽이 중복 오류로 실패하고, 개수 한도도 넘는다. 트랜잭션이 끝날 때까지 잡고, 계정이 없으면 false.
     */
    private fun lockAccount(userId: Long): Boolean =
        jdbc.queryForList("SELECT id FROM users WHERE id = ? FOR UPDATE", Long::class.java, userId).isNotEmpty()

    fun deleteSession(tokenHash: ByteArray) {
        jdbc.update("DELETE FROM sessions WHERE token_hash = ?", tokenHash)
    }

    fun deleteExpiredSessions(now: Instant): Int =
        jdbc.update("DELETE FROM sessions WHERE expires_at <= ?", Timestamp.from(now))

    fun savedRepos(userId: Long): List<String> =
        jdbc.queryForList("SELECT full_name FROM saved_repos WHERE user_id = ? ORDER BY saved_at DESC, full_name", String::class.java, userId)
            .filterNotNull()

    /** 메모가 있는 담은 리포만, 리포 이름과 메모. */
    fun savedNotes(userId: Long): Map<String, String> =
        jdbc.query(
            "SELECT full_name, note FROM saved_repos WHERE user_id = ? AND note IS NOT NULL",
            RowMapper { rs, _ -> rs.getString("full_name") to rs.getString("note") },
            userId,
        ).toMap()

    /** 담은 리포에만 메모를 단다. 담지 않은 리포면 0을 돌려준다. null이면 메모를 지운다. */
    fun setNote(userId: Long, fullName: String, note: String?): Int =
        jdbc.update("UPDATE saved_repos SET note = ? WHERE user_id = ? AND full_name = ?", note, userId, fullName)

    /** 리포 하나를 담는다. 이미 담은 리포면 처음 담은 날짜를 그대로 둔다. 이미 max개를 담았으면 담지 않고 false. */
    @Transactional
    fun addSavedRepo(userId: Long, fullName: String, max: Int, now: Instant): Boolean {
        if (!lockAccount(userId) || isSaved(userId, fullName)) return true
        if (countSaved(userId) >= max) return false
        jdbc.update("INSERT INTO saved_repos (user_id, full_name, saved_at) VALUES (?, ?, ?)", userId, fullName, Timestamp.from(now))
        return true
    }

    /** 리포 하나를 뺀다. 메모도 같은 행에 있어서 함께 지워진다. */
    fun removeSavedRepo(userId: Long, fullName: String): Int =
        jdbc.update("DELETE FROM saved_repos WHERE user_id = ? AND full_name = ?", userId, fullName)

    private fun isSaved(userId: Long, fullName: String): Boolean =
        (jdbc.queryForObject("SELECT COUNT(*) FROM saved_repos WHERE user_id = ? AND full_name = ?", Int::class.java, userId, fullName) ?: 0) > 0

    private fun countSaved(userId: Long): Int =
        jdbc.queryForObject("SELECT COUNT(*) FROM saved_repos WHERE user_id = ?", Int::class.java, userId) ?: 0

    /**
     * 담은 목록을 통째로 바꾼다. 남아 있는 리포는 처음 담은 날짜를 지키고, 새로 담은 리포만 지금 날짜로 넣는다.
     * names는 앞에 있을수록 최근에 담은 것이라, 같은 시각에 넣을 때 순서를 지키려고 1마이크로초씩 차이를 둔다.
     */
    @Transactional
    fun replaceSavedRepos(userId: Long, names: List<String>, now: Instant) {
        if (!lockAccount(userId)) return
        val existing = savedRepos(userId).associateBy { it.lowercase() }
        val keep = names.map { it.lowercase() }.toSet()
        existing.filterKeys { it !in keep }.values.forEach {
            jdbc.update("DELETE FROM saved_repos WHERE user_id = ? AND full_name = ?", userId, it)
        }
        val added = names.filter { it.lowercase() !in existing }
        if (added.isEmpty()) return
        jdbc.batchUpdate(
            "INSERT INTO saved_repos (user_id, full_name, saved_at) VALUES (?, ?, ?)",
            added.mapIndexed { i, name -> arrayOf<Any>(userId, name, Timestamp.from(now.minusNanos(i * 1000L))) },
        )
    }
}
