package io.github.hiyuuna.trendtaker.auth

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.jdbc.core.JdbcTemplate
import java.time.Instant
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** 같은 계정으로 동시에 저장하는 경우. 스레드마다 트랜잭션이 따로라 테스트 계정을 실제로 만들고 끝나면 지운다. */
@SpringBootTest
class SavedRepoConcurrencyTest {

    @Autowired
    lateinit var store: AuthStore

    @Autowired
    lateinit var jdbc: JdbcTemplate

    private val name = "saved-race-test"
    private val now = Instant.parse("2099-03-01T00:00:00Z")

    @AfterEach
    fun removeTestAccount() {
        jdbc.update("DELETE FROM users WHERE username = ?", name)
    }

    private fun account(): Long {
        removeTestAccount()
        return store.createAccount(name, "not-a-real-hash", now)!!
    }

    private fun <T> together(tasks: List<() -> T>): List<T> {
        val pool = Executors.newFixedThreadPool(tasks.size)
        return try {
            pool.invokeAll(tasks.map { Callable { it() } }).map { it.get() }
        } finally {
            pool.shutdownNow()
        }
    }

    @Test
    fun replacingTheListFromSeveralDevicesAtOnceDoesNotFail() {
        val id = account()
        val names = (1..50).map { "octo/repo-$it" }

        together(List(6) { { store.replaceSavedRepos(id, names, now) } })

        assertEquals(names.toSet(), store.savedRepos(id).toSet())
    }

    @Test
    fun addingAtOnceDoesNotGoOverTheLimit() {
        val id = account()

        val added = together((1..8).map { n -> { store.addSavedRepo(id, "octo/extra-$n", max = 3, now = now) } })

        assertEquals(3, added.count { it })
        assertEquals(3, store.savedRepos(id).size)
        assertTrue(store.addSavedRepo(id, store.savedRepos(id).first(), max = 3, now = now))
    }
}
