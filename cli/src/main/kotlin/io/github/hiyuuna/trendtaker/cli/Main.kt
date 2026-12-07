package io.github.hiyuuna.trendtaker.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.CliktError
import com.github.ajalt.clikt.core.main
import com.github.ajalt.clikt.core.subcommands
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.arguments.multiple
import com.github.ajalt.clikt.parameters.options.default
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.int
import com.github.ajalt.mordant.terminal.Terminal
import kotlinx.coroutines.runBlocking

class Trendtaker : CliktCommand(name = "trendtaker") {
    override fun run() = Unit
}

class Trending : CliktCommand(name = "trending") {

    private val limit by option("--limit", help = "보여줄 리포 수").int().default(20)

    private val date by option("--date", help = "조회할 날짜 (예: 2026-11-30)")

    private val server by option("--server", envvar = "TRENDTAKER_SERVER", help = "trendtaker 서버 주소")
        .default("http://localhost:8080")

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

    private val words by argument("검색어", help = "찾을 키워드 (예: ai agent)").multiple(required = true)

    private val limit by option("--limit", help = "보여줄 리포 수").int().default(10)

    private val language by option("--language", help = "언어로 거르기 (예: python)")

    private val server by option("--server", envvar = "TRENDTAKER_SERVER", help = "trendtaker 서버 주소")
        .default("http://localhost:8080")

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

    private val server by option("--server", envvar = "TRENDTAKER_SERVER", help = "trendtaker 서버 주소")
        .default("http://localhost:8080")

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

fun main(args: Array<String>) = Trendtaker().subcommands(Trending(), Search(), Today()).main(args)
