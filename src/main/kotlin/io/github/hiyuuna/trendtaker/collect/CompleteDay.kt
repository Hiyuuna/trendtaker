package io.github.hiyuuna.trendtaker.collect

import io.github.hiyuuna.trendtaker.repo.RepoSnapshotRepository
import org.springframework.stereotype.Component
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * 순위를 계산해도 되는 가장 최근 수집일.
 *
 * 예전에는 스냅샷의 가장 큰 날짜를 그대로 최신 날짜로 썼다. 그러면 수집이 시작돼 오늘 스냅샷이 한 줄만 들어가도
 * 오늘이 최신 날짜가 되어, 수집이 끝날 때까지 들어온 요청은 일부 리포만 있는 오늘 데이터로 순위를 계산했다.
 * (탐색 단계에서는 만든 지 30일 이내 리포만 찍혀 있다.)
 *
 * 그날 제대로 끝난 수집이 없으면(아직 돌고 있거나 도중에 실패했으면) 그날을 건너뛰고 앞 수집일을 돌려준다.
 * - 그날 끝난 수집이 하나라도 있으면(재수집 중) 그날을 그대로 쓴다. 이미 보여 주던 날짜가 뒤로 갔다 오지 않게 한다.
 * - 수집 기록이 아예 없는 날(직접 넣은 데이터)은 그대로 쓴다.
 * - 수집 도중 서버가 꺼지면 그 기록은 시작할 때 실패로 닫힌다(InterruptedRunCleaner). 그때까지 찍힌 리포가 몇 개 안 될 수 있어서
 *   그날도 건너뛴다. 재수집이 끝나면 그날이 보인다. 예전에는 실패도 끝난 것으로 봐서 일부 리포만 있는 순위가 나갔다.
 */
@Component
class CompleteDay(
    private val snapshotRepository: RepoSnapshotRepository,
    private val collectRunRepository: CollectRunRepository,
) {

    fun latest(): LocalDate? {
        val latest = snapshotRepository.findLatestCapturedOn() ?: return null
        if (isUsable(latest)) return latest
        // 며칠 이어서 실패했을 수 있어 쓸 수 있는 날이 나올 때까지 거슬러 본다.
        return generateSequence(snapshotRepository.findLatestCapturedOnBefore(latest), snapshotRepository::findLatestCapturedOnBefore)
            .take(MAX_LOOK_BACK)
            .firstOrNull(::isUsable)
    }

    /** date까지의 수집일 중 가장 최근 것. 수집 중인 날은 넘지 않는다. */
    fun latestUpTo(date: LocalDate): LocalDate? {
        val latest = latest() ?: return null
        return snapshotRepository.findLatestCapturedOnAtOrBefore(minOf(date, latest))
    }

    // 수집 날짜는 UTC 기준이라, 그날 UTC 0시부터 다음 날 0시 전까지 시작한 실행을 본다.
    private fun isUsable(day: LocalDate): Boolean {
        val start = day.atStartOfDay(ZoneOffset.UTC).toInstant()
        val runs = collectRunRepository.findByStartedAtGreaterThanEqualAndStartedAtLessThan(start, start.plus(Duration.ofDays(1)))
        return runs.isEmpty() || runs.any { it.status == CollectStatus.SUCCEEDED || it.status == CollectStatus.PARTIAL }
    }

    companion object {
        private const val MAX_LOOK_BACK = 30
    }
}
