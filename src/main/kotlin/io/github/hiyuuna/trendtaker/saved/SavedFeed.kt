package io.github.hiyuuna.trendtaker.saved

import io.github.hiyuuna.trendtaker.collect.CompleteDay
import io.github.hiyuuna.trendtaker.repo.RepoName
import io.github.hiyuuna.trendtaker.repo.RepoRepository
import io.github.hiyuuna.trendtaker.repo.RepoSnapshot
import io.github.hiyuuna.trendtaker.repo.RepoSnapshotRepository
import io.github.hiyuuna.trendtaker.trend.GainScale
import io.github.hiyuuna.trendtaker.trend.TrendService
import org.springframework.http.CacheControl
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.stereotype.Service
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.server.ResponseStatusException
import java.time.LocalDate
import java.time.temporal.ChronoUnit

data class SavedFeedRequest(val repos: List<String> = emptyList())

/** 담아 둔 리포 하나의 오늘 소식. 추적하지 않는 리포는 tracked=false로 이름만 돌려준다. */
data class SavedItem(
    val fullName: String,
    val tracked: Boolean,
    val htmlUrl: String? = null,
    val description: String? = null,
    val language: String? = null,
    val stars: Int? = null,
    val gainedDay: Int? = null,
    val gainedWeek: Int? = null,
    // 오늘 일간 상위 100위 안이면 그 순위.
    val dayRank: Int? = null,
    val capturedOn: LocalDate? = null,
)

data class SavedFeedResponse(val date: LocalDate?, val items: List<SavedItem>)

/**
 * 사용자가 담아 둔 리포 목록을 받아 오늘 소식을 돌려준다. 목록은 저장하지 않는다.
 * 담은 목록은 브라우저에만 있고, 소식을 볼 때만 요청 본문으로 잠깐 받는다.
 */
@Service
class SavedFeedService(
    private val repoRepository: RepoRepository,
    private val snapshotRepository: RepoSnapshotRepository,
    private val trendService: TrendService,
    private val completeDay: CompleteDay,
) {
    fun feed(names: List<String>): SavedFeedResponse {
        val day = completeDay.latest()
        val repos = repoRepository.findAllByLowerFullNameIn(names.map { it.lowercase() }.toSet())
            .associateBy { it.fullName.lowercase() }
        if (day == null || repos.isEmpty()) {
            val items = names.map { name ->
                repos[name.lowercase()]?.let { SavedItem(it.fullName, true, it.htmlUrl, it.description, it.language) } ?: SavedItem(name, false)
            }
            return SavedFeedResponse(day, items)
        }
        val ids = repos.values.map { it.id }
        val now = snapshotRepository.findLatestPerRepoAtOrBefore(ids, day).associateBy { it.repoId }
        val dayBefore = snapshotRepository.findLatestCapturedOnBefore(day)
        val before = dayBefore?.let { snapshotRepository.findLatestPerRepoAtOrBefore(ids, it).associateBy { s -> s.repoId } }.orEmpty()
        val weekAgo = snapshotRepository.findLatestPerRepoAtOrBefore(ids, day.minusDays(WEEK_DAYS)).associateBy { it.repoId }
        // 일간 순위는 캐시된 결과를 쓴다. 이 요청 때문에 순위를 매번 다시 계산하지 않게 하려는 것이다.
        val top = trendService.trending(TrendService.MAX_LIMIT)
        val ranks = if (top.to == day) top.items.associate { it.fullName.lowercase() to it.rank } else emptyMap()

        val items = names.map { name ->
            val repo = repos[name.lowercase()] ?: return@map SavedItem(name, false)
            val current = now[repo.id]
            SavedItem(
                fullName = repo.fullName,
                tracked = true,
                htmlUrl = repo.htmlUrl,
                description = repo.description,
                language = repo.language,
                stars = current?.stars,
                gainedDay = scaledGain(current, before[repo.id], dayBefore?.let { ChronoUnit.DAYS.between(it, day) } ?: 1),
                gainedWeek = scaledGain(current, weekAgo[repo.id], WEEK_DAYS),
                dayRank = ranks[repo.fullName.lowercase()],
                capturedOn = current?.capturedOn,
            )
        }
        return SavedFeedResponse(day, items)
    }

    companion object {
        const val MAX_REPOS = 200
        private const val WEEK_DAYS = 7L

        /** 비교할 기록이 없으면 증가량을 모른다(null). 0과 구분한다. */
        fun gain(now: Int?, then: Int?): Int? = if (now == null || then == null) null else now - then

        /** 두 기록 사이가 spanDays보다 길면(그 사이 찍히지 않은 날이 있으면) 순위표와 같은 방식으로 구간 길이에 맞춘다. */
        fun scaledGain(now: RepoSnapshot?, then: RepoSnapshot?, spanDays: Long): Int? {
            val raw = gain(now?.stars, then?.stars) ?: return null
            return GainScale.toSpan(raw, ChronoUnit.DAYS.between(then!!.capturedOn, now!!.capturedOn), spanDays)
        }
    }
}

@RestController
class SavedFeedController(private val savedFeedService: SavedFeedService) {

    // 담은 목록을 주소(GET 쿼리)로 받으면 서버 접속 로그에 그대로 남는다. 그래서 요청 본문(POST)으로 받고,
    // 응답도 브라우저나 중간 캐시에 남지 않게 한다.
    @PostMapping("/saved")
    fun feed(@RequestBody request: SavedFeedRequest): ResponseEntity<SavedFeedResponse> {
        val names = request.repos.map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }
        if (names.size > SavedFeedService.MAX_REPOS) {
            throw ResponseStatusException(HttpStatus.BAD_REQUEST, "at most ${SavedFeedService.MAX_REPOS} repositories")
        }
        val valid = names.filter { name ->
            val parts = name.split("/")
            parts.size == 2 && RepoName.isPlausible(parts[0], parts[1])
        }
        return ResponseEntity.ok()
            .cacheControl(CacheControl.noStore())
            .body(savedFeedService.feed(valid))
    }
}
