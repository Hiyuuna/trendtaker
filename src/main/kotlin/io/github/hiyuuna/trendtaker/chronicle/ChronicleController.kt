package io.github.hiyuuna.trendtaker.chronicle

import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RestController
import java.time.YearMonth
import java.time.format.DateTimeParseException

@RestController
class ChronicleController(private val chronicleService: ChronicleService) {

    /** 기록이 있는 달 목록(예: 2026-12), 최근 달부터. */
    @GetMapping("/chronicle")
    fun index(): ChronicleIndex = ChronicleIndex(chronicleService.months())

    /** 도감. 일간 순위 상위에 한 번이라도 든 리포 전체, 처음 등장한 순서. */
    @GetMapping("/chronicle/dex")
    fun dex(): ChronicleDex = chronicleService.dex()

    /** 가장 최근 날이 평소보다 화제가 많았는지. */
    @GetMapping("/chronicle/heat")
    fun heat(): DayHeatResponse = DayHeatResponse(chronicleService.heat())

    /** 한 달의 장. 달 형식이 틀리면 400, 기록이 없는 달이면 404. */
    @GetMapping("/chronicle/{month}")
    fun chapter(@PathVariable month: String): ResponseEntity<ChronicleChapter> {
        val parsed = try {
            YearMonth.parse(month)
        } catch (e: DateTimeParseException) {
            return ResponseEntity.badRequest().build()
        }
        val chapter = chronicleService.chapter(parsed) ?: return ResponseEntity.notFound().build()
        return ResponseEntity.ok(chapter)
    }
}
