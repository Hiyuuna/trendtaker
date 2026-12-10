package io.github.hiyuuna.trendtaker.history

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/** 한 페이지의 첫 번째 별이 눌린 시각. 그 시점의 누적 별 수는 (page - 1) * PER_PAGE + 1 이다. */
data class PageStart(val page: Int, val firstStarredAt: Instant)

data class EstimatedPoint(val date: LocalDate, val stars: Int)

/**
 * 별을 누른 사람 목록은 오래된 순서로 100명씩 나온다. 모든 페이지를 받으면 별 수만큼 요청이 들어서,
 * 페이지를 고르게 몇 개만 골라 각 페이지 첫 별의 시각을 찍는다. 페이지 번호로 그 시각의 누적 별 수를 알 수 있다.
 */
object StarSampling {

    const val PER_PAGE = 100

    /** 받아 볼 페이지 번호. 1쪽과 마지막 쪽을 꼭 넣고, 그 사이를 고르게 나눈다. GitHub가 보여 주는 끝(pageCap)을 넘지 않는다. */
    fun pagesToSample(totalStars: Int, samples: Int, pageCap: Int): List<Int> {
        if (totalStars <= 0 || samples <= 0 || pageCap <= 0) return emptyList()
        val last = minOf((totalStars + PER_PAGE - 1) / PER_PAGE, pageCap)
        if (last <= samples) return (1..last).toList()
        if (samples == 1) return listOf(1)
        return (0 until samples)
            .map { i -> 1 + Math.round(i.toDouble() * (last - 1) / (samples - 1)).toInt() }
            .distinct()
    }

    /** 전체 페이지가 GitHub가 보여 주는 끝을 넘으면, 최근 구간은 채울 수 없다. */
    fun isCapped(totalStars: Int, pageCap: Int): Boolean =
        (totalStars + PER_PAGE - 1) / PER_PAGE > pageCap

    /**
     * 페이지 시작 시각을 날짜별 누적 별 수로 바꾼다. 같은 날은 큰 값을 남기고,
     * 별을 취소한 사람 때문에 줄어드는 구간은 앞의 값을 이어 써서 줄어들지 않게 한다.
     */
    fun toDaily(starts: List<PageStart>): List<EstimatedPoint> {
        val byDay = sortedMapOf<LocalDate, Int>()
        starts.forEach { s ->
            val day = LocalDate.ofInstant(s.firstStarredAt, ZoneOffset.UTC)
            val stars = (s.page - 1) * PER_PAGE + 1
            byDay.merge(day, stars, ::maxOf)
        }
        var running = 0
        return byDay.map { (day, stars) ->
            running = maxOf(running, stars)
            EstimatedPoint(day, running)
        }
    }

    /** 직접 수집한 첫날보다 앞선 추정 값만 남겨서, 같은 날을 두 번 그리지 않는다. */
    fun beforeObserved(points: List<EstimatedPoint>, firstObserved: LocalDate?): List<EstimatedPoint> =
        if (firstObserved == null) points else points.filter { it.date < firstObserved }
}
