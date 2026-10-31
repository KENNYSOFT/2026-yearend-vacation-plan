package kr.kennysoft.tripplan.plan

import org.springframework.dao.DuplicateKeyException
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset

/**
 * 계획 문서를 담는 `plan` 테이블. 단일 사용자라 행은 하나뿐이다.
 *
 * 저장 시각은 DB 가 `UTC_TIMESTAMP(6)` 로 채우고 UTC 로 읽는다. 앱과 DB 의 시간대 설정이
 * 달라도 값이 흔들리지 않는다.
 */
@Repository
class PlanRepository(
    private val jdbcClient: JdbcClient,
) {

    fun find(): PlanRow? = jdbcClient
        .sql("SELECT data, revision, updated_at FROM plan WHERE id = :id")
        .param("id", PLAN_ID)
        .query { rs, _ ->
            PlanRow(
                data = rs.getString("data"),
                revision = rs.getLong("revision"),
                updatedAt = rs.getObject("updated_at", LocalDateTime::class.java).toInstant(ZoneOffset.UTC),
            )
        }
        .optional()
        .orElse(null)

    /** 처음 저장할 때 행을 만든다. 그 사이 다른 기기가 먼저 만들었으면 false 를 돌려준다. */
    fun insert(data: String): Boolean = try {
        jdbcClient
            .sql("INSERT INTO plan (id, data, revision, updated_at) VALUES (:id, :data, 1, UTC_TIMESTAMP(6))")
            .param("id", PLAN_ID)
            .param("data", data)
            .update() == 1
    } catch (e: DuplicateKeyException) {
        false
    }

    /** 기대한 버전일 때만 덮어쓰고 버전을 1 올린다. 그 사이 다른 기기가 저장했으면 false 를 돌려준다. */
    fun update(data: String, expectedRevision: Long): Boolean = jdbcClient
        .sql(
            """
            UPDATE plan
            SET data = :data, revision = revision + 1, updated_at = UTC_TIMESTAMP(6)
            WHERE id = :id AND revision = :revision
            """.trimIndent(),
        )
        .param("id", PLAN_ID)
        .param("data", data)
        .param("revision", expectedRevision)
        .update() == 1

    private companion object {
        const val PLAN_ID = 1
    }
}

data class PlanRow(
    val data: String,
    val revision: Long,
    val updatedAt: Instant,
)
