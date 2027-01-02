package io.github.hiyuuna.trendtaker.pick

import io.github.hiyuuna.trendtaker.github.GitHubClient
import io.github.hiyuuna.trendtaker.repo.Repo
import io.github.hiyuuna.trendtaker.repo.RepoRepository
import io.github.hiyuuna.trendtaker.repo.RepoSnapshot
import io.github.hiyuuna.trendtaker.repo.RepoSnapshotRepository
import io.github.hiyuuna.trendtaker.trend.RisingService
import io.github.hiyuuna.trendtaker.trend.TrendCache
import io.github.hiyuuna.trendtaker.trend.TrendPeriod
import io.github.hiyuuna.trendtaker.trend.TrendService
import org.slf4j.LoggerFactory
import org.springframework.cache.annotation.Cacheable
import org.springframework.data.domain.PageRequest
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Duration
import java.time.Instant
import java.time.LocalDate

@Service
class DailyPickService(
    private val pickRepository: DailyPickRepository,
    private val risingService: RisingService,
    private val trendService: TrendService,
    private val snapshotRepository: RepoSnapshotRepository,
    private val repoRepository: RepoRepository,
    private val translator: CloudflareTranslator,
    private val gitHubClient: GitHubClient,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    /** 최신 수집일 몫을 아직 안 골랐으면 하나 고른다. 실패해도 예외를 밖으로 던지지 않는다. */
    fun pickSafely(now: Instant = Instant.now()): DailyPick? =
        try {
            pickLatest(now)
        } catch (e: Exception) {
            log.warn("daily pick failed", e)
            null
        }

    private class Candidate(
        val repoId: Long, val source: PickSource, val rank: Int,
        val stars: Int, val gained: Int, val usualDaily: Double?, val ratio: Double?,
    )

    /**
     * 최신 수집일 몫을 아직 안 골랐으면 SLOTS개까지 고른다. 급상승 후보를 먼저 쓰고, 모자라면 일간 순위에서 채운다.
     * 한 번 소개한 리포는 다시 고르지 않는다. 첫 번째 몫을 돌려주고, 하나도 못 고르면 null.
     */
    @Transactional
    fun pickLatest(now: Instant = Instant.now()): DailyPick? {
        val day = snapshotRepository.findLatestCapturedOn() ?: return null
        if (pickRepository.existsByPickedOn(day)) return null
        val taken = pickRepository.findAllRepoIds().toMutableSet()
        val chosen = mutableListOf<Candidate>()

        val rising = risingService.candidates(TrendService.MAX_LIMIT)
        if (rising.to == day) {
            for ((index, c) in rising.items.withIndex()) {
                if (chosen.size == SLOTS) break
                if (!taken.add(c.repoId)) continue
                chosen += Candidate(c.repoId, PickSource.RISING, index + 1, c.stars, c.gained, c.usualDaily, c.ratio)
            }
        }

        if (chosen.size < SLOTS) {
            val daily = trendService.topRepoIds(TrendService.MAX_LIMIT, TrendPeriod.DAY)
            val from = daily.from
            if (from != null && daily.to == day) {
                // 증가량은 순위표와 같은 값을 쓴다. 따로 빼면 직전 스냅샷이 며칠 전인 리포의 며칠 치가 하루치로 저장된다.
                val table = trendService.rankTable(day, from)
                for ((index, repoId) in daily.repoIds.withIndex()) {
                    if (chosen.size == SLOTS) break
                    if (repoId in taken) continue
                    val stars = starsAt(repoId, day) ?: continue
                    val gained = table[repoId]?.gained ?: continue
                    taken += repoId
                    chosen += Candidate(repoId, PickSource.DAILY, index + 1, stars, gained, null, null)
                }
            }
        }

        return chosen.mapIndexed { index, c ->
            save(day, c.repoId, c.source, c.rank, c.stars, c.gained, c.usualDaily, c.ratio, now, slot = index + 1)
        }.firstOrNull()
    }

    /** 그날 고른 리포 이름을 몫 순서대로. 알림에 쓴다. */
    fun namesOn(day: LocalDate): List<String> {
        val picks = pickRepository.findAllByPickedOnOrderBySlot(day)
        val repos = repoRepository.findAllById(picks.map { it.repoId }).associateBy { it.id }
        return picks.mapNotNull { repos[it.repoId]?.fullName }
    }

    @Cacheable(TrendCache.PICKS, sync = true)
    fun recent(limit: Int): List<PickItem> {
        // 아직 공개 전인 몫까지 담아 두고, 보일지는 요청 시각에 컨트롤러가 거른다. 그래서 그만큼 더 읽는다.
        val picks = pickRepository.findAllByOrderByPickedOnDescSlotDesc(PageRequest.of(0, limit.coerceIn(1, MAX_READ)))
        val repos = repoRepository.findAllById(picks.map { it.repoId }).associateBy { it.id }
        return picks.mapNotNull { pick ->
            val repo = repos[pick.repoId] ?: return@mapNotNull null
            PickItem(
                pick.pickedOn, repo.fullName, repo.description, pick.descriptionKo, repo.language, repo.topics.toList(), repo.createdAt,
                pick.source.name.lowercase(), pick.sourceRank, pick.stars, pick.gained,
                pick.usualDaily, pick.ratio, pick.gained7d,
                pick.forksGained, pick.forksGained7d, pick.openPrs, pick.openIssues, pick.sponsors,
                weekAfter(pick.stars, pick.pickedOn, latestSnapshotAt(pick.repoId, pick.pickedOn.plusDays(WEEK_DAYS))),
                slot = pick.slot,
                visibleFrom = visibleFrom(pick.createdAt, pick.slot),
            )
        }
    }

    private fun latestSnapshotAt(repoId: Long, day: LocalDate): RepoSnapshot? =
        snapshotRepository.findTopByRepoIdAndCapturedOnLessThanEqualOrderByCapturedOnDesc(repoId, day)

    private fun save(
        day: LocalDate, repoId: Long, source: PickSource, rank: Int,
        stars: Int, gained: Int, usualDaily: Double?, ratio: Double?, now: Instant, slot: Int = 1,
    ): DailyPick {
        val weekAgo = starsAt(repoId, day.minusDays(WEEK_DAYS))
        val repo = repoRepository.findById(repoId).orElse(null)
        val pick = DailyPick(
            pickedOn = day,
            repoId = repoId,
            source = source,
            sourceRank = rank,
            stars = stars,
            gained = gained,
            usualDaily = usualDaily,
            ratio = ratio,
            gained7d = weekAgo?.let { stars - it },
            createdAt = now,
            slot = slot,
        )
        // 번역, 포크, GitHub 값을 모두 채운 뒤 한 번에 저장한다.
        // pickSafely가 같은 클래스의 pickLatest를 부르면 트랜잭션이 걸리지 않아서, 저장 뒤에 바꾼 값은 DB에 남지 않는다.
        fillDetails(pick, repo)
        return pickRepository.save(pick)
    }

    /**
     * 번역, 포크 증가량, 열린 PR, 이슈, 후원자 중 비어 있는 값만 채운다.
     * 저장이 빠졌던 예전 몫을 채울 때도 쓰므로, 이미 있는 값은 덮어쓰지 않는다.
     */
    private fun fillDetails(pick: DailyPick, repo: Repo?) {
        if (pick.descriptionKo == null) {
            pick.descriptionKo = repo?.description?.let { translator.toKorean(it) }
        }
        if (pick.forksGained == null || pick.forksGained7d == null) {
            val day = pick.pickedOn
            forksAt(pick.repoId, day)?.let { forksNow ->
                if (pick.forksGained == null) {
                    val dayBefore = snapshotRepository.findLatestCapturedOnBefore(day)
                    pick.forksGained = dayBefore?.let { forksAt(pick.repoId, it) }?.let { forksNow - it }
                }
                if (pick.forksGained7d == null) {
                    pick.forksGained7d = forksAt(pick.repoId, day.minusDays(WEEK_DAYS))?.let { forksNow - it }
                }
            }
        }
        if (pick.openPrs == null && pick.openIssues == null && pick.sponsors == null) {
            repo?.fullName?.let { gitHubClient.repoExtras(it) }?.let { extras ->
                pick.openPrs = extras.openPrs
                pick.openIssues = extras.openIssues
                pick.sponsors = extras.sponsors
            }
        }
    }

    /** 값이 빠진 채 저장된 예전 몫을 채운다. 채운 개수를 돌려주고, 실패해도 예외를 밖으로 던지지 않는다. */
    fun fillMissingSafely(): Int =
        try {
            fillMissing()
        } catch (e: Exception) {
            log.warn("daily pick fill failed", e)
            0
        }

    fun fillMissing(): Int {
        var filled = 0
        pickRepository.findAll().filter { it.details().contains(null) }.forEach { pick ->
            val before = pick.details()
            fillDetails(pick, repoRepository.findById(pick.repoId).orElse(null))
            // 번역 키가 없을 때처럼 채울 게 없으면 저장하지 않는다.
            if (pick.details() != before) {
                pickRepository.save(pick)
                filled++
            }
        }
        if (filled > 0) log.info("filled {} daily picks", filled)
        return filled
    }

    private fun DailyPick.details(): List<Any?> =
        listOf(descriptionKo, forksGained, forksGained7d, openPrs, openIssues, sponsors)

    private fun forksAt(repoId: Long, day: LocalDate): Int? =
        snapshotRepository.findTopByRepoIdAndCapturedOnLessThanEqualOrderByCapturedOnDesc(repoId, day)?.forks

    private fun starsAt(repoId: Long, day: LocalDate): Int? =
        snapshotRepository.findTopByRepoIdAndCapturedOnLessThanEqualOrderByCapturedOnDesc(repoId, day)?.stars

    companion object {
        const val MAX_LIMIT = 60
        private const val WEEK_DAYS = 7L

        /** 하루에 고르는 오늘의 리포 수. */
        const val SLOTS = 3
        // 아직 공개 전인 몫이 앞에 있어도 MAX_LIMIT개를 채울 수 있는 만큼.
        const val MAX_READ = MAX_LIMIT + SLOTS - 1

        /** 몫 사이 공개 간격. 수집 직후 첫 몫을 열고, 6시간마다 다음 몫을 연다. */
        val SLOT_GAP: Duration = Duration.ofHours(6)

        fun visibleFrom(createdAt: Instant, slot: Int): Instant = createdAt.plus(SLOT_GAP.multipliedBy((slot - 1).toLong()))

        /**
         * 그때 고른 리포가 일주일 뒤 얼마나 더 컸는지. 고른 날의 별과 7일 뒤 기록을 비교한다.
         * 수집이 하루 빠진 정도(6일 뒤 기록)까지는 쓰고, 그보다 오래된 기록이면 기간이 달라 숫자를 과장하므로 null로 둔다.
         */
        fun weekAfter(pickStars: Int, pickedOn: LocalDate, snapshot: RepoSnapshot?): Int? {
            if (snapshot == null) return null
            if (snapshot.capturedOn.isBefore(pickedOn.plusDays(WEEK_DAYS - 1))) return null
            return snapshot.stars - pickStars
        }
    }
}
