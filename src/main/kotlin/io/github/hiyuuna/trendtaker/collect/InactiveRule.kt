package io.github.hiyuuna.trendtaker.collect

import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Component

/**
 * 쉬는 리포 기준. days일 넘게 지켜본 리포 중 days일 동안 별이 minGain개보다 적게 는 리포는 매일 수집하지 않고,
 * 일주일에 한 번만 다시 확인한다(CollectService.RECHECK_DAYS). 탐색 검색에 다시 걸려 별이 minGain개 넘게 늘었으면 바로 다시 찍는다.
 */
@Component
class InactiveRule(
    @Value("\${collect.inactive-days:7}") val days: Long,
    @Value("\${collect.inactive-min-gain:10}") val minGain: Int,
)
