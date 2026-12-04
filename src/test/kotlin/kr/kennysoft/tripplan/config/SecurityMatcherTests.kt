package kr.kennysoft.tripplan.config

import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import org.springframework.mock.web.MockHttpServletRequest

/**
 * 화면 HTML 허용 판정만 따로 본다. 컨텍스트를 띄우지 않으므로 DB 없이 돈다.
 */
class SecurityMatcherTests : FreeSpec({

    "화면 페이지는 로그인 없이 연다" {
        for (page in listOf("/index.html", "/login.html", "/plan.html", "/stay.html")) {
            htmlPageMatcher.matches(MockHttpServletRequest("GET", page)) shouldBe true
        }
    }

    "저장 API 와 다른 메서드는 열지 않는다" {
        htmlPageMatcher.matches(MockHttpServletRequest("GET", "/api/plan")) shouldBe false
        htmlPageMatcher.matches(MockHttpServletRequest("POST", "/plan.html")) shouldBe false
        htmlPageMatcher.matches(MockHttpServletRequest("GET", "/pdf/sapporo_tokyo_plan.pdf")) shouldBe false
    }
})
