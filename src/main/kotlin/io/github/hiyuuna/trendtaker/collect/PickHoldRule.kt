package io.github.hiyuuna.trendtaker.collect

/**
 * 오늘의 리포를 골라도 될 만큼 수집이 온전했는지 판단한다.
 * 수집 직후와 서버 시작 때 같은 기준을 쓰도록 한곳에 모았다. null이면 골라도 되고, 아니면 보류 이유다.
 */
object PickHoldRule {
    const val MAX_FAILURE_RATIO = 0.05

    fun failureRatio(result: CollectResult): Double {
        val attempted = result.tracked + result.failed
        return if (attempted == 0) 0.0 else result.failed.toDouble() / attempted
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
