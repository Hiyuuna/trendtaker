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

    fun deleteSession(tokenHash: ByteArray) {
        jdbc.update("DELETE FROM sessions WHERE token_hash = ?", tokenHash)
    }

    fun deleteExpiredSessions(now: Instant): Int =
        jdbc.update("DELETE FROM sessions WHERE expires_at <= ?", Timestamp.from(now))

    fun savedRepos(userId: Long): List<String> =
        jdbc.queryForList("SELECT full_name FROM saved_repos WHERE user_id = ? ORDER BY saved_at DESC, full_name", String::class.java, userId)
            .filterNotNull()

    /**
     * 담은 목록을 통째로 바꾼다. 남아 있는 리포는 처음 담은 날짜를 지키고, 새로 담은 리포만 지금 날짜로 넣는다.
     * names는 앞에 있을수록 최근에 담은 것이라, 같은 시각에 넣을 때 순서를 지키려고 1마이크로초씩 차이를 둔다.
     */
    @Transactional
    fun replaceSavedRepos(userId: Long, names: List<String>, now: Instant) {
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
