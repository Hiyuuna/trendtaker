package io.github.hiyuuna.trendtaker.ai

import io.github.hiyuuna.trendtaker.collect.CollectFinishedEvent
import io.github.hiyuuna.trendtaker.github.GitHubClient
import io.github.hiyuuna.trendtaker.pick.DailyPickRepository
import io.github.hiyuuna.trendtaker.pick.DailyPickService
import io.github.hiyuuna.trendtaker.repo.RepoRepository
import io.github.hiyuuna.trendtaker.repo.RepoSnapshot
import io.github.hiyuuna.trendtaker.repo.RepoSnapshotRepository
import io.github.hiyuuna.trendtaker.trend.TrendPeriod
import io.github.hiyuuna.trendtaker.trend.TrendService
import org.slf4j.LoggerFactory
import org.springframework.boot.context.event.ApplicationReadyEvent
import org.springframework.context.event.EventListener
import org.springframework.stereotype.Service
import tools.jackson.databind.json.JsonMapper
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit

/**
 * 수집이 끝나면 일간 1~5위와 오늘의 리포가 왜 떴는지 AI로 한 번에 요약해 저장한다.
 * 리포마다 따로 부르지 않고 하루 한 번 묶어서 보내 비용과 요청 한도 걱정을 줄인다.
 * 실패하면 한 번 더, 그래도 안 되면 예비 모델로 부르고, 끝내 안 되면 그날은 요약 없이 숫자만 보여 준다.
 */
@Service
class AiSummaryService(
    private val aiChatClient: AiChatClient,
    private val trendService: TrendService,
    private val snapshotRepository: RepoSnapshotRepository,
    private val repoRepository: RepoRepository,
    private val pickRepository: DailyPickRepository,
    private val gitHubClient: GitHubClient,
    private val summaryRepository: AiSummaryRepository,
) {
    private val log = LoggerFactory.getLogger(javaClass)
    private val mapper = JsonMapper.builder().build()

    // 재수집이 끝날 때도 불리지만, 이미 요약한 리포는 건너뛰어서 같은 날 두 번 돈을 쓰지 않는다.
    // 앱이 켜질 때도 한 번 불러서, 배포나 재시작으로 그날 수집 뒤 요약을 놓쳤으면 바로 채운다.
    @EventListener(ApplicationReadyEvent::class, CollectFinishedEvent::class)
    fun onCollectFinished() {
        generateSafely()
    }

    fun generateSafely(now: Instant = Instant.now()): Int =
        try {
            generate(now)
        } catch (e: Exception) {
            log.warn("ai summary failed: {}", e.message)
            0
        }

    /** 저장한 요약 수를 돌려준다. AI가 꺼져 있거나 요약할 리포가 없으면 0. */
    fun generate(now: Instant = Instant.now()): Int {
        if (!aiChatClient.enabled) return 0
        val top = trendService.topRepoIds(DAILY_TOP, TrendPeriod.DAY)
        val day = top.to ?: return 0
        val from = top.from ?: return 0

        // 일간 순위에 든 리포는 이미 공개돼 있다. 순위에 없고 오늘의 리포로만 뽑힌 리포는 공개 시각 전까지 요약을 숨긴다.
        val picks = pickRepository.findAllByPickedOnOrderBySlot(day)
        val targets = LinkedHashMap<Long, Instant?>()
        top.repoIds.forEach { targets[it] = null }
        picks.forEach { pick -> targets.putIfAbsent(pick.repoId, DailyPickService.visibleFrom(pick.createdAt, pick.slot)) }

        // 영어 칸이 비어 있는(null) 예전 요약은 한 번 다시 만들어 영어를 채운다.
        // 다시 만들었는데도 영어가 안 나오면 빈 문자열로 남겨, 같은 날 AI를 계속 부르지 않는다.
        val existing = summaryRepository.findAllBySummarizedOn(day).associateBy { it.repoId }
        val done = existing.values.filter { it.summaryEn != null }.mapTo(HashSet()) { it.repoId }
        val pending = targets.keys.filter { it !in done }.take(MAX_TARGETS)
        if (pending.isEmpty()) return 0

        val ranks = top.repoIds.withIndex().associate { (index, id) -> id to index + 1 }
        val pickedIds = picks.mapTo(HashSet()) { it.repoId }
        val built = pending.mapNotNull { id -> signalsOf(id, day, from, ranks[id], id in pickedIds)?.let { id to it } }
        if (built.isEmpty()) return 0
        val signals = built.map { it.second }
        val idByName = built.associate { (id, signal) -> signal.repo to id }

        val (model, lines) = ask(signals) ?: return 0
        lines.forEach { line ->
            val repoId = idByName[line.repo] ?: return@forEach
            val old = existing[repoId]
            if (old != null) {
                old.summary = line.summary
                old.summaryEn = line.summaryEn ?: ""
                old.signals = line.signals.joinToString(",")
                old.model = model
                summaryRepository.save(old)
                return@forEach
            }
            summaryRepository.save(
                AiSummary(
                    repoId = repoId,
                    summarizedOn = day,
                    summary = line.summary,
                    signals = line.signals.joinToString(","),
                    model = model,
                    createdAt = now,
                    visibleFrom = targets[repoId],
                    summaryEn = line.summaryEn ?: "",
                ),
            )
        }
        log.info("ai summary saved: day={}, model={}, saved={}/{}", day, model, lines.size, signals.size)
        return lines.size
    }

    /** 메인 모델로 두 번, 그래도 안 되면 예비 모델로 한 번. 검사를 통과한 요약이 하나라도 나오면 그 결과를 쓴다. */
    private fun ask(signals: List<RepoSignals>): Pair<String, List<SummaryLine>>? {
        val expected = signals.mapTo(HashSet()) { it.repo }
        val user = SummaryPrompt.user(signals, mapper)
        val models = listOf(aiChatClient.model, aiChatClient.model, aiChatClient.fallbackModel).filter { it.isNotBlank() }
        for (model in models) {
            try {
                val lines = SummaryPrompt.parse(aiChatClient.complete(model, SummaryPrompt.SYSTEM, user), expected, mapper)
                if (lines.isNotEmpty()) return model to lines
                log.warn("ai summary from {} had no valid lines", model)
            } catch (e: Exception) {
                log.warn("ai summary call to {} failed: {}", model, e.message)
            }
        }
        return null
    }

    private fun signalsOf(repoId: Long, day: LocalDate, from: LocalDate, dailyRank: Int?, picked: Boolean): RepoSignals? {
        val repo = repoRepository.findById(repoId).orElse(null) ?: return null
        val now = snapshotRepository.findByRepoIdAndCapturedOn(repoId, day) ?: return null
        val prev = snapshotRepository.findTopByRepoIdAndCapturedOnLessThanEqualOrderByCapturedOnDesc(repoId, from)
        val base = snapshotRepository.findTopByRepoIdAndCapturedOnLessThanEqualOrderByCapturedOnDesc(repoId, from.minusDays(USUAL_DAYS))
        val usualDaily = usualDaily(prev, base)
        val gained = prev?.let { now.stars - it.stars } ?: 0
        val release = gitHubClient.latestRelease(repo.fullName)
        val readme = RepoSignals.cleanReadme(gitHubClient.readmeHead(repo.fullName, README_FETCH), README_CHARS)
        return RepoSignals(
            repo = repo.fullName,
            description = repo.description?.take(DESCRIPTION_CHARS),
            language = repo.language,
            topics = repo.topics.take(MAX_TOPICS),
            owner = repo.fullName.substringBefore('/'),
            ownerType = repo.ownerType,
            ageDays = RepoSignals.ageDays(LocalDate.ofInstant(repo.createdAt, ZoneOffset.UTC), day),
            stars = now.stars,
            starsGained = gained,
            usualDaily = usualDaily?.let { RepoSignals.round1(it) },
            ratio = usualDaily?.let { RepoSignals.ratio(gained, it) },
            forksGained = prev?.let { now.forks - it.forks },
            issuesGained = prev?.let { now.openIssues - it.openIssues },
            watchersGained = watchersGained(now, prev),
            dailyRank = dailyRank,
            picked = picked,
            releaseTag = release?.tagName ?: release?.name,
            releaseDaysAgo = release?.publishedAt?.let { ChronoUnit.DAYS.between(LocalDate.ofInstant(it, ZoneOffset.UTC), day).coerceAtLeast(0) },
            readmeHead = readme,
        )
    }

    private fun watchersGained(now: RepoSnapshot, prev: RepoSnapshot?): Int? {
        val current = now.watchers ?: return null
        val before = prev?.watchers ?: return null
        return current - before
    }

    private fun usualDaily(prev: RepoSnapshot?, base: RepoSnapshot?): Double? {
        if (prev == null || base == null) return null
        val days = ChronoUnit.DAYS.between(base.capturedOn, prev.capturedOn)
        if (days <= 0) return null
        return (prev.stars - base.stars).toDouble() / days
    }

    companion object {
        const val DAILY_TOP = 5
        private const val MAX_TARGETS = 8
        private const val USUAL_DAYS = 7L
        private const val MAX_TOPICS = 10
        private const val DESCRIPTION_CHARS = 300
        private const val README_FETCH = 6000
        private const val README_CHARS = 1200
    }
}
