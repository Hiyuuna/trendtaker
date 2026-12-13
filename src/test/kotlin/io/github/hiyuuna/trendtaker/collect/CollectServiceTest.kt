package io.github.hiyuuna.trendtaker.collect

import io.github.hiyuuna.trendtaker.github.GitHubClient
import io.github.hiyuuna.trendtaker.github.GitHubRateLimitException
import io.github.hiyuuna.trendtaker.github.GitHubRepo
import io.github.hiyuuna.trendtaker.github.License
import io.github.hiyuuna.trendtaker.github.Owner
import io.github.hiyuuna.trendtaker.github.SearchResponse
import io.github.hiyuuna.trendtaker.repo.RepoRepository
import io.github.hiyuuna.trendtaker.repo.RepoSnapshotRepository
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.anyInt
import org.mockito.ArgumentMatchers.anyString
import org.mockito.ArgumentMatchers.eq
import org.mockito.BDDMockito.given
import org.mockito.Mockito.never
import org.mockito.Mockito.times
import org.mockito.Mockito.verify
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.test.context.event.ApplicationEvents
import org.springframework.test.context.event.RecordApplicationEvents
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.client.HttpClientErrorException
import java.time.Instant
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@SpringBootTest
@Transactional
@RecordApplicationEvents
class CollectServiceTest {

    @Autowired
    lateinit var events: ApplicationEvents

    @Autowired
    lateinit var collectService: CollectService

    @Autowired
    lateinit var repoRepository: RepoRepository

    @Autowired
    lateinit var snapshotRepository: RepoSnapshotRepository

    @Autowired
    lateinit var collectRunRepository: CollectRunRepository

    @Autowired
    lateinit var collectFailureRepository: CollectFailureRepository

    @MockitoBean
    lateinit var gitHubClient: GitHubClient

    @MockitoBean
    lateinit var rateLimitWaiter: RateLimitWaiter

    private val repoId = 900001L
    private val otherRepoId = 900002L
    private val day1 = Instant.parse("2026-11-23T01:00:00Z")
    private val day2 = Instant.parse("2026-11-24T01:00:00Z")

    private fun repo(
        id: Long = repoId,
        stars: Int = 100,
        pushedAt: Instant? = null,
        subscribers: Int? = null,
    ) = GitHubRepo(
        id = id,
        fullName = "octocat/hello-$id",
        description = null,
        language = "Kotlin",
        stargazersCount = stars,
        forksCount = 5,
        openIssuesCount = 2,
        createdAt = Instant.parse("2020-01-01T00:00:00Z"),
        pushedAt = pushedAt,
        htmlUrl = "https://github.com/octocat/hello-$id",
        topics = listOf("kotlin"),
        fork = false,
        archived = false,
        subscribersCount = subscribers,
    )

    private fun searchReturns(vararg repos: GitHubRepo) {
        given(gitHubClient.searchRepositories(anyString(), anyInt(), anyInt()))
            .willReturn(SearchResponse(repos.size, repos.toList()))
    }

    private fun searchPageReturns(page: Int, firstId: Long, count: Int) {
        val repos = (0 until count).map { repo(id = firstId + it) }
        given(gitHubClient.searchRepositories(anyString(), anyInt(), eq(page)))
            .willReturn(SearchResponse(repos.size, repos))
    }

    private fun starsOn(id: Long, day: String) =
        snapshotRepository.findByRepoIdAndCapturedOn(id, LocalDate.parse(day))?.stars

    @Test
    fun watchersAreSavedFromSubscribersCount() {
        searchReturns(repo())
        given(gitHubClient.getRepository(repoId)).willReturn(repo(subscribers = 42))

        collectService.collect(day1)

        assertEquals(42, snapshotRepository.findByRepoIdAndCapturedOn(repoId, LocalDate.parse("2026-11-23"))?.watchers)
    }

    @Test
    fun githubRequestsOfTheRunAreRecorded() {
        searchReturns(repo())
        given(gitHubClient.getRepository(repoId)).willReturn(repo())
        // 서버가 켜진 뒤 누적된 값이라 수집 전후의 차이만 이번 수집 몫이다.
        given(gitHubClient.requestCount()).willReturn(1_000L, 1_042L)
        given(gitHubClient.notModifiedCount()).willReturn(300L, 330L)

        collectService.collect(day1)

        val run = collectRunRepository.findAll().single()
        assertEquals(42, run.githubRequests)
        assertEquals(30, run.githubNotModified)
    }

    @Test
    fun repoMetadataAndSizeAreSaved() {
        val item = repo().copy(
            size = 2048,
            license = License("MIT"),
            owner = Owner("Organization"),
            homepage = "  https://example.dev  ",
            defaultBranch = "main",
            hasDiscussions = true,
        )
        searchReturns(item)
        given(gitHubClient.getRepository(repoId)).willReturn(item)

        collectService.collect(day1)

        val saved = repoRepository.findById(repoId).get()
        assertEquals("MIT", saved.license)
        assertEquals("Organization", saved.ownerType)
        assertEquals("https://example.dev", saved.homepage)
        assertEquals("main", saved.defaultBranch)
        assertEquals(true, saved.hasDiscussions)
        assertEquals(2048, snapshotRepository.findByRepoIdAndCapturedOn(repoId, LocalDate.parse("2026-11-23"))?.sizeKb)
    }

    @Test
    fun blankHomepageIsStoredAsNull() {
        val item = repo().copy(homepage = "   ")
        searchReturns(item)
        given(gitHubClient.getRepository(repoId)).willReturn(item)

        collectService.collect(day1)

        assertNull(repoRepository.findById(repoId).get().homepage)
    }

    @Test
    fun collectingTwiceOnSameDayKeepsOneSnapshot() {
        searchReturns(repo(stars = 100))
        given(gitHubClient.getRepository(repoId)).willReturn(repo(stars = 100))
        collectService.collect(day1)

        given(gitHubClient.getRepository(repoId)).willReturn(repo(stars = 120))
        val second = collectService.collect(Instant.parse("2026-11-23T10:00:00Z"))

        assertTrue(repoRepository.existsById(repoId))
        assertEquals(100, starsOn(repoId, "2026-11-23"))
        assertEquals(0, second?.tracked)
    }

    @Test
    fun repoMissingFromSearchIsStillTracked() {
        searchReturns(repo(stars = 100))
        given(gitHubClient.getRepository(repoId)).willReturn(repo(stars = 100))
        collectService.collect(day1)

        searchReturns()
        given(gitHubClient.getRepository(repoId)).willReturn(repo(stars = 150))
        collectService.collect(day2)

        assertEquals(150, starsOn(repoId, "2026-11-24"))
    }

    @Test
    fun discoverFailureDoesNotStopTracking() {
        searchReturns(repo(stars = 100))
        given(gitHubClient.getRepository(repoId)).willReturn(repo(stars = 100))
        collectService.collect(day1)

        given(gitHubClient.searchRepositories(anyString(), anyInt(), anyInt())).willThrow(RuntimeException("search down"))
        given(gitHubClient.getRepository(repoId)).willReturn(repo(stars = 130))
        val result = collectService.collect(day2)

        assertNotNull(result?.discoverError)
        assertEquals(1, result.tracked)
        assertEquals(130, starsOn(repoId, "2026-11-24"))
    }

    @Test
    fun oneRepoFailureDoesNotStopOthers() {
        searchReturns(repo(repoId), repo(otherRepoId))
        given(gitHubClient.getRepository(repoId)).willThrow(RuntimeException("server error"))
        given(gitHubClient.getRepository(otherRepoId)).willReturn(repo(otherRepoId, stars = 70))
        val result = collectService.collect(day1)

        assertEquals(1, result?.failed)
        assertEquals(1, result?.tracked)
        assertEquals(70, starsOn(otherRepoId, "2026-11-23"))
    }

    @Test
    fun rateLimitWaitsAndRetriesWhenResetIsSoon() {
        searchReturns(repo(stars = 100))
        given(gitHubClient.getRepository(repoId))
            .willThrow(GitHubRateLimitException(day1))
            .willReturn(repo(stars = 100))
        given(rateLimitWaiter.waitUntil(any(Instant::class.java) ?: day1)).willReturn(true)
        val result = collectService.collect(day1)

        assertEquals(1, result?.tracked)
        assertEquals(100, starsOn(repoId, "2026-11-23"))
    }

    @Test
    fun rateLimitStopsTrackingWhenResetIsFar() {
        searchReturns(repo(repoId), repo(otherRepoId))
        given(gitHubClient.getRepository(repoId)).willThrow(GitHubRateLimitException(day2))
        given(gitHubClient.getRepository(otherRepoId)).willThrow(GitHubRateLimitException(day2))
        given(rateLimitWaiter.waitUntil(any(Instant::class.java) ?: day1)).willReturn(false)
        val result = collectService.collect(day1)

        assertTrue(result?.stoppedByRateLimit == true)
        assertEquals(0, result.tracked)
        assertNull(starsOn(repoId, "2026-11-23"))
    }

    @Test
    fun finishedCollectPublishesEventForSearchIndex() {
        searchReturns(repo(stars = 100))
        given(gitHubClient.getRepository(repoId)).willReturn(repo(stars = 100))

        collectService.collect(day1)

        assertEquals(1, events.stream(CollectFinishedEvent::class.java).count())
    }

    @Test
    fun failuresOlderThanKeepDaysAreDeleted() {
        val oldRun = collectRunRepository.save(CollectRun(startedAt = Instant.parse("2026-01-01T00:05:00Z")))
        val old = collectFailureRepository.save(
            CollectFailure(oldRun.id!!, CollectStage.TRACK, repoId, 500, "old", Instant.parse("2026-01-01T00:06:00Z")),
        )
        val recent = collectFailureRepository.save(
            CollectFailure(oldRun.id!!, CollectStage.TRACK, repoId, 500, "recent", Instant.parse("2026-11-20T00:06:00Z")),
        )
        searchReturns(repo(stars = 100))
        given(gitHubClient.getRepository(repoId)).willReturn(repo(stars = 100))

        collectService.collect(day1)

        assertTrue(collectFailureRepository.findById(old.id!!).isEmpty)
        assertTrue(collectFailureRepository.findById(recent.id!!).isPresent)
    }

    @Test
    fun successfulCollectIsRecorded() {
        searchReturns(repo(stars = 100))
        given(gitHubClient.getRepository(repoId)).willReturn(repo(stars = 100))
        collectService.collect(day1)

        val run = collectRunRepository.findAll().single()
        assertEquals(CollectStatus.SUCCEEDED, run.status)
        assertEquals(day1, run.startedAt)
        assertNotNull(run.finishedAt)
        assertEquals(1, run.discovered)
        assertEquals(1, run.tracked)
        assertEquals(0, run.failed)
    }

    @Test
    fun discoverFailureIsRecordedAsPartial() {
        given(gitHubClient.searchRepositories(anyString(), anyInt(), anyInt())).willThrow(RuntimeException("search down"))
        collectService.collect(day1)

        val run = collectRunRepository.findAll().single()
        assertEquals(CollectStatus.PARTIAL, run.status)
        assertTrue(run.error!!.contains("search down"))
    }

    @Test
    fun repoWithoutStarGrowthForThirtyDaysIsNoLongerTracked() {
        searchReturns(repo(stars = 100))
        given(gitHubClient.getRepository(repoId)).willReturn(repo(stars = 100))
        collectService.collect(Instant.parse("2026-10-01T01:00:00Z"))
        collectService.collect(Instant.parse("2026-11-01T01:00:00Z"))

        val result = collectService.collect(Instant.parse("2026-11-05T01:00:00Z"))

        assertEquals(1, result?.inactive)
        assertEquals(0, result?.tracked)
        assertNull(starsOn(repoId, "2026-11-05"))
    }

    @Test
    fun skippedRepoIsCheckedAgainWhenItsLatestSnapshotIsAWeekOld() {
        // 건너뛰기만 하면 최신 기록이 10월 1일에 멈춰서 다시 떠도 알 수 없다. 일주일 넘게 안 찍었으면 다시 가져온다.
        searchReturns(repo(stars = 100))
        given(gitHubClient.getRepository(repoId)).willReturn(repo(stars = 100))
        collectService.collect(Instant.parse("2026-10-01T01:00:00Z"))

        given(gitHubClient.getRepository(repoId)).willReturn(repo(stars = 900))
        val result = collectService.collect(Instant.parse("2026-11-05T01:00:00Z"))

        assertEquals(0, result?.inactive)
        assertEquals(900, starsOn(repoId, "2026-11-05"))
    }

    @Test
    fun goneRepoIsNotRequestedAgainWithinAWeek() {
        // GitHub에서 사라진 리포에 매일 요청하면 404를 받으러 한도만 쓴다. 확인한 날부터 일주일은 묻지 않는다.
        searchReturns(repo())
        given(gitHubClient.getRepository(repoId)).willReturn(null)
        val first = collectService.collect(day1)

        assertEquals(1, first?.goneFound)
        assertNotNull(repoRepository.findById(repoId).get().goneAt)

        val second = collectService.collect(day2)

        assertEquals(1, second?.goneSkipped)
        assertEquals(0, second?.goneFound)
        verify(gitHubClient, times(1)).getRepository(repoId)
    }

    @Test
    fun goneRepoIsCheckedAgainAfterAWeekAndTrackedWhenBack() {
        // 비공개였다가 다시 공개되는 리포도 있어서, 일주일이 지나면 한 번 다시 묻는다.
        searchReturns(repo())
        given(gitHubClient.getRepository(repoId)).willReturn(null)
        collectService.collect(day1)

        given(gitHubClient.getRepository(repoId)).willReturn(repo(stars = 300))
        val result = collectService.collect(Instant.parse("2026-12-01T01:00:00Z"))

        assertEquals(0, result?.goneSkipped)
        assertEquals(300, starsOn(repoId, "2026-12-01"))
        assertNull(repoRepository.findById(repoId).get().goneAt)
    }

    @Test
    fun repoWithStarGrowthKeepsBeingTracked() {
        searchReturns(repo(stars = 100))
        given(gitHubClient.getRepository(repoId)).willReturn(repo(stars = 100))
        collectService.collect(Instant.parse("2026-10-01T01:00:00Z"))

        given(gitHubClient.getRepository(repoId)).willReturn(repo(stars = 150))
        collectService.collect(Instant.parse("2026-10-20T01:00:00Z"))

        val result = collectService.collect(Instant.parse("2026-11-05T01:00:00Z"))

        assertEquals(0, result?.inactive)
        assertEquals(150, starsOn(repoId, "2026-11-05"))
    }

    @Test
    fun discoverReadsNextPageWhenPageIsFull() {
        searchPageReturns(1, 910000L, 100)
        searchPageReturns(2, 920000L, 3)

        val result = collectService.collect(day1)

        assertEquals(103, result?.discovered)
        assertTrue(repoRepository.existsById(920002L))
        verify(gitHubClient, never()).searchRepositories(anyString(), anyInt(), eq(3))
    }

    @Test
    fun discoverStopsAtPageLimit() {
        for (page in 1..6) searchPageReturns(page, 900000L + page * 10000L, 100)

        val result = collectService.collect(day1)

        assertEquals(500, result?.discovered)
        verify(gitHubClient, never()).searchRepositories(anyString(), anyInt(), eq(6))
    }

    @Test
    fun discoverFailureOnLaterPageKeepsEarlierPages() {
        searchPageReturns(1, 910000L, 100)
        given(gitHubClient.searchRepositories(anyString(), anyInt(), eq(2)))
            .willThrow(RuntimeException("search down"))

        val result = collectService.collect(day1)

        assertEquals(100, result?.discovered)
        assertNotNull(result?.discoverError)
        assertEquals(CollectStatus.PARTIAL, collectRunRepository.findAll().single().status)
    }

    @Test
    fun trackFailureIsRecordedWithStatusCode() {
        searchReturns(repo(repoId), repo(otherRepoId))
        given(gitHubClient.getRepository(repoId))
            .willThrow(HttpClientErrorException.create(
                HttpStatus.UNAVAILABLE_FOR_LEGAL_REASONS, "blocked", HttpHeaders(), ByteArray(0), null,
            ))
        given(gitHubClient.getRepository(otherRepoId)).willReturn(repo(otherRepoId))

        collectService.collect(day1)

        val run = collectRunRepository.findAll().single()
        val failure = collectFailureRepository.findByRunIdOrderByIdAsc(run.id!!).single()
        assertEquals(CollectStage.TRACK, failure.stage)
        assertEquals(repoId, failure.repoId)
        assertEquals(451, failure.statusCode)
    }

    @Test
    fun discoverFailureIsRecordedWithoutRepo() {
        given(gitHubClient.searchRepositories(anyString(), anyInt(), anyInt()))
            .willThrow(RuntimeException("search down"))

        collectService.collect(day1)

        val run = collectRunRepository.findAll().single()
        val failure = collectFailureRepository.findByRunIdOrderByIdAsc(run.id!!).single()
        assertEquals(CollectStage.DISCOVER, failure.stage)
        assertNull(failure.repoId)
        assertNull(failure.statusCode)
        assertTrue(failure.error.contains("search down"))
    }

    @Test
    fun pushedAtIsSavedAndUpdated() {
        val firstPush = Instant.parse("2026-11-22T10:00:00Z")
        val laterPush = Instant.parse("2026-11-23T20:00:00Z")
        searchReturns(repo(pushedAt = firstPush))
        given(gitHubClient.getRepository(repoId)).willReturn(repo(pushedAt = firstPush))
        collectService.collect(day1)

        assertEquals(firstPush, repoRepository.findById(repoId).get().pushedAt)

        given(gitHubClient.getRepository(repoId)).willReturn(repo(pushedAt = laterPush))
        collectService.collect(day2)

        assertEquals(laterPush, repoRepository.findById(repoId).get().pushedAt)
    }
}
