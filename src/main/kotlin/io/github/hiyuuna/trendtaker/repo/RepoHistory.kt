package io.github.hiyuuna.trendtaker.repo

import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.server.ResponseStatusException
import java.time.LocalDate

data class RepoHistoryResponse(
    val fullName: String,
    val htmlUrl: String,
    val description: String?,
    val language: String?,
    val points: List<HistoryPoint>,
)

data class HistoryPoint(val date: LocalDate, val stars: Int, val forks: Int)

@Service
class RepoHistoryService(
    private val repoRepository: RepoRepository,
    private val snapshotRepository: RepoSnapshotRepository,
) {

    fun history(fullName: String): RepoHistoryResponse? {
        val repo = repoRepository.findFirstByFullNameIgnoreCaseOrderByUpdatedAtDesc(fullName) ?: return null
        val points = snapshotRepository.findByRepoIdOrderByCapturedOnAsc(repo.id)
            .map { HistoryPoint(it.capturedOn, it.stars, it.forks) }
        return RepoHistoryResponse(repo.fullName, repo.htmlUrl, repo.description, repo.language, points)
    }
}

@RestController
class RepoHistoryController(private val repoHistoryService: RepoHistoryService) {

    @GetMapping("/repos/{owner}/{name}/history")
    fun history(@PathVariable owner: String, @PathVariable name: String): RepoHistoryResponse {
        if (!RepoName.isPlausible(owner, name)) throw ResponseStatusException(HttpStatus.NOT_FOUND, "repository not tracked")
        return repoHistoryService.history("$owner/$name")
            ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "repository not tracked")
    }
}
