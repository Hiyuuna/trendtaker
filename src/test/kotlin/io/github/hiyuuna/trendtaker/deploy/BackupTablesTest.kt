package io.github.hiyuuna.trendtaker.deploy

import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.jdbc.core.JdbcTemplate
import java.io.File
import kotlin.test.assertEquals

/** 테이블을 새로 만들고 deploy/tables.sh에 적지 않으면 백업 검증에서 조용히 빠진다. 그때 이 테스트가 실패한다. */
@SpringBootTest
class BackupTablesTest {

    @Autowired
    lateinit var jdbc: JdbcTemplate

    @Test
    fun everyTableIsListedForTheBackupCheck() {
        val arrays = Regex("""^([A-Z_]+)=\(([a-z_ ]+)\)$""", RegexOption.MULTILINE)
            .findAll(File("deploy/tables.sh").readText())
            .associate { it.groupValues[1] to it.groupValues[2].split(" ") }
        val listed = listOf("TABLES", "AUTH_TABLES", "METRICS_TABLES", "DERIVED_TABLES").flatMap { arrays.getValue(it) }

        val actual = jdbc.queryForList(
            "SELECT table_name FROM information_schema.tables WHERE table_schema = DATABASE() AND table_type = 'BASE TABLE'",
            String::class.java,
        ).filterNotNull() - "flyway_schema_history"

        assertEquals(actual.sorted(), listed.sorted())
    }
}
