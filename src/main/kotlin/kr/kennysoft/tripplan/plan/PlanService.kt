package kr.kennysoft.tripplan.plan

import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import tools.jackson.databind.JsonNode
import tools.jackson.databind.ObjectMapper
import java.time.Instant

@Service
class PlanService(
    private val repository: PlanRepository,
    private val objectMapper: ObjectMapper,
) {

    @Transactional(readOnly = true)
    fun get(): PlanSnapshot = snapshot()

    /**
     * 화면이 마지막으로 받은 버전 위에서만 저장한다.
     *
     * 그 사이 다른 기기가 먼저 저장했으면 덮어쓰지 않고 서버의 현재 내용을 돌려준다. 어느 쪽을
     * 남길지는 화면에서 사용자가 고른다.
     */
    @Transactional
    fun save(expectedRevision: Long, data: JsonNode): SaveResult {
        val json = objectMapper.writeValueAsString(data)
        if (json.length > MAX_PLAN_LENGTH) return SaveResult.TooLarge

        val saved = if (expectedRevision == 0L) repository.insert(json) else repository.update(json, expectedRevision)
        return if (saved) SaveResult.Saved(snapshot()) else SaveResult.Conflict(snapshot())
    }

    private fun snapshot(): PlanSnapshot = repository.find()
        ?.let { PlanSnapshot(revision = it.revision, updatedAt = it.updatedAt, data = objectMapper.readTree(it.data)) }
        ?: PlanSnapshot(revision = 0, updatedAt = null, data = null)

    private companion object {
        /** 계획 하나의 크기 상한. 지금 쓰는 계획은 수십 KB 다. */
        const val MAX_PLAN_LENGTH = 1_000_000
    }
}

/** 서버에 저장된 계획. 아직 저장한 적이 없으면 [revision] 이 0 이고 [data] 가 비어 있다. */
data class PlanSnapshot(
    val revision: Long,
    val updatedAt: Instant?,
    val data: JsonNode?,
)

sealed interface SaveResult {

    data class Saved(val plan: PlanSnapshot) : SaveResult

    /** 다른 기기가 먼저 저장했다. [current] 는 서버의 지금 내용이다. */
    data class Conflict(val current: PlanSnapshot) : SaveResult

    data object TooLarge : SaveResult
}
