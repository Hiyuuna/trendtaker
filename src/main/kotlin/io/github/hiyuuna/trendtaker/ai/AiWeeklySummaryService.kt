package io.github.hiyuuna.trendtaker.ai

import io.github.hiyuuna.trendtaker.collect.CollectFinishedEvent
import io.github.hiyuuna.trendtaker.collect.CollectRunRepository
import io.github.hiyuuna.trendtaker.collect.PickHoldRule
import io.github.hiyuuna.trendtaker.github.GitHubClient
import io.github.hiyuuna.trendtaker.repo.Repo
import io.github.hiyuuna.trendtaker.repo.RepoRepository
import io.github.hiyuuna.trendtaker.repo.RepoSnapshotRepository
import io.github.hiyuuna.trendtaker.trend.Gain
import io.github.hiyuuna.trendtaker.trend.TopicGroupService
import io.github.hiyuuna.trendtaker.trend.TrendPeriod
import io.github.hiyuuna.trendtaker.trend.TrendService
import org.slf4j.LoggerFactory
import org.springframework.boot.context.event.ApplicationReadyEvent
import org.springframework.context.event.EventListener
import org.springframework.core.annotation.Order
import org.springframework.stereotype.Service
import org.springframework.transaction.support.TransactionTemplate
import tools.jackson.databind.json.JsonMapper
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

/**
 * 일주일에 한 번, 주간 상위 리포를 AI로 하나씩 풀어 쓴 주간 리포트를 만들어 저장한다. 주간 탭 순위표 위에 보여 준다.
 *
 * 처음에는 순위 전체를 세 문장으로 줄였는데, 리포 이름과 숫자를 다시 읊는 데 그쳐 읽을 것이 없었다.
 * 그래서 상위 5개를 리포마다 한 단락씩 쓰고, 이유를 쓸 재료(README, 릴리스, 날짜별 증가, 그 주의 일간 요약)를 같이 넘긴다.
 *
 * 매일 다시 쓰면 글이 날마다 조금씩 달라져 믿기 어렵다. 그래서 그 주 월요일 이후 첫 수집이 끝났을 때 한 번만 만든다.
 * 요일을 딱 월요일로 못 박지 않은 것은, 월요일 수집이 실패하면 그 주 글이 통째로 빠지기 때문이다.
 * "이번 주 월요일 이후를 끝으로 하는 리포트가 아직 없으면 만든다"로 두면 화요일 수집 뒤에 알아서 채운다.
 *
 * AI 요청은 일주일에 한 번(실패하면 최대 세 번), GitHub 요청은 리포마다 README와 릴리스 두 번이다.
 */
@Service
class AiWeeklySummaryService(
    private val aiChatClient: AiChatClient,
    private val trendService: TrendService,
    private val topicGroupService: TopicGroupService,
    private val repoRepository: RepoRepository,
    private val snapshotRepository: RepoSnapshotRepository,
    private val summaryRepository: AiSummaryRepository,
    private val gitHubClient: GitHubClient,
    private val weeklyRepository: AiWeeklySummaryRepository,
    private val itemRepository: AiWeeklyItemRepository,
    private val transactionTemplate: TransactionTemplate,
    private val collectRunRepository: CollectRunRepository,
    private val failureAlert: AiFailureAlert,
) {
    private val log = LoggerFactory.getLogger(javaClass)
    private val mapper = JsonMapper.builder().build()

    // 앱이 켜질 때도 한 번 불러서, 배포나 재시작으로 그 주 글을 놓쳤으면 바로 채운다. 이미 있으면 AI를 부르지 않는다.
    @EventListener(ApplicationReadyEvent::class, CollectFinishedEvent::class)
    @Order(31)
    fun onCollectFinished() {
        generateSafely()
    }

    fun generateSafely(now: Instant = Instant.now()): Boolean =
        try {
            generate(now)
        } catch (e: Exception) {
            log.warn("ai weekly report failed: {}", e.message)
            failureAlert.report(ALERT_KIND, AiFailureAlert.causeOf(e))
            false
        }

    /** 이번에 리포트를 새로 저장했으면 true. AI가 꺼져 있거나, 그 주 리포트가 이미 있거나, 자료가 모자라면 false. */
    fun generate(now: Instant = Instant.now()): Boolean {
        if (!aiChatClient.enabled) return false
        val (to, from) = trendService.periodDays(TrendPeriod.WEEK) ?: return false
        // 수집을 시작한 지 일주일이 안 됐으면 비교일이 가까워서 "주간"이라고 부를 수 없다.
        if (ChronoUnit.DAYS.between(from, to) < TrendPeriod.WEEK.days) return false
        if (weeklyRepository.existsByWeekToGreaterThanEqual(weekStart(to))) return false
        // 리포트는 한 번 만들면 그 주에는 다시 만들지 않는다. 수집이 일부만 된 날의 순위로 만들면 틀린 상위 리포가
        // 일주일 동안 남으므로, 오늘의 리포와 같은 기준(PickHoldRule)을 통과한 수집 뒤에만 만든다.
        // 보류한 날은 저장하지 않으니, 재수집이나 다음 날 수집이 통과하면 그때 만든다.
        collectRunRepository.findTopByOrderByStartedAtDesc()?.let { PickHoldRule.reason(it) }?.let {
            log.info("ai weekly report held: {}", it)
            return false
        }

        val targets = targetsOf(to, from) ?: return false
        val signals = WeeklySignals(targets.map { it.signal }, topicsOf(to))
        val (model, report) = ask(signals) ?: return false

        val byName = targets.associateBy { it.signal.repo }
        // 리포트 한 편과 단락들은 함께 저장한다. 단락 저장이 실패했는데 빈 리포트만 남으면 그 주는 다시 만들지도 못한다.
        transactionTemplate.executeWithoutResult {
            val weekly = weeklyRepository.save(
                AiWeeklySummary(weekFrom = from, weekTo = to, intro = report.intro, introEn = report.introEn, model = model, createdAt = now),
            )
            report.items.forEach { line ->
                val target = byName.getValue(line.repo)
                itemRepository.save(
                    AiWeeklyItem(
                        weeklyId = weekly.id!!,
                        weeklyRank = target.signal.weeklyRank,
                        repoId = target.repoId,
                        starsGained = target.signal.starsGainedWeek,
                        body = line.body,
                        bodyEn = line.bodyEn,
                        signals = line.signals.joinToString(","),
                    ),
                )
            }
        }
        log.info("ai weekly report saved: from={}, to={}, model={}, items={}/{}", from, to, model, report.items.size, targets.size)
        return true
    }

    private class Target(val repoId: Long, val signal: WeeklyRepoSignal)

    private fun targetsOf(to: LocalDate, from: LocalDate): List<Target>? {
        // 주간 탭과 같은 순위를 쓴다. 순위는 topRepoIds, 별 수와 증가는 같은 계산의 전체 결과(weeklyGains)에서 읽는다.
        val top = trendService.topRepoIds(WEEKLY_TOP, TrendPeriod.WEEK)
        if (top.to != to || top.from != from) return null
        val gains = trendService.weeklyGains().gains.associateBy { it.repoId }
        val repos = repoRepository.findAllById(top.repoIds).associateBy { it.id }
        val targets = top.repoIds.mapIndexedNotNull { index, id ->
            val repo = repos[id] ?: return@mapIndexedNotNull null
            val gain = gains[id]?.takeIf { it.gained > 0 } ?: return@mapIndexedNotNull null
            Target(id, signalOf(repo, gain, index + 1, to, from))
        }
        return targets.takeIf { it.size >= WeeklyPrompt.MIN_ITEMS }
    }

    private fun signalOf(repo: Repo, gain: Gain, rank: Int, to: LocalDate, from: LocalDate): WeeklyRepoSignal {
        val release = gitHubClient.latestRelease(repo.fullName)
        val earlier = summaryRepository.findAllByRepoIdAndSummarizedOnBetweenOrderBySummarizedOnDesc(repo.id, from.plusDays(1), to)
            .filter { it.summary != SummaryPrompt.NO_CLEAR_REASON }
            .take(MAX_DAILY_SUMMARIES)
            .map { EarlierSummary(ChronoUnit.DAYS.between(it.summarizedOn, to), it.summary) }
        return WeeklyRepoSignal(
            repo = repo.fullName,
            weeklyRank = rank,
            starsGainedWeek = gain.gained,
            stars = gain.stars,
            description = repo.description?.take(DESCRIPTION_CHARS),
            language = repo.language,
            topics = repo.topics.take(MAX_TOPICS_PER_REPO),
            ageDays = RepoSignals.ageDays(LocalDate.ofInstant(repo.createdAt, ZoneOffset.UTC), to),
            dailyGains = dailyGains(repo.id, to, from),
            releaseTag = release?.tagName ?: release?.name,
            releaseDaysAgo = release?.publishedAt?.let { ChronoUnit.DAYS.between(LocalDate.ofInstant(it, ZoneOffset.UTC), to).coerceAtLeast(0) },
            readmeHead = RepoSignals.cleanReadme(gitHubClient.readmeHead(repo.fullName, README_FETCH), README_CHARS),
            dailySummaries = earlier,
        )
    }

    /** 그 주 안에서 하루씩 늘어난 별. 앞뒤 스냅샷이 딱 하루 차이인 날만 넣는다(빠진 날을 건너뛴 값을 하루치라고 부르지 않는다). */
    private fun dailyGains(repoId: Long, to: LocalDate, from: LocalDate): List<DailyGain> =
        snapshotRepository.findByRepoIdOrderByCapturedOnAsc(repoId)
            .filter { it.capturedOn in from..to }
            .zipWithNext()
            .filter { (before, after) -> ChronoUnit.DAYS.between(before.capturedOn, after.capturedOn) == 1L }
            .map { (before, after) -> DailyGain(after.capturedOn, after.stars - before.stars) }

    // 분야 탭이 쓰는 토픽 순위를 그대로 쓴다. 기간이 다르면(캐시가 옛 값이면) 토픽 없이 리포만 보낸다.
    private fun topicsOf(to: LocalDate): List<WeeklyTopicSignal> =
        topicGroupService.weekly().takeIf { it.to == to }?.keywords.orEmpty().take(MAX_TOPICS).map {
            WeeklyTopicSignal(it.name, it.repos, it.previousRepos, it.previousRank)
        }

    /** 메인 모델로 두 번, 그래도 안 되면 예비 모델로 한 번. 검사를 통과한 리포트가 나오면 그 결과를 쓴다. */
    private fun ask(signals: WeeklySignals): Pair<String, WeeklyReport>? {
        val user = WeeklyPrompt.user(signals, mapper)
        val models = listOf(aiChatClient.model, aiChatClient.model, aiChatClient.fallbackModel).filter { it.isNotBlank() }
        var cause = AiFailureAlert.REJECTED
        for (model in models) {
            try {
                val report = WeeklyPrompt.parse(aiChatClient.complete(model, WeeklyPrompt.SYSTEM, user), signals, mapper)
                if (report != null) return model to report
                log.warn("ai weekly report from {} did not pass checks", model)
                cause = AiFailureAlert.REJECTED
            } catch (e: Exception) {
                log.warn("ai weekly report call to {} failed: {}", model, e.message)
                cause = AiFailureAlert.causeOf(e)
            }
        }
        failureAlert.report(ALERT_KIND, cause)
        return null
    }

    companion object {
        const val WEEKLY_TOP = 5
        const val ALERT_KIND = "AI 주간 리포트"
        private const val MAX_TOPICS = 8
        private const val MAX_TOPICS_PER_REPO = 8
        private const val MAX_DAILY_SUMMARIES = 3
        private const val DESCRIPTION_CHARS = 300
        private const val README_FETCH = 6000
        private const val README_CHARS = 1000

        /** 그 날이 든 주의 월요일. 이 날 이후를 끝으로 하는 리포트가 있으면 그 주 것은 이미 만든 것이다. */
        fun weekStart(day: LocalDate): LocalDate = day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    }
}
