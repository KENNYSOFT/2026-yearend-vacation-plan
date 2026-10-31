#!/bin/sh
# native 바이너리를 실제로 띄워 로그인부터 계획 저장, 충돌, 조회까지 왕복한다.
#
# JVM 테스트로는 잡히지 않는 native 전용 결함(직렬화 메타데이터 누락 등)을 배포 전에 걸러내는
# 것이 목적이다. 계획을 덮어쓰므로 시험용 DB(TRIP_DB_* 환경변수)에서만 돌린다.
#
# 사용법: BINARY=build/native/nativeCompile/trip-plan ./scripts/smoke-test.sh
#         APP_CMD="java -jar build/libs/trip-plan-0.0.1-SNAPSHOT.jar" ./scripts/smoke-test.sh  (JVM 으로 볼 때)
set -eu

BINARY="${BINARY:-build/native/nativeCompile/trip-plan}"
APP_CMD="${APP_CMD:-$BINARY}"
PORT="${PORT:-18080}"
BASE="http://127.0.0.1:$PORT"
COOKIES=$(mktemp)
LOG=$(mktemp)

USERNAME=smoke
PASSWORD=smoke-password

cleanup() {
  status=$?
  if [ -n "${APP_PID:-}" ] && kill -0 "$APP_PID" 2>/dev/null; then
    kill "$APP_PID" 2>/dev/null || true
    wait "$APP_PID" 2>/dev/null || true
  fi
  # 실패했을 때만 로그를 남긴다. 성공 로그는 CI 출력을 채울 뿐이다.
  if [ "$status" -ne 0 ]; then
    echo "--- 애플리케이션 로그 ---" >&2
    cat "$LOG" >&2
  fi
  rm -f "$COOKIES" "$LOG"
}
trap cleanup EXIT

fail() {
  echo "스모크 테스트 실패: $1" >&2
  exit 1
}

# 운영과 같은 방식으로 로그인하도록 바이너리가 만든 Argon2id 해시를 쓴다. native 에서 해시
# 생성이나 검증이 깨지면(Bouncy Castle 이 빠지는 등) 여기서 걸린다.
# APP_CMD 는 "java -jar ..." 처럼 인자가 붙을 수 있어 일부러 따옴표 없이 펼친다.
# shellcheck disable=SC2086
HASH=$(printf '%s\n' "$PASSWORD" | $APP_CMD --generate-password-hash) || fail "비밀번호 해시를 만들지 못했다"
case "$HASH" in
  '{argon2}'*) ;;
  *) fail "Argon2 해시가 아니다: $HASH" ;;
esac

# shellcheck disable=SC2086
SERVER_PORT="$PORT" \
TRIP_AUTH_USERNAME="$USERNAME" \
TRIP_AUTH_PASSWORD_HASH="$HASH" \
TRIP_REMEMBER_ME_KEY=smoke-key \
  $APP_CMD > "$LOG" 2>&1 &
APP_PID=$!

echo "기동 대기 (pid $APP_PID)..."
i=0
until curl -sf "$BASE/actuator/health" > /dev/null 2>&1; do
  i=$((i + 1))
  [ "$i" -gt 60 ] && fail "60초 안에 기동하지 못했다"
  kill -0 "$APP_PID" 2>/dev/null || fail "프로세스가 죽었다"
  sleep 1
done
echo "기동 완료"

# 로그인하지 않아도 화면과 계획은 열린다. / 는 컨트롤러가 index.html 로 넘긴다.
curl -sf "$BASE/" | grep -q '2026 연말 여행 계획' || fail "로그인하지 않고 화면을 받지 못했다"
curl -sf -c "$COOKIES" "$BASE/api/plan" | grep -q '"revision"' || fail "로그인하지 않고 계획을 받지 못했다"
curl -sf "$BASE/api/me" | grep -q '"loggedIn":false' || fail "로그인 전인데 loggedIn 이 false 가 아니다"

# 저장은 로그인해야 한다. CSRF 토큰(CookieCsrfTokenRepository)을 갖춰도 401 이어야 한다.
CSRF=$(awk '/XSRF-TOKEN/ { print $7 }' "$COOKIES" | head -1)
[ -n "$CSRF" ] || fail "CSRF 쿠키가 내려오지 않았다"
CODE=$(curl -s -o /dev/null -w '%{http_code}' -b "$COOKIES" -X PUT -H 'Content-Type: application/json' \
  -H "X-XSRF-TOKEN: $CSRF" -d '{"revision":0,"data":{}}' "$BASE/api/plan")
[ "$CODE" = "401" ] || fail "로그인하지 않은 저장이 401 이 아니다: $CODE"

# 위에서 받은 CSRF 쿠키로 로그인한다.
curl -sf -b "$COOKIES" -c "$COOKIES" -o /dev/null \
  --data-urlencode "username=$USERNAME" \
  --data-urlencode "password=$PASSWORD" \
  --data-urlencode "_csrf=$CSRF" \
  "$BASE/login" || fail "로그인 요청 자체가 실패했다"

# 로그인 실패도 302(/login.html?error)라서 curl 의 종료 코드로는 구분되지 않는다. API 로 확인한다.
# 이 요청에 -c 가 반드시 있어야 한다. 로그인 성공 시 기존 CSRF 토큰이 폐기되고 새 토큰은 다음
# 요청에서 내려오므로, 여기서 쿠키를 저장하지 않으면 뒤이은 저장이 전부 403 이 된다.
PLAN=$(curl -sf -b "$COOKIES" -c "$COOKIES" "$BASE/api/plan") || fail "로그인 후에도 계획을 받지 못했다"
REV=$(echo "$PLAN" | grep -o '"revision":[0-9]*' | head -1 | cut -d: -f2)
[ -n "$REV" ] || fail "버전을 읽지 못했다: $PLAN"
CSRF=$(awk '/XSRF-TOKEN/ { print $7 }' "$COOKIES" | head -1)
[ -n "$CSRF" ] || fail "로그인 후 CSRF 쿠키가 없다"
curl -sf -b "$COOKIES" "$BASE/api/me" | grep -q '"loggedIn":true' || fail "로그인했는데 loggedIn 이 true 가 아니다"

# 저장. 응답의 저장 시각(Instant)과 계획(JsonNode) 직렬화가 native 에서 깨지지 않는지 본다.
# "한글" 은 실행할 때 JSON 이스케이프로 만들어 보낸다. Windows 셸은 명령줄 인자의 한글을 UTF-8 로
# 넘기지 않아 그대로 쓰면 서버가 본문을 읽지 못한다. 응답에서는 그대로 "한글" 로 돌아와야 한다.
HANGUL=$(printf '\\u%s\\u%s' d55c ae00)
NEXT=$((REV + 1))
SAVED=$(curl -sf -b "$COOKIES" -X PUT -H 'Content-Type: application/json' -H "X-XSRF-TOKEN: $CSRF" \
  -d "{\"revision\":$REV,\"data\":{\"smoke\":\"$HANGUL\",\"themes\":[]}}" "$BASE/api/plan") \
  || fail "저장이 실패했다"
echo "$SAVED" | grep -q "\"revision\":$NEXT" || fail "버전이 오르지 않았다: $SAVED"
echo "$SAVED" | grep -Eq '"updatedAt":"[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9:.]+Z"' \
  || fail "저장 시각이 ISO 문자열이 아니다: $SAVED"
echo "$SAVED" | grep -q '"smoke":"한글"' || fail "저장한 내용이 돌아오지 않았다: $SAVED"

# 옛 버전 위에서 저장하면 덮어쓰지 않고 409 와 서버의 지금 내용을 돌려준다.
CONFLICT=$(curl -s -w '\n%{http_code}' -b "$COOKIES" -X PUT -H 'Content-Type: application/json' \
  -H "X-XSRF-TOKEN: $CSRF" -d "{\"revision\":$REV,\"data\":{\"stale\":true}}" "$BASE/api/plan")
[ "$(echo "$CONFLICT" | tail -1)" = "409" ] || fail "옛 버전 저장이 409 가 아니다: $CONFLICT"
echo "$CONFLICT" | grep -q "\"revision\":$NEXT" || fail "409 응답에 서버의 지금 버전이 없다: $CONFLICT"

curl -sf -b "$COOKIES" "$BASE/api/plan" | grep -q '"smoke":"한글"' || fail "다시 읽은 계획이 저장한 것과 다르다"

echo "스모크 테스트 통과"
