package io.github.hiyuuna.trendtaker.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.CliktError
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.main
import com.github.ajalt.clikt.core.subcommands
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.arguments.multiple
import com.github.ajalt.clikt.parameters.arguments.optional
import com.github.ajalt.clikt.parameters.options.default
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.int
import com.github.ajalt.mordant.terminal.Terminal
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking

private const val HOME_TOP = 5

/** 모든 명령이 같이 쓰는 서버 옵션. 기본은 실제 사이트이고, 로컬 개발 때만 바꾼다. */
private fun CliktCommand.serverOption() =
    option("--server", envvar = "TRENDTAKER_SERVER", help = "trendtaker 서버 주소 (기본: $SITE_URL)")
        .default(SITE_URL)

class Trendtaker : CliktCommand(name = "trendtaker") {

    override val invokeWithoutSubcommand = true

    override fun help(context: Context) = "GitHub 트렌드를 터미널에서 본다. 명령 없이 실행하면 오늘의 리포와 순위 상위 ${HOME_TOP}개를 보여 준다."

    private val server by serverOption()

    override fun run() {
        if (currentContext.invokedSubcommand != null) return
        showHome(server)
    }

    private fun showHome(server: String) {
        // 오늘의 리포와 순위를 동시에 물어봐서, 한쪽을 기다리는 동안 다른 쪽도 받는다.
        val client = TrendClient(server)
        val (pick, trend) = runBlocking {
            coroutineScope {
                val pick = async { runCatching { client.picks(1).firstOrNull() } }
                val trend = async { runCatching { client.trending(HOME_TOP) } }
                pick.await() to trend.await()
            }
        }
        if (pick.isFailure && trend.isFailure) {
            throw CliktError("서버에 연결하지 못했습니다: $server (${trend.exceptionOrNull()?.message})")
        }

        val terminal = Terminal()
        val width = terminal.size.width
        pick.onSuccess {
            if (it != null) {
                terminal.println(pickCard(it, width))
                terminal.println()
            }
        }.onFailure { terminal.println(dimColor("오늘의 리포를 가져오지 못했습니다 (${it.message})")) }
        trend.onSuccess {
            if (it.items.isNotEmpty()) {
                terminal.println(dimColor("오늘 순위 상위 ${it.items.size}개 · ${it.from} → ${it.to}"))
                terminal.println(trendTable(it.items, width))
            }
        }.onFailure { terminal.println(dimColor("순위를 가져오지 못했습니다 (${it.message})")) }
        terminal.println(dimColor("더 보기: trendtaker trending · trendtaker search <검색어> · trendtaker open"))
    }
}

class Trending : CliktCommand(name = "trending") {

    override fun help(context: Context) = "별이 많이 늘어난 순서로 리포 순위를 보여 준다."

    private val limit by option("--limit", help = "보여줄 리포 수").int().default(20)

    private val date by option("--date", help = "조회할 날짜 (예: 2026-11-30)")

    private val server by serverOption()

    override fun run() {
        val response = try {
            runBlocking { TrendClient(server).trending(limit, date) }
        } catch (e: Exception) {
            throw CliktError("서버에서 순위를 가져오지 못했습니다: $server (${e.message})")
        }

        val terminal = Terminal()
        if (response.items.isEmpty()) {
            terminal.println(dimColor("아직 비교할 수집 기록이 없습니다."))
            return
        }
        terminal.println(dimColor("${response.from} → ${response.to}"))
        terminal.println(trendTable(response.items, terminal.size.width))
    }
}

class Search : CliktCommand(name = "search") {

    override fun help(context: Context) = "키워드로 리포를 찾는다."

    private val words by argument("검색어", help = "찾을 키워드 (예: ai agent)").multiple(required = true)

    private val limit by option("--limit", help = "보여줄 리포 수").int().default(10)

    private val language by option("--language", help = "언어로 거르기 (예: python)")

    private val server by serverOption()

    override fun run() {
        val query = words.joinToString(" ")
        val response = try {
            runBlocking { TrendClient(server).search(query, limit, language) }
        } catch (e: Exception) {
            throw CliktError("서버에서 검색 결과를 가져오지 못했습니다: $server (${e.message})")
        }

        val terminal = Terminal()
        if (response.items.isEmpty()) {
            terminal.println(dimColor("\"$query\" 검색 결과가 없습니다."))
            return
        }
        terminal.println(dimColor("\"$query\" 검색 결과 ${response.items.size}개"))
        terminal.println(searchTable(response.items, terminal.size.width))
    }
}

class Today : CliktCommand(name = "today") {

    override fun help(context: Context) = "오늘의 리포를 카드로 보여 준다."

    private val server by serverOption()

    override fun run() {
        val picks = try {
            runBlocking { TrendClient(server).picks(1) }
        } catch (e: Exception) {
            throw CliktError("서버에서 오늘의 리포를 가져오지 못했습니다: $server (${e.message})")
        }

        val terminal = Terminal()
        val today = picks.firstOrNull()
        if (today == null) {
            terminal.println(dimColor("아직 고른 리포가 없습니다."))
            return
        }
        terminal.println(pickCard(today, terminal.size.width))
    }
}

class Open : CliktCommand(name = "open") {

    override fun help(context: Context) = "브라우저로 trendtaker.dev를 연다. 리포를 주면 그 리포의 GitHub 페이지를 연다."

    private val repo by argument("리포", help = "열 리포 (예: owner/name)").optional()

    override fun run() {
        val url = openTarget(repo)
            ?: throw CliktError("리포 이름은 owner/name 형식이어야 합니다: $repo")
        val terminal = Terminal()
        if (openInBrowser(url)) {
            terminal.println(dimColor("브라우저로 열었습니다: $url"))
        } else {
            terminal.println("브라우저를 열지 못했습니다. 이 주소로 접속해 주세요: $url")
        }
    }
}

fun main(args: Array<String>) = Trendtaker().subcommands(Trending(), Search(), Today(), Open()).main(args)
