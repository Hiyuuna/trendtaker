package io.github.hiyuuna.trendtaker.ai

import io.github.hiyuuna.trendtaker.collect.CollectRun
import io.github.hiyuuna.trendtaker.collect.CollectRunRepository
import io.github.hiyuuna.trendtaker.collect.CollectStatus
import io.github.hiyuuna.trendtaker.github.GitHubClient
import io.github.hiyuuna.trendtaker.github.GitHubRelease
import io.github.hiyuuna.trendtaker.pick.DailyPick
import io.github.hiyuuna.trendtaker.pick.DailyPickRepository
import io.github.hiyuuna.trendtaker.pick.PickSource
import io.github.hiyuuna.trendtaker.repo.Repo
import io.github.hiyuuna.trendtaker.repo.RepoRepository
import io.github.hiyuuna.trendtaker.repo.RepoSnapshot
import io.github.hiyuuna.trendtaker.repo.RepoSnapshotRepository
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.ArgumentCaptor
import org.mockito.ArgumentMatchers.anyInt
import org.mockito.ArgumentMatchers.anyString
import org.mockito.ArgumentMatchers.eq
import org.mockito.BDDMockito.given
import org.mockito.Mockito.never
import org.mockito.Mockito.times
import org.mockito.Mockito.verify
import org.mockito.Mockito.verifyNoInteractions
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@SpringBootTest
@Transactional
class AiSummaryServiceTest {

    @Autowired
    lateinit var aiSummaryService: AiSummaryService

    @Autowired
    lateinit var aiSummaryController: AiSummaryController

    @Autowired
    lateinit var summaryRepository: AiSummaryRepository

    @Autowired
    lateinit var repoRepository: RepoRepository

    @Autowired
    lateinit var snapshotRepository: RepoSnapshotRepository

    @Autowired
    lateinit var pickRepository: DailyPickRepository

    @Autowired
    lateinit var collectRunRepository: CollectRunRepository

    @MockitoBean
    lateinit var aiChatClient: AiChatClient

    @MockitoBean
    lateinit var gitHubClient: GitHubClient

    @MockitoBean
    lateinit var failureAlert: AiFailureAlert

    private val now = Instant.parse("2099-02-09T03:00:00Z")
    private val day = LocalDate.parse("2099-02-09")
    private val alpha = 930001L
    private val beta = 930002L

    // Mockito의 eq()와 capture()는 null을 돌려줘서, null을 받지 않는 Kotlin String 자리에 넣으면 NPE가 난다.
    private fun model(name: String): String = eq(name) ?: name

    @BeforeEach
    fun setUp() {
        snapshotRepository.deleteAllInBatch()
        collectRunRepository.deleteAllInBatch()
        given(aiChatClient.enabled).willReturn(true)
        given(aiChatClient.model).willReturn("main-model")
        given(aiChatClient.fallbackModel).willReturn("backup-model")
        given(gitHubClient.latestRelease(anyString())).willReturn(GitHubRelease(tagName = "v2.0", publishedAt = Instant.parse("2099-02-08T10:00:00Z")))
        given(gitHubClient.readmeHead(anyString(), anyInt())).willReturn("# Alpha\nA fast tool.")
        saveStars(alpha, "2099-02-01" to 100, "2099-02-08" to 170, "2099-02-09" to 900)
        saveStars(beta, "2099-02-01" to 50, "2099-02-08" to 60, "2099-02-09" to 300)
    }

    private fun saveStars(id: Long, vararg stars: Pair<String, Int>) {
        repoRepository.save(
            Repo(
                id = id,
                fullName = "octocat/ai-$id",
                description = "tool $id",
                language = "Rust",
                htmlUrl = "https://github.com/octocat/ai-$id",
                topics = listOf("cli"),
                fork = false,
                archived = false,
                createdAt = Instant.parse("2099-01-20T00:00:00Z"),
                firstSeenAt = now,
                updatedAt = now,
            ),
        )
        stars.forEach { (on, count) ->
            snapshotRepository.save(
                RepoSnapshot(repoId = id, capturedOn = LocalDate.parse(on), stars = count, forks = 1, openIssues = 0, capturedAt = now),
            )
        }
    }

    private fun answer(vararg repos: Long) = repos.joinToString(",", "[", "]") {
        """{"repo":"octocat/ai-$it","summary":"어제 v2.0 릴리스가 나왔습니다. 하루에 별이 많이 늘었습니다.","signals":["latest_release","stars_gained_today"]}"""
    }

    @Test
    fun failureOfEveryModelIsReported() {
        given(aiChatClient.complete(anyString(), anyString(), anyString())).willThrow(IllegalStateException("down"))

        aiSummaryService.generate(now)

        verify(failureAlert).report(AiSummaryService.ALERT_KIND, "IllegalStateException")
    }

    @Test
    fun recoveryOnRetryIsNotReported() {
        given(aiChatClient.complete(model("main-model"), anyString(), anyString()))
            .willThrow(IllegalStateException("down"))
            .willReturn(answer(alpha, beta))

        aiSummaryService.generate(now)

        verifyNoInteractions(failureAlert)
    }

    @Test
    fun topReposAreSummarizedInOneRequest() {
        given(aiChatClient.complete(model("main-model"), anyString(), anyString())).willReturn(answer(alpha, beta))

        val saved = aiSummaryService.generate(now)

        assertEquals(2, saved)
        verify(aiChatClient, times(1)).complete(model("main-model"), anyString(), anyString())
        val stored = summaryRepository.findAllBySummarizedOn(day)
        assertEquals(setOf(alpha, beta), stored.map { it.repoId }.toSet())
        assertEquals("latest_release,stars_gained_today", stored.first().signals)
    }

    @Test
    fun promptCarriesComputedSignalsOnly() {
        given(aiChatClient.complete(model("main-model"), anyString(), anyString())).willReturn(answer(alpha, beta))
        val user = ArgumentCaptor.forClass(String::class.java)

        aiSummaryService.generate(now)

        verify(aiChatClient).complete(model("main-model"), anyString(), user.capture() ?: "")
        // alpha: 평소 하루 10개(100 -> 170, 7일), 오늘 +730, 배율 73
        assertTrue(user.value.contains("\"stars_gained_today\":730"))
        assertTrue(user.value.contains("\"ratio_vs_usual\":73.0"))
        assertTrue(user.value.contains("\"latest_release\":\"v2.0\""))
    }

    @Test
    fun gainOfRepoSkippedForDaysIsSentAsDailyAverage() {
        // 8일 만에 다시 찍힌 리포: 그 사이 +4800을 "오늘 증가"로 보내지 않고 하루 평균 600과 평균 낸 일수를 보낸다.
        val quiet = 930009L
        saveStars(quiet, "2099-02-01" to 100, "2099-02-09" to 4900)
        given(aiChatClient.complete(model("main-model"), anyString(), anyString())).willReturn(answer(alpha, beta))
        val user = ArgumentCaptor.forClass(String::class.java)

        aiSummaryService.generate(now)

        verify(aiChatClient).complete(model("main-model"), anyString(), user.capture() ?: "")
        assertTrue(user.value.contains("\"stars_gained_today\":600"))
        assertTrue(user.value.contains("\"gain_averaged_over_days\":8"))
        // 날마다 찍힌 리포에는 평균 표시가 붙지 않는다.
        assertEquals(1, Regex("gain_averaged_over_days").findAll(user.value).count())
    }

    @Test
    fun summariesWaitWhenTheCollectionWasNotReliable() {
        // 한도로 중간에 멈춘 수집 뒤에는 순위가 온전하지 않다. 오늘의 리포처럼 요약도 보류한다.
        val held = collectRunRepository.save(
            CollectRun(startedAt = now, status = CollectStatus.PARTIAL, finishedAt = now, tracked = 10, failed = 0, stoppedByRateLimit = true),
        )
        given(aiChatClient.complete(model("main-model"), anyString(), anyString())).willReturn(answer(alpha, beta))

        assertEquals(0, aiSummaryService.generate(now))
        verify(aiChatClient, never()).complete(anyString(), anyString(), anyString())

        // 재수집이 온전하게 끝나면 그때 쓴다.
        collectRunRepository.save(CollectRun(startedAt = now.plusSeconds(3600), status = CollectStatus.SUCCEEDED, finishedAt = now.plusSeconds(3700)))
        assertEquals(2, aiSummaryService.generate(now))
        assertEquals(CollectStatus.PARTIAL, held.status)
    }

    @Test
    fun secondRunOnTheSameDayDoesNotCallAgain() {
        given(aiChatClient.complete(model("main-model"), anyString(), anyString())).willReturn(answer(alpha, beta))
        aiSummaryService.generate(now)

        val saved = aiSummaryService.generate(now)

        assertEquals(0, saved)
        verify(aiChatClient, times(1)).complete(model("main-model"), anyString(), anyString())
    }

    @Test
    fun fallbackModelIsUsedAfterTwoFailures() {
        given(aiChatClient.complete(model("main-model"), anyString(), anyString())).willThrow(IllegalStateException("503"))
        given(aiChatClient.complete(model("backup-model"), anyString(), anyString())).willReturn(answer(alpha))

        val saved = aiSummaryService.generate(now)

        assertEquals(1, saved)
        verify(aiChatClient, times(2)).complete(model("main-model"), anyString(), anyString())
        assertEquals("backup-model", summaryRepository.findAllBySummarizedOn(day).single().model)
    }

    @Test
    fun allFailuresLeaveTheDayWithoutSummaries() {
        given(aiChatClient.complete(anyString(), anyString(), anyString())).willReturn("오늘은 답할 수 없습니다")

        assertEquals(0, aiSummaryService.generateSafely(now))
        assertTrue(summaryRepository.findAllBySummarizedOn(day).isEmpty())
    }

    @Test
    fun disabledAiSendsNothing() {
        given(aiChatClient.enabled).willReturn(false)

        assertEquals(0, aiSummaryService.generate(now))
        verify(aiChatClient, never()).complete(anyString(), anyString(), anyString())
    }

    @Test
    fun pickOutsideTheTopIsHiddenUntilItOpens() {
        // 일간 순위에 없는 리포가 오늘의 리포 3번째 몫이면, 공개(12시간 뒤) 전에는 요약을 내보내지 않는다.
        val gamma = 930003L
        saveStars(gamma, "2099-02-08" to 10, "2099-02-09" to 11)
        val extra = (930010L..930014L).toList()
        extra.forEach { saveStars(it, "2099-02-08" to 0, "2099-02-09" to 1000 + it.toInt() % 100) }
        pickRepository.save(
            DailyPick(
                pickedOn = day, repoId = gamma, source = PickSource.DAILY, sourceRank = 9, stars = 11, gained = 1,
                usualDaily = null, ratio = null, gained7d = null, createdAt = now, slot = 3,
            ),
        )
        given(aiChatClient.complete(model("main-model"), anyString(), anyString()))
            .willReturn(answer(*(extra + gamma).toLongArray()))

        aiSummaryService.generate(now)

        val beforeOpen = aiSummaryController.latest(now).items.map { it.fullName }
        val afterOpen = aiSummaryController.latest(now.plusSeconds(13 * 3600)).items.map { it.fullName }
        assertTrue("octocat/ai-$gamma" !in beforeOpen)
        assertTrue("octocat/ai-$gamma" in afterOpen)
    }

    @Test
    fun earlierSummaryAndPreviousDayGainAreSentTheNextDay() {
        // 어제 요약이 있으면 며칠 전 판단인지와 함께 넘기고, 전날 증가량(2/7 -> 2/8)도 같이 넘긴다.
        snapshotRepository.save(
            RepoSnapshot(repoId = alpha, capturedOn = LocalDate.parse("2099-02-07"), stars = 120, forks = 1, openIssues = 0, capturedAt = now),
        )
        summaryRepository.save(
            AiSummary(
                repoId = alpha, summarizedOn = day.minusDays(1), summary = "v2.0 릴리스가 나온 날 별이 크게 늘었습니다.",
                signals = "latest_release", model = "main-model", createdAt = now, summaryEn = "",
            ),
        )
        given(aiChatClient.complete(model("main-model"), anyString(), anyString())).willReturn(answer(alpha, beta))
        val user = ArgumentCaptor.forClass(String::class.java)

        aiSummaryService.generate(now)

        verify(aiChatClient).complete(model("main-model"), anyString(), user.capture() ?: "")
        assertTrue(user.value.contains("\"previous_summary\":\"v2.0 릴리스가 나온 날 별이 크게 늘었습니다.\""))
        assertTrue(user.value.contains("\"previous_summary_days_ago\":1"))
        assertTrue(user.value.contains("\"stars_gained_previous_day\":50"))
    }

    @Test
    fun noClearReasonForDescribedRepoIsNotSavedAndIsAskedAgain() {
        // 설명이 있는 리포에 "이유 없음"이 오면 저장하지 않고, 다음 실행에서 다시 묻는다.
        val skipped = """[{"repo":"octocat/ai-$alpha","summary":"${SummaryPrompt.NO_CLEAR_REASON}","signals":[]},
            {"repo":"octocat/ai-$beta","summary":"어제 v2.0 릴리스가 나왔습니다. 하루에 별이 많이 늘었습니다.","signals":["latest_release"]}]"""
        given(aiChatClient.complete(model("main-model"), anyString(), anyString())).willReturn(skipped, answer(alpha))

        assertEquals(1, aiSummaryService.generate(now))
        assertEquals(listOf(beta), summaryRepository.findAllBySummarizedOn(day).map { it.repoId })

        assertEquals(1, aiSummaryService.generate(now))
        assertEquals(setOf(alpha, beta), summaryRepository.findAllBySummarizedOn(day).map { it.repoId }.toSet())
    }

    @Test
    fun savedNoClearReasonIsRegenerated() {
        // 예전 프롬프트로 "이유 없음"이 저장된 날도, 다시 돌리면 새 요약으로 바뀐다.
        summaryRepository.save(
            AiSummary(
                repoId = alpha, summarizedOn = day, summary = SummaryPrompt.NO_CLEAR_REASON, signals = "",
                model = "main-model", createdAt = now, summaryEn = SummaryPrompt.NO_CLEAR_REASON_EN,
            ),
        )
        given(aiChatClient.complete(model("main-model"), anyString(), anyString())).willReturn(answer(alpha, beta))

        aiSummaryService.generate(now)

        val stored = summaryRepository.findAllBySummarizedOn(day).first { it.repoId == alpha }
        assertTrue(stored.summary != SummaryPrompt.NO_CLEAR_REASON)
    }
}
