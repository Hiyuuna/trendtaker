package io.github.hiyuuna.trendtaker.auth

import org.springframework.security.crypto.argon2.Argon2PasswordEncoder
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Component
import org.springframework.web.server.ResponseStatusException
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit

/**
 * 비밀번호는 Argon2id로 해시해서 저장한다. OWASP Password Storage Cheat Sheet의 최소 설정
 * (메모리 19 MiB, 반복 2, 병렬 1)을 쓴다. 메모리를 많이 쓰게 해서 GPU로 한꺼번에 대입하기 어렵게 한다.
 * 해시 문자열 안에 설정이 함께 들어 있어서, 나중에 설정을 올려도 예전 해시를 그대로 확인할 수 있다.
 */
@Component
class Passwords {
    private val encoder = Argon2PasswordEncoder(SALT_BYTES, HASH_BYTES, PARALLELISM, MEMORY_KIB, ITERATIONS)

    // 없는 아이디로 로그인할 때도 같은 시간만큼 해시를 계산해서, 응답 시간으로 아이디가 있는지 알 수 없게 한다.
    private val dummyHash: String by lazy { encoder.encode("trendtaker-dummy-password")!! }

    // 해시 하나가 힙을 19 MiB 쓴다. 로그인이 한꺼번에 몰리면 힙(300 MB)이 바로 차서 앱이 꺼지므로 동시에 몇 개만 계산한다.
    private val slots = Semaphore(MAX_CONCURRENT, true)

    fun hash(password: String): String = limited { encoder.encode(password)!! }

    fun matches(password: String, hash: String?): Boolean = limited {
        if (hash == null) {
            encoder.matches(password, dummyHash)
            false
        } else {
            encoder.matches(password, hash)
        }
    }

    /** 자리가 날 때까지 잠깐 기다리고, 그래도 없으면 503으로 돌려보낸다. */
    internal fun <T> limited(block: () -> T): T {
        if (!slots.tryAcquire(WAIT_SECONDS, TimeUnit.SECONDS)) {
            throw ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "too many sign-ins at once, try again shortly")
        }
        return try {
            block()
        } finally {
            slots.release()
        }
    }

    /** 저장된 해시가 지금 설정보다 약하면 로그인에 성공한 김에 다시 해시한다. */
    fun needsUpgrade(hash: String): Boolean = encoder.upgradeEncoding(hash)

    companion object {
        const val SALT_BYTES = 16
        const val HASH_BYTES = 32
        const val PARALLELISM = 1
        const val MEMORY_KIB = 19 * 1024
        const val ITERATIONS = 2
        const val MAX_CONCURRENT = 2
        private const val WAIT_SECONDS = 5L
    }
}
