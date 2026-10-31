-- 여행 계획 문서. 화면이 계산에 쓰는 데이터를 통째로 JSON 하나에 담는다.
-- 단일 사용자라 행은 id = 1 하나뿐이다. revision 은 저장할 때마다 1 씩 오르고,
-- 다른 기기가 먼저 저장했는지 판단하는 데 쓴다.
CREATE TABLE plan
(
    id         TINYINT     NOT NULL,
    data       JSON        NOT NULL,
    revision   BIGINT      NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id)
) ENGINE = InnoDB;

-- remember-me 영속 토큰.
-- 컬럼 구조는 Spring Security 의 JdbcTokenRepositoryImpl 이 기대하는 형태로 고정되어 있어
-- 이름을 바꿀 수 없다.
CREATE TABLE persistent_logins
(
    username  VARCHAR(64) NOT NULL,
    series    VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    token     VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    last_used TIMESTAMP   NOT NULL,
    PRIMARY KEY (series)
) ENGINE = InnoDB;
