package io.github.hiyuuna.trendtaker.auth

import org.springframework.security.crypto.argon2.Argon2PasswordEncoder
import org.springframework.stereotype.Component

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

    fun hash(password: String): String = encoder.encode(password)!!

    fun matches(password: String, hash: String?): Boolean {
        if (hash == null) {
            encoder.matches(password, dummyHash)
            return false
        }
        return encoder.matches(password, hash)
    }

    /** 저장된 해시가 지금 설정보다 약하면 로그인에 성공한 김에 다시 해시한다. */
    fun needsUpgrade(hash: String): Boolean = encoder.upgradeEncoding(hash)

    companion object {
        const val SALT_BYTES = 16
        const val HASH_BYTES = 32
        const val PARALLELISM = 1
        const val MEMORY_KIB = 19 * 1024
        const val ITERATIONS = 2
    }
}
