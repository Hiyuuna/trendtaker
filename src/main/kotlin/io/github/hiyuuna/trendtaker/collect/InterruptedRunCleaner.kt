package io.github.hiyuuna.trendtaker.collect

import org.slf4j.LoggerFactory
import org.springframework.boot.context.event.ApplicationReadyEvent
import org.springframework.context.event.EventListener
import org.springframework.core.annotation.Order
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Transactional
import java.time.Instant

/**
 * 수집 도중 서버가 재시작되면 그 실행 기록은 RUNNING으로 영원히 남는다.
 * 시작할 때 이 프로세스보다 먼저 시작된 RUNNING 기록을 실패로 닫아서 /status가 실제 상태를 보여 주게 한다.
 */
@Component
class InterruptedRunCleaner(private val collectRunRepository: CollectRunRepository) {
    private val log = LoggerFactory.getLogger(javaClass)
    private val startedAt = Instant.now()

    // 리스너가 값을 돌려주면 Spring이 그 값을 새 이벤트로 다시 보내서, 리스너는 Unit으로 따로 둔다.
    @EventListener(ApplicationReadyEvent::class)
    @Order(0)
    fun onReady() {
        closeInterrupted()
    }

    @Transactional
    fun closeInterrupted(): Int {
        val runs = collectRunRepository.findByStatusAndStartedAtBefore(CollectStatus.RUNNING, startedAt)
        runs.forEach {
            it.status = CollectStatus.FAILED
            it.finishedAt = it.finishedAt ?: Instant.now()
            it.error = INTERRUPTED
        }
        if (runs.isNotEmpty()) {
            collectRunRepository.saveAll(runs)
            log.warn("closed {} interrupted collect run(s)", runs.size)
        }
        return runs.size
    }

    companion object {
        const val INTERRUPTED = "서버 재시작으로 중단됨"
    }
}
