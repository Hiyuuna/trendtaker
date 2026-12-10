package io.github.hiyuuna.trendtaker.pick

import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import java.time.LocalDate

interface DailyPickRepository : JpaRepository<DailyPick, Long> {
    fun existsByPickedOn(pickedOn: LocalDate): Boolean

    @Query("select p.repoId from DailyPick p")
    fun findAllRepoIds(): List<Long>

    fun findAllByPickedOnOrderBySlot(pickedOn: LocalDate): List<DailyPick>

    fun findAllByOrderByPickedOnDescSlotDesc(pageable: Pageable): List<DailyPick>
}
