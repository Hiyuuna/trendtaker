package io.github.hiyuuna.trendtaker.trend

import io.github.hiyuuna.trendtaker.collect.CompleteDay
import io.github.hiyuuna.trendtaker.repo.RepoRepository
import io.github.hiyuuna.trendtaker.repo.RepoSnapshotRepository
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.mockito.stubbing.Answer
import org.springframework.cache.caffeine.CaffeineCacheManager
import java.time.LocalDate
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.assertEquals

/** 지난 날짜 순위를 여러 개 동시에 물어도 무거운 계산은 하나씩만 도는지 본다. DB 없이 값만 돌려주는 대역을 쓴다. */
class RankingConcurrencyTest {

    private val running = AtomicInteger()
    private val mostRunning = AtomicInteger()
    private val computed = AtomicInteger()

    private val completeDay = mock(CompleteDay::class.java, Answer<Any?> { it.arguments.firstOrNull() })
    private val repos = mock(RepoRepository::class.java, Answer<Any?> { emptyList<Any>() })
    private val snapshots = mock(
        RepoSnapshotRepository::class.java,
        Answer<Any?> { if (it.method.name == "findLatestCapturedOnBefore") (it.arguments[0] as LocalDate).minusDays(1) else emptyList<Any>() },
    )
    private val store = mock(
        RankingStore::class.java,
        Answer<Any?> {
            if (it.method.name != "load") return@Answer null
            mostRunning.accumulateAndGet(running.incrementAndGet(), ::maxOf)
            Thread.sleep(20)
            running.decrementAndGet()
            computed.incrementAndGet()
            emptyList<Gain>()
        },
    )
    private val strategies = TrendSort.entries.map { entry ->
        object : RankingStrategy {
            override val sort = entry
            override fun rank(gains: List<Gain>, context: RankingContext) = Ranking(gains, compareBy { it.repoId })
        }
    }

    @Test
    fun differentDaysAreComputedOneAtATime() {
        val service = TrendService(snapshots, repos, strategies, TrendCache(CaffeineCacheManager()), store, completeDay)
        val day = LocalDate.parse("2099-01-31")
        val pool = Executors.newFixedThreadPool(6)
        try {
            // 하루씩 띄워서 물으면 비교용 전날 순위까지 12개가 서로 다른 계산이 된다.
            val asked = (0L until 6L).map { day.minusDays(it * 2) }
            pool.invokeAll(asked.map { Callable { service.trending(10, it) } }).forEach { it.get() }
        } finally {
            pool.shutdownNow()
        }

        assertEquals(12, computed.get())
        assertEquals(1, mostRunning.get())
    }

    @Test
    fun sameDayIsComputedOnce() {
        val service = TrendService(snapshots, repos, strategies, TrendCache(CaffeineCacheManager()), store, completeDay)
        val pool = Executors.newFixedThreadPool(6)
        try {
            pool.invokeAll(List(6) { Callable { service.trending(10, LocalDate.parse("2099-01-31")) } }).forEach { it.get() }
        } finally {
            pool.shutdownNow()
        }

        // 그날 순위와 비교용 전날 순위, 두 번뿐이다.
        assertEquals(2, computed.get())
    }

    @Test
    fun unknownLanguagesAreNotComputed() {
        val service = TrendService(snapshots, repos, strategies, TrendCache(CaffeineCacheManager()), store, completeDay)

        repeat(5) { service.trending(10, LocalDate.parse("2099-01-31"), language = "made-up-$it") }

        assertEquals(0, computed.get())
    }
}
