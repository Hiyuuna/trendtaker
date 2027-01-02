package io.github.hiyuuna.trendtaker.presence

import com.github.benmanes.caffeine.cache.Cache
import com.github.benmanes.caffeine.cache.Caffeine
import com.github.benmanes.caffeine.cache.Ticker
import java.time.Clock
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.concurrent.ConcurrentHashMap

data class DayCount(val day: LocalDate, val visitors: Int, val peakOnline: Int)

/**
 * 탭마다 브라우저가 만든 무작위 번호로 지금 보고 있는 탭 수를 센다. 번호는 메모리에만 두고 저장하지 않는다.
 * IP, 쿠키, 로그인 정보는 쓰지 않는다. 사람이 아니라 탭을 세므로 한 사람이 탭 두 개를 열면 둘로 센다.
 */
class PresenceTracker(
    private val clock: Clock = Clock.systemUTC(),
    online: Duration = Duration.ofMinutes(2),
    // 번호는 누구나 지어낼 수 있다. 하루 치를 모두 기억하므로, 여러 곳에서 계속 지어 보내도 힙이 차지 않을 만큼만 담는다.
    private val maxDailyIds: Int = 50_000,
    private val maxOnline: Long = 10_000,
    ticker: Ticker = Ticker.systemTicker(),
) {
    // 마지막 신호가 online보다 오래되면 저절로 빠진다.
    private val active: Cache<String, Boolean> = Caffeine.newBuilder()
        .expireAfterWrite(online)
        .maximumSize(maxOnline)
        .ticker(ticker)
        .build()

    // 회원은 탭이 아니라 계정 단위로 센다. 계정 번호도 메모리에만 있고 2분 뒤 사라진다.
    private val members: Cache<Long, Boolean> = Caffeine.newBuilder()
        .expireAfterWrite(online)
        .maximumSize(maxOnline)
        .ticker(ticker)
        .build()

    private var day: LocalDate = today()
    private var todayIds: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private var peak = 0

    /** 신호 하나를 받고 지금 보고 있는 탭 수를 돌려준다. 날이 바뀌었으면 어제 숫자를 돌려준다(저장용). */
    @Synchronized
    fun beat(id: String, memberId: Long? = null): Pair<Int, DayCount?> {
        val finished = rollOver()
        active.put(id, true)
        memberId?.let { members.put(it, true) }
        if (todayIds.size < maxDailyIds) todayIds += id
        val now = onlineNow()
        if (now > peak) peak = now
        return now to finished
    }

    @Synchronized
    fun onlineNow(): Int {
        active.cleanUp()
        return active.estimatedSize().toInt()
    }

    @Synchronized
    fun membersNow(): Int {
        members.cleanUp()
        return members.estimatedSize().toInt()
    }

    /** 저장할 오늘 숫자. 날이 바뀌었으면 끝난 어제 숫자도 같이 준다. */
    @Synchronized
    fun snapshot(): List<DayCount> {
        val finished = rollOver()
        return listOfNotNull(finished, DayCount(day, todayIds.size, peak))
    }

    private fun rollOver(): DayCount? {
        val now = today()
        if (now == day) return null
        val finished = DayCount(day, todayIds.size, peak)
        day = now
        todayIds = ConcurrentHashMap.newKeySet()
        peak = 0
        return finished
    }

    private fun today(): LocalDate = LocalDate.now(clock.withZone(ZoneOffset.UTC))

    companion object {
        private val ID = Regex("^[A-Za-z0-9_-]{16,64}$")

        fun isValidId(id: String): Boolean = ID.matches(id)
    }
}
