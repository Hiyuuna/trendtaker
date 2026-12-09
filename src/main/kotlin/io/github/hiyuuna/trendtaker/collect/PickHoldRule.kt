package io.github.hiyuuna.trendtaker.collect

/**
 * 오늘의 리포를 골라도 될 만큼 수집이 온전했는지 판단한다.
 * 수집 직후와 서버 시작 때 같은 기준을 쓰도록 한곳에 모았다. null이면 골라도 되고, 아니면 보류 이유다.
 */
object PickHoldRule {
    const val MAX_FAILURE_RATIO = 0.05

    // 분모는 오늘 스냅샷이 있어야 하는 리포 수다. 같은 날 다시 수집할 때는 앞에서 이미 찍은 리포도 넣어서,
    // 남은 몇 개만 다시 가져온 재수집이 작은 분모 때문에 실패율이 크게 보이지 않게 한다.
    fun failureRatio(result: CollectResult): Double {
        val expected = result.tracked + result.alreadyCaptured + result.failed
        return if (expected == 0) 0.0 else result.failed.toDouble() / expected
    }

    /** 시작할 때처럼 수집 결과 대신 마지막 실행 기록만 있을 때 같은 기준으로 판단한다. */
    fun reason(run: CollectRun): String? = when (run.status) {
        CollectStatus.SUCCEEDED -> null
        CollectStatus.RUNNING, CollectStatus.FAILED -> "마지막 수집이 끝나지 않음"
        CollectStatus.PARTIAL -> reason(
            CollectResult(
                discovered = run.discovered ?: 0,
                tracked = run.tracked ?: 0,
                failed = run.failed ?: 0,
                alreadyCaptured = run.alreadyCaptured ?: 0,
                discoverError = run.error,
                stoppedByRateLimit = run.stoppedByRateLimit == true,
            ),
        )
    }

    fun reason(result: CollectResult): String? {
        if (result.discoverError != null) return "탐색 오류"
        if (result.stoppedByRateLimit) return "API 한도로 중단"
        val ratio = failureRatio(result)
        if (ratio >= MAX_FAILURE_RATIO) {
            val percent = Math.round(ratio * 100)
            return "수집 실패 $percent% (기준 ${Math.round(MAX_FAILURE_RATIO * 100)}%)"
        }
        return null
    }
}
