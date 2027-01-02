package io.github.hiyuuna.trendtaker.repo

import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDate

interface RepoSnapshotRepository : JpaRepository<RepoSnapshot, Long> {
    /**
     * [start, end) 구간에서 리포마다 가장 늦은 스냅샷 하나만 남기고 나머지를 지운다. 지운 행 수를 돌려준다.
     * 오래된 날짜를 주 단위로 줄일 때 한 주씩 부른다(SnapshotThinner).
     */
    @Modifying
    @Transactional
    @Query(
        nativeQuery = true,
        value = """
        DELETE s FROM repo_snapshots s
        JOIN (
          SELECT repo_id, MAX(captured_on) AS keep_on
          FROM repo_snapshots
          WHERE captured_on >= :start AND captured_on < :end
          GROUP BY repo_id
        ) k ON s.repo_id = k.repo_id
        WHERE s.captured_on >= :start AND s.captured_on < :end AND s.captured_on < k.keep_on
        """,
    )
    fun thinRange(@Param("start") start: LocalDate, @Param("end") end: LocalDate): Int

    fun findByRepoIdAndCapturedOn(repoId: Long, capturedOn: LocalDate): RepoSnapshot?

    fun findTopByRepoIdAndCapturedOnLessThanEqualOrderByCapturedOnDesc(repoId: Long, capturedOn: LocalDate): RepoSnapshot?

    fun findByCapturedOn(capturedOn: LocalDate): List<RepoSnapshot>

    @Query("select s.repoId from RepoSnapshot s where s.capturedOn = :day")
    fun findRepoIdsCapturedOn(@Param("day") day: LocalDate): List<Long>

    // 하루 치 별 수만 쓸 때는 포크, 이슈 수까지 든 엔티티 수천 개를 만들지 않는다.
    @Query(
        """
        select new io.github.hiyuuna.trendtaker.repo.StarPoint(s.repoId, s.capturedOn, s.stars)
        from RepoSnapshot s
        where s.capturedOn = :day
        """,
    )
    fun findStarsCapturedOn(@Param("day") day: LocalDate): List<StarPoint>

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

    // 리포마다 하위 쿼리를 돌리던 것을, 리포별 최신 날짜를 한 번에 묶어 구한 뒤 붙이는 방식으로 바꿨다.
    @Query(
        nativeQuery = true,
        value = """
        SELECT s.* FROM repo_snapshots s
        JOIN (
          SELECT repo_id, MAX(captured_on) AS day
          FROM repo_snapshots
          WHERE repo_id IN (:repoIds) AND captured_on <= :day
          GROUP BY repo_id
        ) m ON s.repo_id = m.repo_id AND s.captured_on = m.day
        """,
    )
    fun findLatestPerRepoAtOrBefore(
        @Param("repoIds") repoIds: Collection<Long>,
        @Param("day") day: LocalDate,
    ): List<RepoSnapshot>

    /**
     * 리포마다 마지막으로 찍힌 별 수. 한 줄은 [repo_id, stars]이다.
     * 스냅샷을 통째로 읽지 않고 두 칸만 읽는다. 그날 찍히지 않은 리포 수천 개를 한꺼번에 물어도 메모리를 적게 쓴다.
     */
    @Query(
        nativeQuery = true,
        value = """
        SELECT s.repo_id, s.stars FROM repo_snapshots s
        JOIN (
          SELECT repo_id, MAX(captured_on) AS day
          FROM repo_snapshots
          WHERE repo_id IN (:repoIds)
          GROUP BY repo_id
        ) m ON s.repo_id = m.repo_id AND s.captured_on = m.day
        """,
    )
    fun findLastStars(@Param("repoIds") repoIds: Collection<Long>): List<Array<Any>>

    /**
     * 리포마다 after와 before 사이(양 끝은 빼고)에 처음 찍힌 스냅샷.
     * 순위 구간 안에서 처음 수집한 리포의 "처음 본 날 값"을 찾을 때 쓴다.
     */
    @Query(
        nativeQuery = true,
        value = """
        SELECT s.* FROM repo_snapshots s
        JOIN (
          SELECT repo_id, MIN(captured_on) AS day
          FROM repo_snapshots
          WHERE repo_id IN (:repoIds) AND captured_on > :after AND captured_on < :before
          GROUP BY repo_id
        ) m ON s.repo_id = m.repo_id AND s.captured_on = m.day
        """,
    )
    fun findEarliestPerRepoBetween(
        @Param("repoIds") repoIds: Collection<Long>,
        @Param("after") after: LocalDate,
        @Param("before") before: LocalDate,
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
