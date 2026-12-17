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
    /**
     * since 이후 날마다 별 증가 순위 maxRank 안에 든 기록. 하루에 최대 maxRank줄만 돌려줘서 스냅샷 전체를 읽지 않는다.
     * 직전 스냅샷이 며칠 전이면 증가를 그 일수로 나눈 하루 평균으로 순위를 매긴다. 동점은 같은 순위다.
     * 한 줄은 [repo_id, prev_on, captured_on, rnk]이다. 날짜 타입이 드라이버마다 달라서 StreakService가 바꾼다.
     */
    @Query(
        nativeQuery = true,
        value = """
        WITH d AS (
          SELECT repo_id, captured_on,
                 stars - LAG(stars) OVER w AS gained,
                 LAG(captured_on) OVER w AS prev_on
          FROM repo_snapshots
          WHERE captured_on >= :since
          WINDOW w AS (PARTITION BY repo_id ORDER BY captured_on)
        ), r AS (
          SELECT repo_id, captured_on, prev_on,
                 gained / DATEDIFF(captured_on, prev_on) AS daily,
                 RANK() OVER (PARTITION BY captured_on ORDER BY gained / DATEDIFF(captured_on, prev_on) DESC) AS rnk
          FROM d
          WHERE gained IS NOT NULL
        )
        SELECT repo_id, prev_on, captured_on, rnk
        FROM r
        WHERE rnk <= :maxRank AND daily >= :minDaily
        """,
    )
    fun findStreakHits(
        @Param("since") since: LocalDate,
        @Param("maxRank") maxRank: Int,
        @Param("minDaily") minDaily: Double,
    ): List<Array<Any>>
}
