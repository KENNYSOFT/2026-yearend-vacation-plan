#!/bin/sh
# trip-plan 백업 - DB 덤프를 압축해 남긴다.
#
# cron 에서 무인 실행되므로 다음을 지킨다.
#   - 실패하면 즉시 멈춘다 (set -e). 깨진 백업을 성공으로 남기지 않는다.
#   - 비밀번호를 명령줄 인자로 두지 않는다. 컨테이너 안의 환경변수를 그대로 쓴다.
#   - 덤프를 먼저 임시 파일에 쓰고, 성공했을 때만 최종 이름으로 옮긴다.
set -eu

BACKUP_DIR="${TRIP_BACKUP_DIR:-$HOME/backup/trip-plan}"
KEEP_DAYS="${TRIP_BACKUP_KEEP_DAYS:-30}"
STAMP=$(date +%Y%m%d-%H%M%S)
WORK="$BACKUP_DIR/.work-$STAMP"

mkdir -p "$BACKUP_DIR" "$WORK"
# 중간에 실패해도 작업 디렉토리를 남기지 않는다.
trap 'rm -rf "$WORK"' EXIT

# --single-transaction 으로 테이블을 잠그지 않고 일관된 스냅샷을 뜬다 (InnoDB).
# 컨테이너 안에서는 소켓으로 붙으므로 MySQL 포트(3307)와 무관하다.
podman exec trip-mysql sh -c \
  'exec mysqldump -u root -p"$MYSQL_ROOT_PASSWORD" --single-transaction --routines "$MYSQL_DATABASE"' \
  > "$WORK/trip_plan.sql"

# 덤프가 비었으면 백업으로서 의미가 없다. 조용히 넘어가지 않는다.
if [ ! -s "$WORK/trip_plan.sql" ]; then
  echo "덤프가 비어 있습니다. 백업을 중단합니다." >&2
  exit 1
fi

ARCHIVE="$BACKUP_DIR/trip-plan-$STAMP.sql.gz"
gzip -c "$WORK/trip_plan.sql" > "$ARCHIVE.tmp"
mv "$ARCHIVE.tmp" "$ARCHIVE"

# 보관 기간이 지난 백업 정리. 방금 만든 것은 대상이 아니다.
find "$BACKUP_DIR" -maxdepth 1 -name 'trip-plan-*.sql.gz' -type f -mtime "+$KEEP_DAYS" -delete

echo "백업 완료: $ARCHIVE ($(du -h "$ARCHIVE" | cut -f1))"
