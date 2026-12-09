package io.github.hiyuuna.trendtaker.auth

enum class PasswordProblem { TOO_SHORT, TOO_LONG, CONTAINS_USERNAME, TOO_SIMPLE, COMMON }

/**
 * 비밀번호 규칙은 NIST SP 800-63B Rev.4를 따른다. 비밀번호만으로 로그인하므로 최소 15자를 기본으로 두고,
 * 대문자, 숫자, 특수문자를 섞으라는 조합 규칙은 걸지 않는다. 대신 흔한 비밀번호, 아이디가 들어간 비밀번호,
 * 같은 글자만 반복한 비밀번호는 막는다. 길이는 바이트가 아니라 글자(코드 포인트) 수로 센다.
 */
object PasswordPolicy {
    const val MAX_LENGTH = 128
    private const val MIN_DISTINCT = 4

    private val common: Set<String> by lazy {
        PasswordPolicy::class.java.getResourceAsStream("/auth/common-passwords.txt")
            ?.bufferedReader()?.useLines { lines ->
                lines.map { it.trim().lowercase() }.filter { it.isNotEmpty() && !it.startsWith("#") }.toSet()
            }.orEmpty()
    }

    fun problem(username: String, password: String, minLength: Int): PasswordProblem? {
        val length = password.codePointCount(0, password.length)
        val lower = password.lowercase()
        return when {
            length < minLength -> PasswordProblem.TOO_SHORT
            length > MAX_LENGTH -> PasswordProblem.TOO_LONG
            username.isNotEmpty() && lower.contains(username.lowercase()) -> PasswordProblem.CONTAINS_USERNAME
            lower.codePoints().distinct().count() < MIN_DISTINCT -> PasswordProblem.TOO_SIMPLE
            lower in common -> PasswordProblem.COMMON
            else -> null
        }
    }
}

/** 아이디는 영문 소문자, 숫자, _, - 로 3~20자. 첫 글자는 영문이나 숫자. 운영자로 오해할 이름은 막는다. */
object Username {
    private val PATTERN = Regex("^[a-z0-9][a-z0-9_-]{2,19}$")
    private val RESERVED = setOf("admin", "administrator", "root", "system", "support", "trendtaker", "staff", "official", "moderator")

    fun normalize(raw: String): String = raw.trim().lowercase()

    fun isValid(normalized: String): Boolean = PATTERN.matches(normalized) && normalized !in RESERVED
}
