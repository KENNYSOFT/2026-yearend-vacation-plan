# 2026 연말 여행 계획

연말 여행 후보(싱가포르 경유 자카르타, 자카르타 및 발리, 도쿄, 제주도)마다 항공권 후보를 모으고 총액을 비교하는 개인용 웹페이지. https://26yvp.kennysoft.kr 에서 폰과 PC 로 이어서 본다.

## 쓰는 법

- **보기는 누구나, 저장은 로그인한 사람만.** 로그인하지 않아도 계획을 보고 고칠 수 있지만, 서버에 저장하려면 로그인해야 한다.
- **고친 내용은 먼저 그 브라우저에 남는다.** 입력할 때마다 브라우저(localStorage)에 쓰고 잠시 뒤 서버에 올린다. 로그인하지 않았거나, 세션이 끊겼거나, 연결이 끊긴 상태에서 고친 내용도 브라우저에 남아 새로 고쳐도 사라지지 않는다. 로그인하거나 다시 연결되면 그때 올린다.
- **다른 기기의 저장은 자동으로 받아 온다.** 화면을 다시 볼 때, 다시 연결됐을 때, 그리고 1분마다 서버를 확인한다. 이 기기에 올리지 못한 변경이 있으면 받아 오지 않는다.
- **충돌하면 묻는다.** 이 기기에 올리지 못한 변경이 있는데 그 사이 다른 기기가 서버에 저장했으면, 덮어쓰지 않고 "서버 내용 불러오기" 와 "이 화면 내용으로 덮어쓰기" 중에서 고르게 한다. 고르기 전에 이 화면 내용을 JSON 으로 받아 둘 수 있다.
- **로그아웃해도 계획은 보이고**, 브라우저에 남은 내용도 지우지 않는다.
- `src/main/resources/static/index.html` 을 파일로 직접 열면 서버 없이 그 브라우저에만 저장한다.

### 파일로 쓰던 계획 옮기기

파일로 열어 쓰던 계획은 그 브라우저에만 있다. 파일로 연 화면에서 "JSON 내보내기" 로 받은 뒤, 로그인한 화면에서 "JSON 불러오기" 로 넣으면 서버에 올라간다.

## 스택

| 구분 | 사용 |
|---|---|
| 백엔드 | Kotlin 2.3.21, Spring Boot 4.1.0, JdbcClient, Flyway 12.4 |
| DB | MySQL 8.4 LTS |
| 런타임 | GraalVM native image (aarch64) |
| 프론트 | 빌드 없는 단일 HTML + vanilla JS + PWA |
| 배포 | GitHub Actions (ARM64 runner) → GHCR → Oracle Cloud A1, Podman |
| 앞단 | Apache httpd 리버스 프록시 |

계획은 화면이 계산에 쓰는 데이터 전체를 JSON 문서 하나로 저장한다(`plan` 테이블의 한 행). 저장할 때마다 `revision` 이 1 오르고, 화면은 마지막으로 받은 `revision` 을 함께 보내 다른 기기가 먼저 저장했는지 서버가 판단한다(`409 Conflict`).

| Method | Path | 인증 | 용도 |
|---|---|---|---|
| `GET` | `/api/plan` | 불필요 | 계획과 `revision`. 저장한 적이 없으면 `revision` 0 |
| `PUT` | `/api/plan` | 필요 | `{"revision": 받은 버전, "data": {...}}`. 그 사이 다른 기기가 저장했으면 409 와 서버의 지금 내용 |
| `GET` | `/api/me` | 불필요 | `{"loggedIn": true/false}` |

## 로컬 실행

JDK 25 와 MySQL 8.4 가 필요하다. 설정은 환경변수로 주입한다(기본값이 없어 미주입 시 기동 실패).

```sh
export TRIP_DB_URL='jdbc:mysql://127.0.0.1:3306/trip_plan?connectionTimeZone=UTC'
export TRIP_DB_USER='...'
export TRIP_DB_PASSWORD='...'
export TRIP_AUTH_USERNAME='dev'
export TRIP_AUTH_PASSWORD_HASH='{noop}dev'   # 로컬 전용. 서버에는 Argon2id 해시를 쓴다
export TRIP_REMEMBER_ME_KEY='local-dev-key'
./gradlew bootRun
```

컴파일만 검증 (DB 불필요):

```sh
./gradlew classes testClasses
```

테스트와 스모크 테스트는 MySQL 이 있어야 돈다. 스모크 테스트는 계획을 덮어쓰므로 시험용 DB 에서만 돌린다.

```sh
./gradlew bootJar
APP_CMD="java -jar build/libs/trip-plan-0.0.1-SNAPSHOT.jar" ./scripts/smoke-test.sh
```

빌드 스캔은 CI 에서만 게시된다. 로컬에서 필요하면 `CI=true ./gradlew build`.

---

# 최초 셋업 (서버, 1회)

httpd, Podman, `podman-restart.service` 가 이미 갖춰진 서버에 아래만 추가한다. Podman 컨테이너 2개(MySQL + 앱)를 `--network=host` 로 각각 실행하고, Compose 도 Quadlet 도 쓰지 않는다.

## 1. DNS

`kennysoft.kr` 는 DigitalOcean DNS 에 있고 와일드카드 레코드가 없다. A 레코드 `26yvp` 를 이 서버의 공인 IP 로 추가한다. 인증서는 기존 `*.kennysoft.kr` 와일드카드를 그대로 쓰므로 새로 발급하지 않는다.

## 2. 포트

모든 컨테이너가 `--network=host` 라 포트가 겹치면 기동이 실패한다. 이 앱은 아래 두 포트를 루프백에만 여니, 서버에서 이미 쓰는 포트와 겹치지 않는지 먼저 확인한다(`ss -lntp`).

| 포트 | 용도 |
|---|---|
| 8083 | trip-plan (루프백 전용) |
| 3307 | trip-mysql (루프백 전용) |

## 3. 시크릿 파일

비밀번호를 `podman run -e` 로 넘기면 shell history 와 `ps` 에 남으므로 env 파일로만 다룬다. rootless podman 이라 파일 소유자는 컨테이너를 실행하는 사용자(`opc`)여야 한다.

```sh
mkdir -p ~/.config/trip-plan && chmod 700 ~/.config/trip-plan

APP_PW=$(openssl rand -hex 24); ROOT_PW=$(openssl rand -hex 24)
cat > ~/.config/trip-plan/mysql.env <<EOF
MYSQL_ROOT_PASSWORD=$ROOT_PW
MYSQL_DATABASE=trip_plan
MYSQL_USER=trip_plan
MYSQL_PASSWORD=$APP_PW
EOF
cat > ~/.config/trip-plan/env <<EOF
SERVER_PORT=8083
SERVER_ADDRESS=127.0.0.1
TRIP_DB_URL=jdbc:mysql://127.0.0.1:3307/trip_plan?connectionTimeZone=UTC
TRIP_DB_USER=trip_plan
TRIP_DB_PASSWORD=$APP_PW
TRIP_AUTH_USERNAME=kenny
TRIP_REMEMBER_ME_KEY=$(openssl rand -hex 32)
EOF
chmod 600 ~/.config/trip-plan/env ~/.config/trip-plan/mysql.env; unset APP_PW ROOT_PW
```

`MYSQL_PASSWORD` 와 `TRIP_DB_PASSWORD` 는 같은 값이어야 하므로 셸 변수로 두 파일에 한 번에 넣는다. 암호에 특수문자를 쓰지 않는다 - `#` 은 `--env-file` 이 주석으로 읽고, `${` 는 Spring 이 placeholder 로 다시 해석하며, 백슬래시와 따옴표는 MySQL 계정 생성 SQL 을 깨뜨린다. `openssl rand -hex 24` 는 영숫자 48자라 충분하다.

로그인 비밀번호 해시는 평문을 파일이나 명령줄에 두지 않도록 이미지에 내장된 생성 모드로 만든다(입력이 화면에 찍히지 않는다). 앱 이미지가 GHCR 에 올라간 뒤에 할 수 있다.

```sh
podman run --rm -it ghcr.io/kennysoft/2026-yearend-vacation-plan:latest --generate-password-hash
printf 'TRIP_AUTH_PASSWORD_HASH=%s\n' '<출력된 {argon2}... 한 줄>' >> ~/.config/trip-plan/env
```

`TRIP_REMEMBER_ME_KEY` 를 바꾸면 기존 자동 로그인이 전부 무효가 되므로 한 번 정하면 유지한다.

## 4. MySQL 컨테이너

`MYSQL_DATABASE` / `MYSQL_USER` / `MYSQL_PASSWORD` 로 첫 기동 때 DB 와 앱 계정이 만들어지고, 테이블은 앱이 처음 뜰 때 Flyway 가 만든다. 수동 SQL 은 없다.

```sh
podman run -d --name trip-mysql --network=host --restart=always \
  -v trip-mysql-data:/var/lib/mysql \
  --env-file ~/.config/trip-plan/mysql.env \
  docker.io/library/mysql:8.4 \
  --port=3307 --bind-address=127.0.0.1 --mysqlx=OFF \
  --character-set-server=utf8mb4 --collation-server=utf8mb4_0900_ai_ci

podman logs trip-mysql 2>&1 | grep -m1 "ready for connections.*port: 3307"
```

- `--port=3307`: 같은 서버의 다른 MySQL 과 겹치지 않게 기본 포트 3306 을 피한다.
- `--bind-address=127.0.0.1` 이 외부 노출을 막는 유일한 장치다. host 네트워크에는 publish 개념이 없다.
- `--mysqlx=OFF`: X 프로토콜은 `--bind-address` 를 따르지 않고 모든 인터페이스의 33060 에 열린다. 이 앱은 쓰지 않으므로 끈다.
- 첫 기동은 DB 초기화로 십수 초 걸린다. 준비 완료를 확인한 뒤 앱을 띄운다(먼저 뜨면 접속 실패로 재시작을 반복한다).
- 암호를 바꿨으면 `podman rm -f trip-mysql && podman volume rm trip-mysql-data` 로 volume 을 지워야 반영된다(첫 기동에만 계정을 만든다).

## 5. 앱 컨테이너

```sh
mkdir -p ~/trip-plan/static
podman run -d --name trip-plan --network=host --restart=always \
  -v ~/trip-plan/static:/data/static:Z \
  --env-file ~/.config/trip-plan/env \
  ghcr.io/kennysoft/2026-yearend-vacation-plan:latest
```

- 포트와 바인딩 주소는 env 파일의 `SERVER_PORT` / `SERVER_ADDRESS` 가 정한다. `SERVER_ADDRESS=127.0.0.1` 을 빼면 앱이 공인 IP 에 그대로 열린다.
- 이미지가 비공개면 `podman login ghcr.io` 가 필요하다. GHCR 패키지 설정에서 공개로 바꾸면 로그인 없이 받는다.

## 6. httpd VirtualHost

`/httpd-data/conf/extra/httpd-vhosts.conf` 에 추가하고 `podman restart svc-httpd` 한다. TLS 설정은 따로 적지 않아도 기존 와일드카드 인증서로 동작한다.

```apache
<VirtualHost *:8443>
    ServerName 26yvp.kennysoft.kr

    ProxyPreserveHost On
    RequestHeader set X-Forwarded-Proto "https"
    ProxyPass        / http://localhost:8083/
    ProxyPassReverse / http://localhost:8083/

    Protocols h2 h2c http/1.1
    TraceEnable off

    ErrorLog  /usr/local/apache2/logs/26yvp_error.log
    CustomLog /usr/local/apache2/logs/26yvp_access.log combined
</VirtualHost>
```

`X-Forwarded-Proto` 를 빠뜨리면 앱이 원래 스킴을 몰라 로그인 뒤 리다이렉트가 `http://` 로 나간다(`server.forward-headers-strategy: framework`).

## 7. 검증

```sh
curl -s http://127.0.0.1:8083/actuator/health
curl -s -o /dev/null -w '%{http_code}\n' https://26yvp.kennysoft.kr/
```

`{"status":"UP"}` 이면 DB 연결까지 정상이다. 실패하면 `podman logs trip-plan` 을 먼저 본다.

---

## 재배포

push 한 뒤 로컬에서 스크립트 하나로 끝낸다. CI 통과를 기다려 이미지를 교체하고 화면까지 올린 다음 기동을 확인한다.

```sh
./scripts/deploy.sh
```

- push 는 하지 않는다. 미push 커밋이 있으면 알리고 멈춘다.
- CI 가 실패했거나 이 커밋의 run 이 없으면 배포하지 않는다. 문서만 바뀌어 CI 가 돌지 않는 커밋은 `--no-wait` 로 건너뛴다.
- 이미지와 화면을 항상 함께 올린다. 볼륨이 classpath 보다 우선이므로, 이미지만 새로 올리면 볼륨에 남은 옛 화면이 그대로 보인다.

## 화면만 고칠 때 (빌드 없이)

HTML/JS/CSS 는 이미지 밖 볼륨에서 먼저 찾으므로 native 재빌드도, 컨테이너 재생성도 필요 없다.

```sh
./scripts/deploy.sh --static
```

- 서버 코드와 함께 바뀐 화면은 이 방법만으로 부족하다. 이미지를 새로 받아야 한다.
- 서비스 워커가 화면을 캐시하므로 폰에서는 한 번 더 새로 고쳐야 할 수 있다.

## 백업

DB 덤프를 압축해 `~/backup/trip-plan` 에 남기고 30일이 지난 파일을 지운다([scripts/backup.sh](./scripts/backup.sh)). 비밀번호를 명령줄에 노출하지 않고 컨테이너 환경변수를 그대로 쓰며, 덤프가 비면 실패로 끝낸다. 위치와 보관 기간은 `TRIP_BACKUP_DIR`, `TRIP_BACKUP_KEEP_DAYS` 로 바꾼다.

서버에는 저장소가 없으므로 스크립트를 올린 뒤 사용자 crontab 에 등록한다(rootless podman 이라 root crontab 이 아니다).

```sh
scp scripts/backup.sh ampere:trip-plan/backup.sh
ssh ampere 'chmod 700 ~/trip-plan/backup.sh; (crontab -l 2>/dev/null; echo "10 4 * * * $HOME/trip-plan/backup.sh >> $HOME/backup/trip-plan.log 2>&1") | crontab -'
```

복원:

```sh
gunzip -c trip-plan-<타임스탬프>.sql.gz \
  | podman exec -i trip-mysql sh -c 'exec mysql -u root -p"$MYSQL_ROOT_PASSWORD" "$MYSQL_DATABASE"'
```

## 재생성이 스토리지 정리에서 막히면

rootless overlay 에서 `podman rm -f` 가 `replacing mount point ... file exists` 로 실패하면, 컨테이너 레코드는 지워지고 스토리지에만 남는다(`podman ps -a --storage` 에만 보인다). 순서대로 한다.

1. `podman unshare mount | grep <레이어해시>` 로 마운트가 남았는지 본다
2. 남아 있으면 `podman unshare umount <merged>`
3. `podman unshare rm -rf <merged>` - 오버레이가 합쳐 보여주던 뷰라 데이터가 아니다(DB 는 volume 에 있다)
4. `podman rm --storage -f trip-plan` 으로 레코드를 걷어내고 다시 `run`

3 을 건너뛰면 4 도 같은 오류로 실패한다. `podman system reset` 은 다른 컨테이너까지 날리므로 쓰지 않는다.
