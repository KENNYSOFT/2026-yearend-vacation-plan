package kr.kennysoft.tripplan.plan

import io.kotest.core.extensions.ApplyExtension
import io.kotest.core.spec.style.FreeSpec
import io.kotest.extensions.spring.SpringExtension
import kr.kennysoft.tripplan.TEST_PASSWORD_HASH
import kr.kennysoft.tripplan.TEST_REMEMBER_ME_KEY
import kr.kennysoft.tripplan.TEST_USERNAME
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.http.MediaType
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.put
import org.springframework.transaction.annotation.Transactional

/**
 * 계획 API 왕복 검증. MySQL 이 필요하므로 CI 에서 돌아간다.
 *
 * 테스트가 만든 행이 남지 않도록 트랜잭션을 롤백한다. [SpringExtension] 이 테스트마다 Spring 의
 * beforeTestMethod/afterTestMethod 를 불러 주므로 클래스에 단 `@Transactional` 이 그대로 걸린다.
 * 그 탐색이 이 클래스를 상속한 가짜 메서드로 이뤄지므로 클래스가 open 이어야 하는데,
 * `@SpringBootTest` 가 붙어 있어 kotlin-spring 플러그인이 열어 준다.
 *
 * 로그인은 요청마다 `user()` 로 붙인다. kotest 의 테스트는 메서드가 아니라서 메서드에 다는
 * `@WithMockUser` 가 걸리지 않는다.
 */
@SpringBootTest(properties = [TEST_USERNAME, TEST_PASSWORD_HASH, TEST_REMEMBER_ME_KEY])
@AutoConfigureMockMvc
@Transactional
@ApplyExtension(SpringExtension::class)
class PlanApiTests(mockMvc: MockMvc) : FreeSpec({

    val loggedIn = user("tester")

    fun save(revision: Long, data: String) = mockMvc.put("/api/plan") {
        contentType = MediaType.APPLICATION_JSON
        content = """{"revision":$revision,"data":$data}"""
        with(loggedIn)
        with(csrf())
    }

    "로그인하지 않아도 계획을 읽을 수 있다" {
        mockMvc.get("/api/plan").andExpect {
            status { isOk() }
            jsonPath("$.revision") { value(0) }
        }
    }

    "로그인하지 않으면 저장하지 않고 401 이다" {
        // API 요청은 로그인 화면 HTML 대신 상태 코드로 답해야 화면이 처리할 수 있다
        mockMvc.put("/api/plan") {
            contentType = MediaType.APPLICATION_JSON
            content = """{"revision":0,"data":{"step":1}}"""
            with(csrf())
        }.andExpect { status { isUnauthorized() } }

        mockMvc.get("/api/plan").andExpect { jsonPath("$.revision") { value(0) } }
    }

    "로그인한 상태에서" - {
        "저장한 적이 없으면 버전 0 과 빈 내용을 돌려준다" {
            mockMvc.get("/api/plan") { with(loggedIn) }.andExpect {
                status { isOk() }
                jsonPath("$.revision") { value(0) }
                jsonPath("$.data") { isEmpty() }
            }
        }

        "처음 저장하면 버전 1 이 되고 내용을 다시 읽을 수 있다" {
            // when
            val saved = save(0, """{"themes":[{"id":"tyo","name":"도쿄"}]}""")

            // then
            saved.andExpect {
                status { isOk() }
                jsonPath("$.revision") { value(1) }
                jsonPath("$.updatedAt") { isString() }
            }
            mockMvc.get("/api/plan") { with(loggedIn) }.andExpect {
                status { isOk() }
                jsonPath("$.revision") { value(1) }
                jsonPath("$.data.themes[0].name") { value("도쿄") }
            }
        }

        "받은 버전 위에서 저장하면 버전이 하나 오른다" {
            // given
            save(0, """{"step":1}""")

            // when
            val saved = save(1, """{"step":2}""")

            // then
            saved.andExpect {
                status { isOk() }
                jsonPath("$.revision") { value(2) }
                jsonPath("$.data.step") { value(2) }
            }
        }

        "그 사이 다른 기기가 저장했으면 409 와 서버의 지금 내용을 돌려주고 덮어쓰지 않는다" {
            // given: 두 기기가 버전 1 을 받은 뒤 한쪽이 먼저 저장했다
            save(0, """{"step":1}""")
            save(1, """{"from":"phone"}""")

            // when: 다른 쪽이 옛 버전 위에서 저장한다
            val stale = save(1, """{"from":"pc"}""")

            // then
            stale.andExpect {
                status { isConflict() }
                jsonPath("$.revision") { value(2) }
                jsonPath("$.data.from") { value("phone") }
            }
            mockMvc.get("/api/plan") { with(loggedIn) }.andExpect {
                jsonPath("$.data.from") { value("phone") }
            }
        }

        "서버에 계획이 있는데 처음 저장하듯 버전 0 으로 보내면 409 다" {
            // given
            save(0, """{"step":1}""")

            // when
            val again = save(0, """{"step":"again"}""")

            // then
            again.andExpect {
                status { isConflict() }
                jsonPath("$.revision") { value(1) }
                jsonPath("$.data.step") { value(1) }
            }
        }

        "객체가 아닌 내용은 400 이다" {
            save(0, """[1,2,3]""").andExpect { status { isBadRequest() } }
            save(0, """null""").andExpect { status { isBadRequest() } }
        }

        "CSRF 토큰이 없으면 저장하지 않는다" {
            mockMvc.put("/api/plan") {
                contentType = MediaType.APPLICATION_JSON
                content = """{"revision":0,"data":{}}"""
                with(loggedIn)
            }.andExpect { status { isForbidden() } }
        }
    }
})
