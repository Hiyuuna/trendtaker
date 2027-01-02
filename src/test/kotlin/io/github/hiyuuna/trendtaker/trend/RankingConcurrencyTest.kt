package io.github.hiyuuna.trendtaker.trend

import io.github.hiyuuna.trendtaker.collect.CompleteDay
import io.github.hiyuuna.trendtaker.repo.RepoRepository
import io.github.hiyuuna.trendtaker.repo.RepoSnapshotRepository
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.mockito.stubbing.Answer
import org.springframework.cache.caffeine.CaffeineCacheManager
import org.springframework.web.server.ResponseStatusException
import java.time.LocalDate
import java.util.concurrent.Callable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** 지난 날짜 순위를 여러 개 동시에 물어도 무거운 계산은 하나씩만 도는지 본다. DB 없이 값만 돌려주는 대역을 쓴다. */
class RankingConcurrencyTest {

    @Volatile
    private var holdFirst = false
    private val running = AtomicInteger()
    private val mostRunning = AtomicInteger()
    private val computed = AtomicInteger()
    private val gate = CountDownLatch(1)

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
            if (holdFirst) gate.await(20, TimeUnit.SECONDS) else Thread.sleep(20)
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
    fun longQueueIsTurnedAwayAtOnce() {
        holdFirst = true
        val service = TrendService(snapshots, repos, strategies, TrendCache(CaffeineCacheManager()), store, completeDay)
        val day = LocalDate.parse("2099-12-31")
        val askers = TrendService.MAX_WAITING * 3
        val turnedAway = CountDownLatch(1)
        val statuses = java.util.concurrent.ConcurrentLinkedQueue<Int>()
        val pool = Executors.newFixedThreadPool(askers)
        try {
            val jobs = (0L until askers).map { back ->
                pool.submit {
                    try {
                        service.trending(10, day.minusDays(back * 2))
                    } catch (e: ResponseStatusException) {
                        statuses += e.statusCode.value()
                        turnedAway.countDown()
                    }
                }
            }
            // 첫 계산이 끝나지 않았는데도, 기다리는 시간(10초)을 다 쓰지 않고 바로 돌려보낸 요청이 있어야 한다.
            assertTrue(turnedAway.await(5, TimeUnit.SECONDS))
            gate.countDown()
            jobs.forEach { it.get(20, TimeUnit.SECONDS) }
        } finally {
            gate.countDown()
            pool.shutdownNow()
        }

        assertEquals(setOf(503), statuses.toSet())
        assertTrue(statuses.size < askers)
        assertEquals(1, mostRunning.get())
    }

    @Test
    fun unknownLanguagesAreNotComputed() {
        val service = TrendService(snapshots, repos, strategies, TrendCache(CaffeineCacheManager()), store, completeDay)

        repeat(5) { service.trending(10, LocalDate.parse("2099-01-31"), language = "made-up-$it") }

        assertEquals(0, computed.get())
    }

    @Test
    fun sameRankingTakesOnePlaceInTheQueue() {
        holdFirst = true
        val service = TrendService(snapshots, repos, strategies, TrendCache(CaffeineCacheManager()), store, completeDay)
        val day = LocalDate.parse("2099-12-31")
        val started = CountDownLatch(1)
        val pool = Executors.newFixedThreadPool(TrendService.MAX_WAITING * 3)
        try {
            val first = pool.submit { service.trending(10, day) }
            // 첫 계산이 붙잡힌 동안, 줄 길이의 두 배가 넘는 요청이 모두 같은 다른 날짜를 묻는다.
            val jobs = List(TrendService.MAX_WAITING * 2) {
                pool.submit {
                    started.await()
                    service.trending(10, day.minusDays(10))
                }
            }
            started.countDown()
            Thread.sleep(300)
            gate.countDown()
            // 503으로 밀려난 요청이 있으면 get이 예외를 던진다.
            (jobs + first).forEach { it.get(20, TimeUnit.SECONDS) }
        } finally {
            gate.countDown()
            pool.shutdownNow()
        }

        assertEquals(4, computed.get())
    }
}
