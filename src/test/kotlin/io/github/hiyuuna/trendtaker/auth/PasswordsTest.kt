package io.github.hiyuuna.trendtaker.auth

import org.junit.jupiter.api.Test
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PasswordsTest {

    private val passwords = Passwords()

    @Test
    fun hashesAreNotComputedAllAtOnce() {
        val running = AtomicInteger()
        val most = AtomicInteger()
        val pool = Executors.newFixedThreadPool(12)
        try {
            val jobs = List(12) {
                Callable {
                    passwords.limited {
                        most.accumulateAndGet(running.incrementAndGet(), ::maxOf)
                        Thread.sleep(20)
                        running.decrementAndGet()
                    }
                }
            }
            pool.invokeAll(jobs).forEach { it.get() }
        } finally {
            pool.shutdownNow()
        }

        assertEquals(Passwords.MAX_CONCURRENT, most.get())
    }

    @Test
    fun slotIsReturnedWhenTheWorkFails() {
        repeat(Passwords.MAX_CONCURRENT + 1) {
            assertFailsWith<IllegalStateException> { passwords.limited { error("broken") } }
        }
    }

    @Test
    fun onlyTheRightPasswordMatches() {
        val hash = passwords.hash("correct horse battery")

        assertTrue(passwords.matches("correct horse battery", hash))
        assertFalse(passwords.matches("wrong", hash))
        assertFalse(passwords.matches("correct horse battery", null))
    }
}
