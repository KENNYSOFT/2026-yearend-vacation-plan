package kr.kennysoft.tripplan.plan

import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RestController
import tools.jackson.databind.JsonNode

/**
 * 화면이 계산에 쓰는 계획 전체를 문서 하나로 주고받는다. 서버는 내용을 해석하지 않는다.
 */
@RestController
class PlanController(
    private val planService: PlanService,
) {

    @GetMapping("/api/plan")
    fun get(): PlanSnapshot = planService.get()

    /** 다른 기기가 먼저 저장했으면 409 와 함께 서버의 현재 내용을 돌려준다. */
    @PutMapping("/api/plan")
    fun save(@RequestBody request: PlanSaveRequest): ResponseEntity<PlanSnapshot> {
        if (request.revision < 0 || !request.data.isObject) return ResponseEntity.badRequest().build()

        return when (val result = planService.save(request.revision, request.data)) {
            is SaveResult.Saved -> ResponseEntity.ok(result.plan)
            is SaveResult.Conflict -> ResponseEntity.status(HttpStatus.CONFLICT).body(result.current)
            SaveResult.TooLarge -> ResponseEntity.status(HttpStatus.CONTENT_TOO_LARGE).build()
        }
    }
}

/** 저장 요청. [revision] 은 화면이 마지막으로 받은 서버 버전이고, 처음 저장할 때는 0 이다. */
data class PlanSaveRequest(
    val revision: Long,
    val data: JsonNode,
)
