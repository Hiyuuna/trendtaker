package io.github.hiyuuna.trendtaker.repo

import org.junit.jupiter.api.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RepoNameTest {

    @Test
    fun `점이 들어간 정상 이름은 받는다`() {
        assertTrue(RepoName.isPlausible("acme", "hello.js"))
        assertTrue(RepoName.isPlausible("acme", ".github"))
        assertTrue(RepoName.isPlausible("acme", "logo.svg"))
        assertTrue(RepoName.isPlausible("acme", "..."))
    }

    @Test
    fun `점만 있는 구간은 경로 이동이 되므로 거절한다`() {
        assertFalse(RepoName.isPlausible("octo", ".."))
        assertFalse(RepoName.isPlausible("octo", "."))
        assertFalse(RepoName.isPlausible("..", "repo"))
    }

    @Test
    fun `GitHub에서 나올 수 없는 길이는 거절한다`() {
        assertFalse(RepoName.isPlausible("", "repo"))
        assertFalse(RepoName.isPlausible("a".repeat(40), "repo"))
        assertFalse(RepoName.isPlausible("acme", "a".repeat(101)))
        assertTrue(RepoName.isPlausible("a".repeat(39), "a".repeat(100)))
    }
}
