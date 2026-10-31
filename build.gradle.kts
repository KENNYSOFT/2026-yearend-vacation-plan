import org.gradle.api.tasks.testing.logging.TestExceptionFormat

plugins {
    kotlin("jvm") version "2.3.21"
    kotlin("plugin.spring") version "2.3.21"
    id("org.springframework.boot") version "4.1.0"
    id("io.spring.dependency-management") version "1.1.7"
    id("org.graalvm.buildtools.native") version "1.1.1"
}

group = "kr.kennysoft"
version = "0.0.1-SNAPSHOT"
description = "2026 연말 여행 계획"

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

repositories {
    mavenCentral()
}

dependencies {
    implementation("org.springframework.boot:spring-boot-starter-webmvc")
    // 계획은 JSON 문서 하나라 JPA 없이 JdbcClient 로 다룬다.
    implementation("org.springframework.boot:spring-boot-starter-jdbc")
    implementation("org.springframework.boot:spring-boot-starter-security")
    implementation("org.springframework.boot:spring-boot-starter-actuator")
    implementation("org.jetbrains.kotlin:kotlin-reflect")
    implementation("tools.jackson.module:jackson-module-kotlin")
    // Boot 4 는 autoconfiguration 이 모듈로 분리되어 있다. flyway-core 만 넣으면
    // 라이브러리는 있어도 마이그레이션이 실행되지 않는다.
    implementation("org.springframework.boot:spring-boot-starter-flyway")
    // Flyway 10+ 부터 MySQL 지원은 별도 모듈이고, 위 스타터에 포함되지 않는다.
    implementation("org.flywaydb:flyway-mysql")
    // Spring Security 의 Argon2PasswordEncoder 는 BouncyCastle 구현을 쓴다. optional
    // 의존이라 명시하지 않으면 런타임에 ClassNotFoundException 이 난다.
    implementation("org.bouncycastle:bcprov-jdk18on:1.83")
    runtimeOnly("com.mysql:mysql-connector-j")

    testImplementation("org.springframework.boot:spring-boot-starter-webmvc-test")
    testImplementation("org.springframework.boot:spring-boot-starter-jdbc-test")
    testImplementation("org.springframework.boot:spring-boot-starter-flyway-test")
    testImplementation("org.springframework.boot:spring-boot-starter-security-test")
    testImplementation("org.springframework.boot:spring-boot-starter-actuator-test")
    // kotest BOM 은 kotest 아티팩트만 관리한다. JUnit Platform 버전은 Spring Boot BOM 이
    // 정한 것을 그대로 쓴다.
    testImplementation(platform("io.kotest:kotest-bom:6.2.5"))
    testImplementation("io.kotest:kotest-runner-junit5")
    testImplementation("io.kotest:kotest-assertions-core")
    testImplementation("io.kotest:kotest-extensions-spring")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

kotlin {
    compilerOptions {
        freeCompilerArgs.addAll("-Xjsr305=strict", "-Xannotation-default-target=param-property")
    }
}

tasks.withType<Test> {
    useJUnitPlatform()
    testLogging {
        // 컨텍스트 로드 실패(마이그레이션 등)의 원인 체인을 CI 로그에서 바로 보기 위해.
        // 기본 설정에서는 예외 클래스명만 남아 원인 추적이 불가능하다.
        exceptionFormat = TestExceptionFormat.FULL
        events("failed")
        showStackTraces = true
    }
}

graalvmNative {
    binaries {
        named("main") {
            // Containerfile 이 이 이름으로 COPY 한다.
            imageName = "trip-plan"
        }
    }
}
