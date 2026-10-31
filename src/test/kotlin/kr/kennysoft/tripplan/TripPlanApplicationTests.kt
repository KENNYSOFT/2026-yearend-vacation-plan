package kr.kennysoft.tripplan

import io.kotest.core.extensions.ApplyExtension
import io.kotest.core.spec.style.FreeSpec
import io.kotest.extensions.spring.SpringExtension
import org.springframework.boot.test.context.SpringBootTest

/**
 * 컨텍스트 로드와 Flyway 마이그레이션을 한 번에 확인한다.
 *
 * MySQL 연결이 필요하므로 CI 에서는 MySQL service container 로 실행된다
 * (TRIP_DB_* 환경변수 주입). 로컬에서는 DB 를 띄웠을 때만 돈다.
 *
 * 컨텍스트는 [SpringExtension] 이 스펙 인스턴스를 만들 때 로드한다. 테스트 본문이 비어 있어도
 * 로드에 실패하면 인스턴스를 만들지 못해 이 스펙이 실패한다.
 */
@SpringBootTest(properties = [TEST_USERNAME, TEST_PASSWORD_HASH, TEST_REMEMBER_ME_KEY])
@ApplyExtension(SpringExtension::class)
class TripPlanApplicationTests : FreeSpec({

    "컨텍스트가 뜬다" {
    }
})

/**
 * 인증 설정은 기본값이 없어 미주입 시 기동이 실패한다 (fail-fast). 테스트에서는 값을 직접 준다.
 *
 * `application.yml` 을 test 쪽에 복사하지 않는 이유는, classpath 에서 같은 이름 파일 하나만
 * 로드되어 main 설정 전체가 가려지기 때문이다.
 */
const val TEST_USERNAME = "trip.auth.username=tester"

/** `{noop}` 은 해시 없이 평문을 비교한다. 테스트 전용이다. */
const val TEST_PASSWORD_HASH = "trip.auth.password-hash={noop}test-password"
const val TEST_REMEMBER_ME_KEY = "trip.auth.remember-me-key=test-remember-me-key"
