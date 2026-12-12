package io.github.hiyuuna.trendtaker.repo

import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.time.LocalDate

interface RepoSnapshotRepository : JpaRepository<RepoSnapshot, Long> {
    fun findByRepoIdAndCapturedOn(repoId: Long, capturedOn: LocalDate): RepoSnapshot?

    fun findTopByRepoIdAndCapturedOnLessThanEqualOrderByCapturedOnDesc(repoId: Long, capturedOn: LocalDate): RepoSnapshot?

    fun findByCapturedOn(capturedOn: LocalDate): List<RepoSnapshot>

    @Query("select s.repoId from RepoSnapshot s where s.capturedOn = :day")
    fun findRepoIdsCapturedOn(@Param("day") day: LocalDate): List<Long>

    fun findByRepoIdOrderByCapturedOnAsc(repoId: Long): List<RepoSnapshot>

    @Query(
        """
        select new io.github.hiyuuna.trendtaker.repo.StarPoint(s.repoId, s.capturedOn, s.stars)
        from RepoSnapshot s
        where s.repoId in :repoIds and s.capturedOn between :start and :end
        """,
    )
    fun findStarPoints(
        @Param("repoIds") repoIds: Collection<Long>,
        @Param("start") start: LocalDate,
        @Param("end") end: LocalDate,
    ): List<StarPoint>

    @Query("select max(s.capturedOn) from RepoSnapshot s")
    fun findLatestCapturedOn(): LocalDate?

    // (captured_on, repo_id) 인덱스로 날짜 범위만 읽어서 센다.
    @Query(
        """
        select new io.github.hiyuuna.trendtaker.repo.DayCount(s.capturedOn, count(s))
        from RepoSnapshot s
        where s.capturedOn >= :since
        group by s.capturedOn
        order by s.capturedOn
        """,
    )
    fun countPerDaySince(@Param("since") since: LocalDate): List<DayCount>

    @Query("select min(s.capturedOn) from RepoSnapshot s")
    fun findEarliestCapturedOn(): LocalDate?

    @Query("select max(s.capturedOn) from RepoSnapshot s where s.capturedOn < :day")
    fun findLatestCapturedOnBefore(@Param("day") day: LocalDate): LocalDate?

    @Query("select max(s.capturedOn) from RepoSnapshot s where s.capturedOn <= :day")
    fun findLatestCapturedOnAtOrBefore(@Param("day") day: LocalDate): LocalDate?

    @Query(
        """
        select s from RepoSnapshot s
        where s.repoId in :repoIds
          and s.capturedOn = (
            select max(s2.capturedOn) from RepoSnapshot s2
            where s2.repoId = s.repoId and s2.capturedOn <= :day
          )
        """,
    )
    fun findLatestPerRepoAtOrBefore(
        @Param("repoIds") repoIds: Collection<Long>,
        @Param("day") day: LocalDate,
    ): List<RepoSnapshot>
}
