package io.github.hiyuuna.trendtaker.trend

import io.github.hiyuuna.trendtaker.algo.Signals
import io.github.hiyuuna.trendtaker.algo.Similarity
import io.github.hiyuuna.trendtaker.algo.Statistics
import io.github.hiyuuna.trendtaker.algo.Text
import io.github.hiyuuna.trendtaker.repo.RepoName
import io.github.hiyuuna.trendtaker.repo.RepoRepository
import io.github.hiyuuna.trendtaker.repo.RepoSnapshotRepository
import org.springframework.cache.annotation.Cacheable
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.server.ResponseStatusException
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.max
import kotlin.math.roundToInt

data class DailyGain(val date: LocalDate, val gained: Double)

/** 오래 건너뛰다가 다시 확인했을 때 별이 늘어 있던 기록. 그 사이 매일 관측한 게 아니라서 "며칠 만에 다시 관측"으로만 말한다. */
data class Resumed(val on: LocalDate, val afterDays: Long, val gained: Int)

data class RepoInsights(
    val fullName: String,
    val dailyGains: List<DailyGain>,
    /** 평소보다 별이 비정상적으로 많이 는 날(MAD 수정 Z 점수 3.5 초과). 별 몰아주기를 의심해 볼 날이다. */
    val spikeDays: List<LocalDate>,
    /** 하루 별 증가의 지수 가중 이동평균. 최근 흐름을 하나의 숫자로 보여 준다. */
    val trend: Double?,
    /** 최근 14일 하루 증가량의 기울기. 양수면 점점 빨리 늘고 있다. */
    val acceleration: Double?,
    /** 홀트 이중 지수평활로 예측한 내일 별 증가. 참고용 추정치다. */
    val forecastTomorrow: Int?,
    /** CUSUM으로 찾은 급상승 시작일. */
    val risingSince: LocalDate?,
    /** 최근 하루 증가가 추적 중인 리포 가운데 상위 몇 %인지(백분위). */
    val percentile: Double?,
    /** 토픽이 많이 겹치는 리포. */
    val similar: List<String>,
    /** 이름과 설명이 거의 같은 미러, 포크로 보이는 리포. */
    val duplicates: List<String>,
    /** 잠잠해서 건너뛰던 리포가 다시 확인했을 때 별이 늘어 있었으면 그 기록. */
    val resumed: Resumed? = null,
)

@Service
class RepoInsightsService(
    private val repoRepository: RepoRepository,
    private val snapshotRepository: RepoSnapshotRepository,
    private val trendService: TrendService,
    private val repoCatalog: RepoCatalog,
) {

    @Cacheable(TrendCache.INSIGHTS, key = "#p0.toLowerCase()", unless = "#result == null")
    fun insights(fullName: String): RepoInsights? {
        val repo = repoRepository.findFirstByFullNameIgnoreCaseOrderByUpdatedAtDesc(fullName) ?: return null
        val points = snapshotRepository.findByRepoIdOrderByCapturedOnAsc(repo.id).map { it.capturedOn to it.stars }
        val gains = dailyGains(points)
        val values = gains.map { it.gained }

        val spikes = if (values.size >= MIN_DAYS) Statistics.outlierIndexes(values).map { gains[it].date } else emptyList()
        val recent = values.takeLast(SLOPE_DAYS)
        val acceleration = if (recent.size >= 3) {
            Statistics.slope(recent.indices.map { it.toDouble() }, recent)
        } else {
            null
        }
        val forecast = if (values.size >= 3) {
            max(0.0, Statistics.holtForecast(values, HOLT_ALPHA, HOLT_BETA, 1)).roundToInt()
        } else {
            null
        }
        val risingSince = risingSince(values)?.let { gains[it].date }

        val today = trendService.latestStats()
        val percentile = today[repo.id]?.let { stat ->
            Statistics.percentileRank(stat.gained.toDouble(), today.values.map { it.gained.toDouble() })
        }

        val others = repoCatalog.entries().filter { it.id != repo.id }
        val similar = Similarity.mostSimilar(
            repo.topics.toSet(),
            others.filter { it.topics.isNotEmpty() }.associate { it.fullName to it.topics },
            SIMILAR_LIMIT,
        ).map { it.first }
        val duplicates = others.filter {
            Text.isLikelyDuplicate(repo.fullName, repo.description, it.fullName, it.description)
        }.map { it.fullName }.sorted()

        return RepoInsights(
            fullName = repo.fullName,
            dailyGains = gains,
            spikeDays = spikes,
            trend = if (values.isEmpty()) null else round1(Statistics.ewma(values, EWMA_ALPHA).last()),
            acceleration = acceleration?.let(::round1),
            forecastTomorrow = forecast,
            risingSince = risingSince,
            percentile = percentile?.let(::round1),
            similar = similar,
            duplicates = duplicates,
            resumed = resumedAfterGap(points),
        )
    }

    // 평소 수준은 앞쪽 값들의 평균으로 잡고, 평소의 절반 이상씩 더 느는 날이 이어져
    // 누적이 평소 하루치의 4배를 넘으면 급상승으로 본다. 평소 값이 0에 가까우면 최소 1로 둔다.
    //
    // 예전에는 전체 기록의 맨 앞 7일을 평소로 잡고 처음 기준을 넘은 날을 돌려줬다. 그러면 오래 추적한 리포는
    // 몇 달 전에 한 번 뜬 날이 계속 "급상승 시작일"로 나오고, 발견한 주가 가장 뜨거웠던 리포는 그 뒤 무엇도 잡히지 않았다.
    // 지금 뜨는 중인지를 보려는 값이라 최근 RISING_WINDOW일만 보고, 최근 RISING_RECENT일 안에 평소보다 많이 는 날이
    // 하나도 없으면(이미 식었으면) 돌려주지 않는다. 돌려주는 값은 전체 기록에서의 위치다.
    private fun risingSince(values: List<Double>): Int? {
        if (values.size < MIN_DAYS) return null
        val offset = maxOf(0, values.size - RISING_WINDOW)
        val recent = values.drop(offset)
        val baseline = minOf(BASELINE_DAYS, recent.size - 1)
        val usual = max(1.0, recent.take(baseline).average())
        val drift = usual * 0.5
        if (recent.takeLast(RISING_RECENT).none { it > usual + drift }) return null
        return Signals.cusum(recent, baseline, drift = drift, threshold = usual * 4)?.startedAt?.plus(offset)
    }

    private fun round1(value: Double) = (value * 10).roundToInt() / 10.0

    companion object {
        const val MIN_DAYS = 5
        const val SLOPE_DAYS = 14
        const val BASELINE_DAYS = 7
        const val RISING_WINDOW = 30
        const val RISING_RECENT = 7
        const val SIMILAR_LIMIT = 5
        const val EWMA_ALPHA = 0.3
        const val HOLT_ALPHA = 0.5
        const val HOLT_BETA = 0.3

        const val RESUME_GAP_DAYS = 14L
        const val RESUME_RECENT_DAYS = 14L

        /**
         * 기록 사이 간격이 RESUME_GAP_DAYS 이상 비었다가(잠잠해서 건너뛴 기간) 다시 찍었을 때 별이 늘어 있었으면 돌려준다.
         * 오래전 일은 지금 다시 뜨는 것과 상관없으니, 마지막 기록에서 RESUME_RECENT_DAYS 안에 있었던 것만 본다.
         */
        fun resumedAfterGap(points: List<Pair<LocalDate, Int>>): Resumed? {
            val last = points.lastOrNull()?.first ?: return null
            return points.zipWithNext().lastOrNull { (from, to) ->
                ChronoUnit.DAYS.between(from.first, to.first) >= RESUME_GAP_DAYS &&
                    to.second > from.second &&
                    ChronoUnit.DAYS.between(to.first, last) <= RESUME_RECENT_DAYS
            }?.let { (from, to) -> Resumed(to.first, ChronoUnit.DAYS.between(from.first, to.first), to.second - from.second) }
        }

        /** 스냅샷 사이에 빠진 날이 있으면 늘어난 별을 날짜 수로 나눠 하루 평균으로 만든다. */
        fun dailyGains(points: List<Pair<LocalDate, Int>>): List<DailyGain> =
            points.zipWithNext { (fromDay, fromStars), (toDay, toStars) ->
                val days = ChronoUnit.DAYS.between(fromDay, toDay).coerceAtLeast(1)
                DailyGain(toDay, (toStars - fromStars).toDouble() / days)
            }
    }
}

@RestController
class RepoInsightsController(private val repoInsightsService: RepoInsightsService) {

    @GetMapping("/repos/{owner}/{name}/insights")
    fun insights(@PathVariable owner: String, @PathVariable name: String): RepoInsights {
        if (!RepoName.isPlausible(owner, name)) throw ResponseStatusException(HttpStatus.NOT_FOUND, "repository not tracked")
        return repoInsightsService.insights("$owner/$name")
            ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "repository not tracked")
    }
}
