package io.github.hiyuuna.trendtaker.community

import io.github.hiyuuna.trendtaker.alert.SlackNotifier
import io.github.hiyuuna.trendtaker.github.GitHubClient
import io.github.hiyuuna.trendtaker.github.GitHubRepo
import io.github.hiyuuna.trendtaker.repo.RepoRepository
import jakarta.persistence.EntityManager
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.anyString
import org.mockito.BDDMockito.given
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@SpringBootTest
@Transactional
class CommunityServiceTest {

    @MockitoBean
    lateinit var gitHubClient: GitHubClient

    @Autowired
    lateinit var service: CommunityService

    @Autowired
    lateinit var jdbc: JdbcTemplate

    @Autowired
    lateinit var repoRepository: RepoRepository

    @Autowired
    lateinit var entityManager: EntityManager

    private val now = Instant.parse("2099-07-01T00:00:00Z")

    private fun gitHubRepo(id: Long, fullName: String) = GitHubRepo(
        id = id, fullName = fullName, description = null, language = null, stargazersCount = 10, forksCount = 0,
        openIssuesCount = 0, createdAt = now, pushedAt = now, htmlUrl = "https://github.com/$fullName", fork = false, archived = false,
    )

    @Test
    fun onlyAnsweredPublicFeedbackAppearsInQna() {
        service.submitFeedback("question", "검색이 안 돼요 공개 질문", true, null, "10.8.0.1", now)
        service.submitFeedback("bug", "비공개로 보낸 버그 제보", false, null, "10.8.0.1", now)
        service.submitFeedback("question", "답이 아직 없는 공개 질문", true, null, "10.8.0.1", now)
        jdbc.update("UPDATE feedback SET answer = '고쳤어요', answered_at = ? WHERE body LIKE '검색이%' OR body LIKE '비공개%'", java.sql.Timestamp.from(now))

        val qna = service.qna()

        assertEquals(listOf("검색이 안 돼요 공개 질문"), qna.filter { it.answeredAt == now }.map { it.body })
    }

    @Test
    fun feedbackIsCheckedAndLimitedPerIp() {
        assertEquals(FeedbackResult.Invalid, service.submitFeedback("rant", "아무 종류나 보냄", true, null, "10.8.1.1", now))
        assertEquals(FeedbackResult.Invalid, service.submitFeedback("bug", "짧음", true, null, "10.8.1.1", now))
        assertEquals(FeedbackResult.Invalid, service.submitFeedback("bug", "가".repeat(1001), true, null, "10.8.1.1", now))
        repeat(5) { assertEquals(FeedbackResult.Saved, service.submitFeedback("bug", "버그 제보 $it 번째", false, null, "10.8.1.2", now)) }

        assertEquals(FeedbackResult.TooMany, service.submitFeedback("bug", "여섯 번째 제보", false, null, "10.8.1.2", now))
    }

    @Test
    fun repoRequestsAreCheckedAgainstGitHubAndCounted() {
        given(gitHubClient.getRepositoryByName("Octo/Requested")).willReturn(gitHubRepo(950001, "octo/requested"))
        given(gitHubClient.getRepositoryByName("octo/missing")).willReturn(null)

        assertEquals(RepoRequestResult.Requested(1), service.requestRepo("https://github.com/Octo/Requested/", "10.8.2.1", now))
        assertEquals(RepoRequestResult.Requested(2), service.requestRepo("Octo/Requested", "10.8.2.2", now))
        assertEquals(RepoRequestResult.NotFound, service.requestRepo("octo/missing", "10.8.2.1", now))
        assertEquals(RepoRequestResult.Invalid, service.requestRepo("not a repo", "10.8.2.1", now))
    }

    @Test
    fun approvedRequestBecomesTrackedRepo() {
        given(gitHubClient.getRepositoryByName(anyString())).willReturn(gitHubRepo(950002, "octo/approved"))
        service.requestRepo("octo/approved", "10.8.3.1", now)
        jdbc.update("UPDATE repo_requests SET status = 'approved' WHERE full_name = 'octo/approved'")

        service.addApprovedRepos()
        // 테스트 전체가 한 트랜잭션이라 JPA로 저장한 리포는 아직 DB에 쓰이지 않았다. JdbcTemplate으로 세기 전에 내보낸다.
        entityManager.flush()

        assertEquals("added", jdbc.queryForObject("SELECT status FROM repo_requests WHERE full_name = 'octo/approved'", String::class.java))
        assertTrue(jdbc.queryForObject("SELECT COUNT(*) FROM repositories WHERE id = 950002", Int::class.java)!! == 1)
    }

    @Test
    fun approvedRequestThatKeepsFailingIsGivenUp() {
        given(gitHubClient.getRepositoryByName("octo/broken")).willReturn(gitHubRepo(950003, "octo/broken"))
        service.requestRepo("octo/broken", "10.8.4.1", now)
        jdbc.update("UPDATE repo_requests SET status = 'approved' WHERE full_name = 'octo/broken'")
        given(gitHubClient.getRepositoryByName("octo/broken")).willThrow(IllegalStateException("boom"))
        fun status() = jdbc.queryForObject("SELECT status FROM repo_requests WHERE full_name = 'octo/broken'", String::class.java)

        repeat(CommunityService.MAX_ADD_ATTEMPTS - 1) { service.addApprovedRepos() }
        assertEquals("approved", status())

        service.addApprovedRepos()
        assertEquals("failed", status())
    }

    @Test
    fun checksAgainstGitHubAreLimitedForEveryoneTogether() {
        // 한 시간 치 횟수를 다 쓰므로 다른 테스트와 나눠 쓰지 않는 서비스로 본다.
        val service = CommunityService(jdbc, gitHubClient, repoRepository, SlackNotifier("", ""))
        val results = (1..121).map { service.requestRepo("octo/no-such-$it", "10.77.${it / 250}.${it % 250}", now) }

        assertEquals(RepoRequestResult.NotFound, results.first())
        assertEquals(RepoRequestResult.TryLater, results.last())
    }

    @Test
    fun terminalControlCharactersAreRemovedFromFeedback() {
        service.submitFeedback("bug", "첫 줄\u001b[2J\u0007\n둘째 줄\u0000 끝", false, null, "10.8.2.1", now)

        val saved = jdbc.queryForObject("SELECT body FROM feedback WHERE body LIKE '첫 줄%'", String::class.java)
        assertEquals("첫 줄[2J\n둘째 줄 끝", saved)
    }

    @Test
    fun gitHubTroubleAsksToTryLaterInsteadOfFailing() {
        given(gitHubClient.getRepositoryByName("octo/unlucky")).willThrow(IllegalStateException("GitHub is down"))

        assertEquals(RepoRequestResult.TryLater, service.requestRepo("octo/unlucky", "10.8.3.1", now))
    }
}
