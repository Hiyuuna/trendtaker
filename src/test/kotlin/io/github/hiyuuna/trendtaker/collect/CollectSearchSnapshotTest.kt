package io.github.hiyuuna.trendtaker.collect

import io.github.hiyuuna.trendtaker.github.GitHubClient
import io.github.hiyuuna.trendtaker.github.GitHubRepo
import io.github.hiyuuna.trendtaker.github.SearchResponse
import io.github.hiyuuna.trendtaker.repo.RepoRepository
import io.github.hiyuuna.trendtaker.repo.RepoSnapshotRepository
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.anyInt
import org.mockito.ArgumentMatchers.anyString
import org.mockito.ArgumentMatchers.eq
import org.mockito.BDDMockito.given
import org.mockito.Mockito.never
import org.mockito.Mockito.times
import org.mockito.Mockito.verify
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.test.context.TestPropertySource
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** 기간을 나눠 검색하고, 검색 결과를 그날 스냅샷으로 바로 쓰는 탐색. */
@SpringBootTest
@Transactional
@TestPropertySource(
    properties = [
        "collect.discover-window-days=10",
        "collect.discover-pages=2",
        "collect.search-snapshot=true",
        "collect.search-delay-ms=0",
    ],
)
class CollectSearchSnapshotTest {

    @Autowired
    lateinit var collectService: CollectService

    @Autowired
    lateinit var repoRepository: RepoRepository

    @Autowired
    lateinit var snapshotRepository: RepoSnapshotRepository

    @MockitoBean
    lateinit var gitHubClient: GitHubClient

    @MockitoBean
    lateinit var rateLimitWaiter: RateLimitWaiter

    private val day = Instant.parse("2026-12-17T01:00:00Z")

    private fun repo(id: Long, stars: Int = 100) = GitHubRepo(
        id = id,
        fullName = "octocat/window-$id",
        description = null,
        language = "Rust",
        stargazersCount = stars,
        forksCount = 7,
        openIssuesCount = 3,
        createdAt = Instant.parse("2026-12-10T00:00:00Z"),
        pushedAt = null,
        htmlUrl = "https://github.com/octocat/window-$id",
        topics = emptyList(),
        fork = false,
        archived = false,
        size = 512,
    )

    // Mockito의 eq()는 실제로 null을 돌려준다. Kotlin의 String 자리에 null이 들어가면 바로 터지므로 값으로 채운다.
    private fun query(text: String): String = eq(text) ?: text

    private fun page(firstId: Long, count: Int) = SearchResponse(count, (0 until count).map { repo(firstId + it) })

    @Test
    fun eachWindowIsSearchedSeparately() {
        given(gitHubClient.searchRepositories(anyString(), anyInt(), anyInt())).willReturn(page(940000L, 1))

        collectService.collect(day)

        // 30일을 10일씩 나눈 3구간. 결과가 한 페이지보다 적으면 다음 페이지는 묻지 않는다.
        verify(gitHubClient).searchRepositories(query("created:2026-12-08..2026-12-17 stars:>50"), anyInt(), eq(1))
        verify(gitHubClient).searchRepositories(query("created:2026-11-28..2026-12-07 stars:>50"), anyInt(), eq(1))
        verify(gitHubClient).searchRepositories(query("created:2026-11-18..2026-11-27 stars:>50"), anyInt(), eq(1))
        verify(gitHubClient, never()).searchRepositories(anyString(), anyInt(), eq(2))
    }

    @Test
    fun searchResultBecomesTodaysSnapshotWithoutAnotherRequest() {
        given(gitHubClient.searchRepositories(anyString(), anyInt(), anyInt())).willReturn(page(940100L, 2))

        val result = collectService.collect(day)

        val snapshot = snapshotRepository.findByRepoIdAndCapturedOn(940100L, LocalDate.parse("2026-12-17"))!!
        assertEquals(100, snapshot.stars)
        assertEquals(7, snapshot.forks)
        assertEquals(3, snapshot.openIssues)
        assertEquals(512, snapshot.sizeKb)
        // 검색 결과에는 Watch 수가 없다.
        assertNull(snapshot.watchers)
        // 같은 리포가 세 구간에 모두 나와도 스냅샷은 하루 한 번이다.
        assertEquals(2, result?.searchCaptured)
        verify(gitHubClient, never()).getRepository(940100L)
        verify(gitHubClient, never()).getRepository(940101L)
    }

    @Test
    fun knownRepoGetsItsNewDescriptionAndTopicsFromSearch() {
        // 어제 처음 본 리포가 오늘 설명과 토픽을 달고 이름을 바꿨다. 검색으로 찍는 리포는 추적을 건너뛰므로 여기서 맞춰야 한다.
        given(gitHubClient.searchRepositories(anyString(), anyInt(), anyInt())).willReturn(page(940300L, 1))
        collectService.collect(day)
        val renamed = repo(940300L, stars = 180).copy(
            fullName = "octocat/window-renamed",
            description = "Now with a description",
            topics = listOf("agent", "cli"),
            archived = true,
        )
        given(gitHubClient.searchRepositories(anyString(), anyInt(), anyInt())).willReturn(SearchResponse(1, listOf(renamed)))

        collectService.collect(day.plusSeconds(86_400))

        val saved = repoRepository.findById(940300L).orElseThrow()
        assertEquals("octocat/window-renamed", saved.fullName)
        assertEquals("Now with a description", saved.description)
        assertEquals(listOf("agent", "cli"), saved.topics.toList())
        assertTrue(saved.archived)
        verify(gitHubClient, never()).getRepository(940300L)
    }

    @Test
    fun capturedReposCountAsTrackedNotAsEarlierRun() {
        given(gitHubClient.searchRepositories(anyString(), anyInt(), anyInt())).willReturn(page(940200L, 2))

        val result = collectService.collect(day)

        assertEquals(2, result?.discovered)
        assertTrue((result?.tracked ?: 0) >= 2)
        assertEquals(0, result?.alreadyCaptured)
    }

    @Test
    fun fullPageReadsNextPageUpToLimit() {
        given(gitHubClient.searchRepositories(anyString(), anyInt(), eq(1))).willReturn(page(941000L, 100))
        given(gitHubClient.searchRepositories(anyString(), anyInt(), eq(2))).willReturn(page(942000L, 100))

        val result = collectService.collect(day)

        // 페이지 한도가 2라 구간마다 2페이지까지만 본다. 세 구간이 같은 리포를 돌려주므로 새 리포는 200개다.
        verify(gitHubClient, times(3)).searchRepositories(anyString(), anyInt(), eq(2))
        assertEquals(200, result?.discovered)
        assertEquals(200, result?.searchCaptured)
    }

    @Test
    fun incompleteShortPageIsNotTreatedAsTheLastPage() {
        // GitHub가 결과 일부만 돌려준 페이지는 덜 찼어도 끝이 아니다. 다음 페이지를 물어본다.
        given(gitHubClient.searchRepositories(anyString(), anyInt(), eq(1)))
            .willReturn(SearchResponse(500, listOf(repo(944000L)), incompleteResults = true))
        given(gitHubClient.searchRepositories(anyString(), anyInt(), eq(2))).willReturn(page(944100L, 1))

        val result = collectService.collect(day)

        verify(gitHubClient, times(3)).searchRepositories(anyString(), anyInt(), eq(2))
        assertEquals(2, result?.discovered)
        assertNull(result?.discoverError)
    }

    @Test
    fun failureInLaterWindowKeepsEarlierWindows() {
        given(gitHubClient.searchRepositories(query("created:2026-12-08..2026-12-17 stars:>50"), anyInt(), anyInt()))
            .willReturn(page(943000L, 3))
        given(gitHubClient.searchRepositories(query("created:2026-11-28..2026-12-07 stars:>50"), anyInt(), anyInt()))
            .willThrow(RuntimeException("search down"))

        val result = collectService.collect(day)

        assertEquals(3, result?.discovered)
        assertTrue(result?.discoverError?.contains("search down") == true)
        verify(gitHubClient, never()).searchRepositories(query("created:2026-11-18..2026-11-27 stars:>50"), anyInt(), anyInt())
    }
}
