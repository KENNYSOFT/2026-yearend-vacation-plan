package kr.kennysoft.tripplan.config

import org.springframework.security.authentication.AnonymousAuthenticationToken
import org.springframework.security.core.Authentication
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RestController

/**
 * 로그인 여부를 알려준다. 화면이 로그인과 로그아웃 버튼 중 무엇을 보일지, 고친 내용을 서버에 올릴 수
 * 있는지 판단하는 데 쓴다.
 */
@RestController
class SessionController {

    @GetMapping("/api/me")
    fun me(authentication: Authentication?): SessionInfo =
        SessionInfo(loggedIn = authentication != null && authentication !is AnonymousAuthenticationToken)
}

data class SessionInfo(
    val loggedIn: Boolean,
)
