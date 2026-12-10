package io.github.hiyuuna.trendtaker.repo

/** GitHub에서 나올 수 없는 길이의 owner/name은 DB에 묻기 전에 걸러 낸다. */
object RepoName {
    const val MAX_OWNER_LENGTH = 39
    const val MAX_NAME_LENGTH = 100

    // "."이나 ".."만으로 된 구간은 URL을 만들 때 경로 이동으로 바뀐다(octo/.. → /repos/). hello.js, .github처럼
    // 점이 들어간 이름은 정상이라 구간 전체가 점뿐일 때만 막는다.
    private val DOTS_ONLY = setOf(".", "..")

    fun isPlausible(owner: String, name: String): Boolean =
        owner.length in 1..MAX_OWNER_LENGTH && name.length in 1..MAX_NAME_LENGTH &&
            owner !in DOTS_ONLY && name !in DOTS_ONLY
}
