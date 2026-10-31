package kr.kennysoft.tripplan.config

import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import java.time.Clock
import java.time.ZoneId

@Configuration(proxyBeanMethods = false)
class TimeConfig {

    /** 로그인 차단 시간 계산에 쓴다. 테스트에서 고정 Clock 을 주입할 수 있도록 빈으로 둔다. */
    @Bean
    fun clock(): Clock = Clock.system(ZoneId.of("Asia/Seoul"))
}
