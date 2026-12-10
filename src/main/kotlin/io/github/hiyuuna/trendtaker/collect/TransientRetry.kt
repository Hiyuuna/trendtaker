package io.github.hiyuuna.trendtaker.collect

import org.springframework.web.client.HttpServerErrorException
import org.springframework.web.client.ResourceAccessException
import java.time.Duration
import kotlin.random.Random

// 실패가 5%를 넘으면 그날 오늘의 리포를 보류하므로, 잠깐 기다리면 풀리는 실패는 한 번 더 해 본다.
// 다시 해서 나을 수 있는 실패는 GitHub 5xx와 연결, 읽기 시간 초과 같은 I/O 오류뿐이다.
// 404, 403 같은 4xx와 한도 초과는 다시 해도 같으니 바로 넘긴다.
object TransientRetry {
    fun isTransient(e: Exception): Boolean = e is HttpServerErrorException || e is ResourceAccessException

    // GitHub가 잠깐 흔들려 여러 리포가 한꺼번에 실패해도 다시 보내는 순간이 한 점에 몰리지 않게, 기다리는 시간에
    // 최대 1초의 무작위 값을 더한다.
    private val MAX_JITTER: Duration = Duration.ofSeconds(1)

    fun <T> once(
        delay: Duration,
        sleep: (Duration) -> Unit = { Thread.sleep(it.toMillis()) },
        jitter: () -> Duration = { Duration.ofMillis(Random.nextLong(MAX_JITTER.toMillis() + 1)) },
        block: () -> T,
    ): T =
        try {
            block()
        } catch (e: Exception) {
            if (!isTransient(e)) throw e
            sleep(delay.plus(jitter()))
            block()
        }
}
