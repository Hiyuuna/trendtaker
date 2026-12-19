package io.github.hiyuuna.trendtaker.trend

import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionTemplate
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertNull

@SpringBootTest
@Transactional
class RankingStoreTest {

    @Autowired
    lateinit var jdbc: JdbcTemplate

    @Autowired
    lateinit var tx: TransactionTemplate

    private val to = LocalDate.of(2001, 2, 2)
    private val from = LocalDate.of(2001, 2, 1)

    private fun store(enabled: Boolean = true) = RankingStore(jdbc, tx, enabled)

    @Test
    fun savedCandidatesAreReadBack() {
        val gains = listOf(Gain(1, 100, 10, 2, 1, 5, 1), Gain(2, 50, 3, 0, 0, null, null))
        store().save(to, from, gains)

        assertEquals(gains.toSet(), store().load(to, from)?.toSet())
    }

    @Test
    fun nothingSavedMeansCompute() {
        assertNull(store().load(to, from))
    }

    @Test
    fun savingAgainReplacesTheOldRows() {
        store().save(to, from, listOf(Gain(1, 100, 10, 0, 0)))
        store().save(to, from, listOf(Gain(2, 70, 7, 0, 0)))

        assertEquals(listOf(Gain(2, 70, 7, 0, 0)), store().load(to, from))
    }

    @Test
    fun forgettingADayDropsItsCandidates() {
        store().save(to, from, listOf(Gain(1, 100, 10, 0, 0)))
        store().forgetDay(to)

        assertNull(store().load(to, from))
    }

    @Test
    fun disabledStoreNeverSavesOrReads() {
        store(enabled = false).save(to, from, listOf(Gain(1, 100, 10, 0, 0)))

        assertNull(store().load(to, from))
        assertNull(store(enabled = false).load(to, from))
    }
}
