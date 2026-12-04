package kr.kennysoft.tripplan.config

import io.kotest.core.extensions.ApplyExtension
import io.kotest.core.spec.style.FreeSpec
import io.kotest.extensions.spring.SpringExtension
import kr.kennysoft.tripplan.TEST_PASSWORD_HASH
import kr.kennysoft.tripplan.TEST_REMEMBER_ME_KEY
import kr.kennysoft.tripplan.TEST_USERNAME
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.get

/**
 * 로그인하지 않아도 화면을 열고, 로그인했는지에 따라 화면이 저장 가능 여부를 판단할 수 있는지 본다.
 */
@SpringBootTest(properties = [TEST_USERNAME, TEST_PASSWORD_HASH, TEST_REMEMBER_ME_KEY])
@AutoConfigureMockMvc
@ApplyExtension(SpringExtension::class)
class SessionApiTests(mockMvc: MockMvc) : FreeSpec({

    "로그인하지 않으면 loggedIn 이 false 다" {
        mockMvc.get("/api/me").andExpect {
            status { isOk() }
            jsonPath("$.loggedIn") { value(false) }
        }
    }

    "로그인했으면 loggedIn 이 true 다" {
        mockMvc.get("/api/me") { with(user("tester")) }.andExpect {
            status { isOk() }
            jsonPath("$.loggedIn") { value(true) }
        }
    }

    "로그인하지 않아도 화면이 열린다" {
        mockMvc.get("/").andExpect {
            status { isOk() }
            forwardedUrl("/index.html")
        }
    }

    "로그인하지 않아도 일정표와 숙소 페이지가 열린다" {
        for (page in listOf("/plan.html", "/stay.html")) {
            mockMvc.get(page).andExpect {
                status { isOk() }
            }
        }
    }
})
