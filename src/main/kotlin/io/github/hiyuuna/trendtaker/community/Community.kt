package io.github.hiyuuna.trendtaker.community

import io.github.hiyuuna.trendtaker.alert.SlackNotifier
import io.github.hiyuuna.trendtaker.auth.AttemptLimiter
import io.github.hiyuuna.trendtaker.github.GitHubClient
import io.github.hiyuuna.trendtaker.github.GitHubRateLimitException
import io.github.hiyuuna.trendtaker.repo.Repo
import io.github.hiyuuna.trendtaker.repo.RepoName
import io.github.hiyuuna.trendtaker.repo.RepoRepository
import org.slf4j.LoggerFactory
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.core.RowMapper
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Service
import java.sql.Timestamp
import java.time.Duration
import java.time.Instant

data class Notice(val id: Long, val title: String, val body: String, val publishedAt: Instant)

data class QnaItem(val id: Long, val kind: String, val body: String, val answer: String, val answeredAt: Instant)

data class MyFeedback(val id: Long, val kind: String, val body: String, val publicOk: Boolean, val createdAt: Instant, val answer: String?, val answeredAt: Instant?)

enum class FeedbackKind { SUGGESTION, BUG, REPO, QUESTION }

sealed interface FeedbackResult {
    data object Saved : FeedbackResult
    data object Invalid : FeedbackResult
    data object TooMany : FeedbackResult
}

sealed interface RepoRequestResult {
    data class Requested(val requesters: Int) : RepoRequestResult
    data object AlreadyTracked : RepoRequestResult
    data object NotFound : RepoRequestResult
    data object Invalid : RepoRequestResult
    data object TooMany : RepoRequestResult
    data object TryLater : RepoRequestResult
}

/**
 * 공지, 건의와 Q&A, 리포 제보. 웹에서는 읽기와 보내기만 하고, 공지 쓰기, 답변, 승인은 서버 안 스크립트(deploy/community.sh)로만 한다.
 * 관리자 화면을 두지 않아서 관리자 계정이라는 공격 지점이 없다.
 */
@Service
class CommunityService(
    private val jdbc: JdbcTemplate,
    private val gitHubClient: GitHubClient,
    private val repoRepository: RepoRepository,
    private val slackNotifier: SlackNotifier,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    // 건의는 IP당 하루 5개, 리포 제보는 IP당 하루 10개. IP는 메모리에서만 센다.
    private val feedbackPerIp = AttemptLimiter(limit = 5, window = Duration.ofDays(1))
    private val requestsPerIp = AttemptLimiter(limit = 10, window = Duration.ofDays(1))
    // 여러 IP로 나눠 보내도 DB와 Slack이 글로 덮이지 않게 전체 개수도 묶는다.
    private val feedbackTotal = AttemptLimiter(limit = 200, window = Duration.ofDays(1))
    // 제보를 확인할 때 쓰는 GitHub 요청은 수집과 한도를 같이 쓴다. 제보가 몰려 그날 수집이 막히지 않게 한다.
    private val gitHubChecks = AttemptLimiter(limit = 120, window = Duration.ofHours(1))

    fun notices(limit: Int = 10): List<Notice> =
        jdbc.query(
            "SELECT id, title, body, published_at FROM notices WHERE hidden = FALSE ORDER BY published_at DESC LIMIT ?",
            RowMapper { rs, _ -> Notice(rs.getLong("id"), rs.getString("title"), rs.getString("body"), rs.getTimestamp("published_at").toInstant()) },
            limit,
        )

    /** 운영자가 답했고, 보낸 사람이 공개에 동의했고, 숨기지 않은 글만 공개한다. */
    fun qna(limit: Int = 50): List<QnaItem> =
        jdbc.query(
            """
            SELECT id, kind, body, answer, answered_at FROM feedback
            WHERE public_ok = TRUE AND answer IS NOT NULL AND hidden = FALSE
            ORDER BY answered_at DESC LIMIT ?
            """.trimIndent(),
            RowMapper { rs, _ ->
                QnaItem(rs.getLong("id"), rs.getString("kind"), rs.getString("body"), rs.getString("answer"), rs.getTimestamp("answered_at").toInstant())
            },
            limit,
        )

    fun myFeedback(userId: Long): List<MyFeedback> =
        jdbc.query(
            "SELECT id, kind, body, public_ok, created_at, answer, answered_at FROM feedback WHERE user_id = ? ORDER BY created_at DESC LIMIT 50",
            RowMapper { rs, _ ->
                MyFeedback(
                    rs.getLong("id"), rs.getString("kind"), rs.getString("body"), rs.getBoolean("public_ok"),
                    rs.getTimestamp("created_at").toInstant(), rs.getString("answer"), rs.getTimestamp("answered_at")?.toInstant(),
                )
            },
            userId,
        )

    fun submitFeedback(kind: String, body: String, publicOk: Boolean, userId: Long?, ip: String, now: Instant = Instant.now()): FeedbackResult {
        val parsed = FeedbackKind.entries.firstOrNull { it.name.equals(kind, ignoreCase = true) } ?: return FeedbackResult.Invalid
        // 글은 서버 터미널에서도 읽는다(deploy/community.sh). 화면을 지우거나 글자를 바꿔치기하는 제어 문자가 섞이지 않게 줄바꿈과 탭만 남긴다.
        val text = body.filter { !it.isISOControl() || it == '\n' || it == '\t' }.trim()
        if (text.length !in MIN_BODY..MAX_BODY) return FeedbackResult.Invalid
        if (!feedbackPerIp.tryTake(ip) || !feedbackTotal.tryTake(ALL)) return FeedbackResult.TooMany
        jdbc.update(
            "INSERT INTO feedback (kind, body, public_ok, user_id, created_at) VALUES (?, ?, ?, ?, ?)",
            parsed.name.lowercase(), text, publicOk, userId, Timestamp.from(now),
        )
        // 본문은 Slack(외부 서비스)에 보내지 않고, 새 글이 왔다는 사실만 알린다.
        slackNotifier.send("새 건의 1건 (${parsed.name.lowercase()})")
        return FeedbackResult.Saved
    }

    /**
     * 수집해 달라는 리포를 받는다. GitHub에 실제로 있는 리포인지 확인하고, 이미 수집하는 리포면 알려 준다.
     * 같은 리포를 다시 제보하면 제보 수만 늘린다.
     */
    fun requestRepo(rawName: String, ip: String, now: Instant = Instant.now()): RepoRequestResult {
        val name = rawName.trim().removePrefix("https://github.com/").trimEnd('/')
        val parts = name.split("/")
        if (parts.size != 2 || !RepoName.isPlausible(parts[0], parts[1])) return RepoRequestResult.Invalid
        if (!requestsPerIp.tryTake(ip)) return RepoRequestResult.TooMany
        if (repoRepository.findFirstByFullNameOrderByUpdatedAtDesc(name) != null) return RepoRequestResult.AlreadyTracked
        if (!gitHubChecks.tryTake(ALL)) return RepoRequestResult.TryLater
        val repo = try {
            gitHubClient.getRepositoryByName(name)
        } catch (e: GitHubRateLimitException) {
            return RepoRequestResult.TryLater
        } catch (e: Exception) {
            // GitHub 장애, 시간 초과, 만료된 토큰. 제보한 사람이 고칠 수 있는 일이 아니라서 나중에 다시 하라고 알린다.
            log.warn("checking requested repo on GitHub failed: {}", e.javaClass.simpleName)
            return RepoRequestResult.TryLater
        } ?: return RepoRequestResult.NotFound
        if (repoRepository.existsById(repo.id)) return RepoRequestResult.AlreadyTracked
        jdbc.update(
            """
            INSERT INTO repo_requests (full_name, repo_id, requesters, first_requested_at, status) VALUES (?, ?, 1, ?, 'pending')
            ON DUPLICATE KEY UPDATE requesters = requesters + 1
            """.trimIndent(),
            repo.fullName, repo.id, Timestamp.from(now),
        )
        val requesters = jdbc.queryForObject("SELECT requesters FROM repo_requests WHERE full_name = ?", Int::class.java, repo.fullName) ?: 1
        // 처음 들어온 제보만 알린다. 같은 리포를 여러 번 제보해도 알림이 쌓이지 않게 한다.
        // 리포 이름은 GitHub에 공개된 값이라 보내고, 제보한 사람 정보(IP 등)는 보내지 않는다.
        if (requesters == 1) slackNotifier.send("문의가 들어왔어요! 새 리포 추가 요청이에요 (${repo.fullName})")
        return RepoRequestResult.Requested(requesters)
    }

    /**
     * 운영자가 승인한 제보 리포를 수집 대상에 넣는다. 다음 수집부터 다른 리포와 같은 기준(별 증가)으로만 순위에 오른다.
     * 5분마다 돈다. 승인된 제보가 없으면 GitHub 요청 없이 DB만 한 번 보고 끝난다. 한도에 걸리면 다음에 이어 한다.
     *
     * 한도가 아닌 오류로 같은 리포가 MAX_ADD_ATTEMPTS번 실패하면 상태를 failed로 바꾸고 그만둔다.
     * 예전에는 상태를 그대로 둬서, 고쳐지지 않는 오류가 난 리포 하나를 5분마다 끝없이 다시 시도했다
     * (GitHub 요청과 경고 로그가 계속 쌓이고, 그런 리포가 50개가 되면 뒤의 승인 건이 처리되지 않는다).
     * 횟수는 메모리에만 둔다. 서버를 다시 켜면 처음부터 세지만 그때도 정해진 횟수만 더 시도한다.
     */
    @Scheduled(fixedDelay = 5 * 60 * 1000L, initialDelay = 5 * 60 * 1000L)
    fun addApprovedRepos() {
        val approved = jdbc.queryForList("SELECT full_name FROM repo_requests WHERE status = 'approved' LIMIT 50", String::class.java)
            .filterNotNull()
        for (name in approved) {
            try {
                val item = gitHubClient.getRepositoryByName(name)
                if (item != null && !repoRepository.existsById(item.id)) {
                    val now = Instant.now()
                    repoRepository.save(
                        Repo(
                            id = item.id,
                            fullName = item.fullName,
                            description = item.description,
                            language = item.language,
                            htmlUrl = item.htmlUrl,
                            topics = item.topics,
                            fork = item.fork,
                            archived = item.archived,
                            createdAt = item.createdAt,
                            pushedAt = item.pushedAt,
                            firstSeenAt = now,
                            updatedAt = now,
                        ).apply { applyMetadata(item) },
                    )
                }
                val status = if (item == null) "gone" else "added"
                jdbc.update("UPDATE repo_requests SET status = ?, decided_at = ? WHERE full_name = ?", status, Timestamp.from(Instant.now()), name)
            } catch (e: GitHubRateLimitException) {
                log.warn("repo requests paused by rate limit until {}", e.resetAt)
                return
            } catch (e: Exception) {
                val attempts = addFailures.merge(name, 1, Int::plus) ?: 1
                log.warn("adding requested repo {} failed ({}/{}): {}", name, attempts, MAX_ADD_ATTEMPTS, e.message)
                if (attempts >= MAX_ADD_ATTEMPTS) {
                    addFailures.remove(name)
                    jdbc.update("UPDATE repo_requests SET status = 'failed', decided_at = ? WHERE full_name = ?", Timestamp.from(Instant.now()), name)
                }
                continue
            }
            addFailures.remove(name)
        }
    }

    private val addFailures = java.util.concurrent.ConcurrentHashMap<String, Int>()

    companion object {
        const val MAX_ADD_ATTEMPTS = 3
        const val MIN_BODY = 5
        const val MAX_BODY = 1000
        private const val ALL = "all"
    }
}
