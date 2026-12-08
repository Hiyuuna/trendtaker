package io.github.hiyuuna.trendtaker.repo

/** GitHub에서 나올 수 없는 길이의 owner/name은 DB에 묻기 전에 걸러 낸다. */
object RepoName {
    const val MAX_OWNER_LENGTH = 39
    const val MAX_NAME_LENGTH = 100

    fun isPlausible(owner: String, name: String): Boolean =
        owner.length in 1..MAX_OWNER_LENGTH && name.length in 1..MAX_NAME_LENGTH
}
