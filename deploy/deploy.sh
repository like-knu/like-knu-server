#!/bin/bash
# 서버의 ~/deploy.sh에 둔다.
#   ./deploy.sh           ~/like-knu-new.jar를 배포한다. 실패하면 이전 jar로 되돌린다.
#   ./deploy.sh rollback  바로 이전 jar로 되돌린다.

SERVICE="like-knu"
APP_HOME="/home/jcw1031"
JAR_LINK="$APP_HOME/like-knu.jar"
NEW_JAR="$APP_HOME/like-knu-new.jar"
RELEASE_DIR="$APP_HOME/releases"
STANDBY_FILE="/etc/like-knu.standby"
BASE_URL="http://localhost:8080"
KEEP_RELEASES=3
HEALTH_CHECK_MAX_WAIT="${HEALTH_CHECK_MAX_WAIT:-300}"

WARMUP_URLS=(
  "/api/main/announcements?campus=SINGWAN"
  "/api/main/menu?campus=SINGWAN"
  "/api/main/buses?campus=SINGWAN"
  "/api/announcements?campus=SINGWAN"
  "/api/v2/menus/cafeterias?campus=SINGWAN"
  "/api/buses/shuttle-bus/routes?campus=SINGWAN"
  "/api/schedule?campus=SINGWAN"
)

# 배포 중에 SSH가 끊겨도 헬스체크와 롤백까지 끝낸다.
trap '' HUP PIPE
exec > >(exec tee -p -a "$APP_HOME/deploy.log") 2>&1

fail() {
  echo "실패: $1"
  exit 1
}

switch_to() {
  ln -sfn "$1" "$JAR_LINK.tmp" && mv -T "$JAR_LINK.tmp" "$JAR_LINK"
}

restart_and_wait() {
  sudo systemctl reset-failed "$SERVICE" 2>/dev/null
  sudo systemctl restart "$SERVICE" || return 1
  local started=$SECONDS
  while [ $((SECONDS - started)) -lt "$HEALTH_CHECK_MAX_WAIT" ]; do
    # 자동 재시작이 시작됐다면 앱이 켜지다가 죽은 것이다.
    if [ "$(systemctl show -p NRestarts --value "$SERVICE")" != "0" ] || systemctl is-failed --quiet "$SERVICE"; then
      echo "  앱이 켜지다가 종료됐습니다."
      return 1
    fi
    if [ "$(curl -s -m 5 -o /dev/null -w '%{http_code}' "$BASE_URL/actuator/health")" = "200" ]; then
      echo "  실행 완료 ($((SECONDS - started))초)"
      return 0
    fi
    sleep 1
  done
  echo "  ${HEALTH_CHECK_MAX_WAIT}초 안에 켜지지 않았습니다."
  return 1
}

warm_up() {
  for _ in 1 2 3; do
    for url in "${WARMUP_URLS[@]}"; do
      curl -s -m 30 -o /dev/null "$BASE_URL$url"
    done
  done
}

exec 9>"$APP_HOME/.deploy.lock"
flock -n 9 || fail "다른 배포가 진행 중입니다."

echo "=== $SERVICE ${1:-deploy} $(date '+%F %T') ==="
[ -e "$STANDBY_FILE" ] && fail "대기 중인 서버입니다. 다른 서버의 앱이 꺼진 것을 확인하고 $STANDBY_FILE 파일을 지우세요."

mkdir -p "$RELEASE_DIR"
# 직접 올려 둔 jar는 releases로 옮겨 롤백할 수 있게 한다.
if [ -f "$JAR_LINK" ] && [ ! -L "$JAR_LINK" ]; then
  ADOPTED="$RELEASE_DIR/like-knu-$(date -r "$JAR_LINK" +%Y%m%d-%H%M%S).jar"
  mv "$JAR_LINK" "$ADOPTED" && switch_to "$ADOPTED" || fail "기존 jar를 옮기지 못했습니다."
fi
CURRENT="$(readlink "$JAR_LINK")"

case "${1:-deploy}" in
  deploy)
    [ -f "$NEW_JAR" ] || fail "새 jar가 없습니다: $NEW_JAR"
    jar tf "$NEW_JAR" >/dev/null 2>&1 || fail "jar 파일이 깨졌습니다: $NEW_JAR"
    TARGET="$RELEASE_DIR/like-knu-$(date +%Y%m%d-%H%M%S).jar"
    mv "$NEW_JAR" "$TARGET" || fail "jar를 옮기지 못했습니다."
    ;;
  rollback)
    TARGET="$(ls -1 "$RELEASE_DIR"/like-knu-*.jar 2>/dev/null | sort | awk -v current="$CURRENT" '$0 == current { print previous; exit } { previous = $0 }')"
    [ -n "$TARGET" ] || fail "되돌릴 이전 jar가 없습니다."
    ;;
  *)
    fail "사용법: ./deploy.sh [rollback]"
    ;;
esac

echo "[1/3] $(basename "$TARGET") 실행"
switch_to "$TARGET" || fail "jar를 바꾸지 못했습니다."
if ! restart_and_wait; then
  if [ -z "$CURRENT" ] || [ ! -f "$CURRENT" ]; then
    sudo systemctl stop "$SERVICE"
    fail "되돌릴 이전 jar가 없어 앱을 껐습니다."
  fi
  echo "[롤백] $(basename "$CURRENT") 실행"
  switch_to "$CURRENT"
  [ "${1:-deploy}" = "deploy" ] && mv "$TARGET" "$TARGET.failed"
  restart_and_wait || fail "이전 jar도 켜지지 않았습니다. 바로 확인하세요."
  warm_up
  fail "새 jar가 켜지지 않아 이전 jar로 되돌렸습니다. logs 폴더를 확인하세요."
fi

echo "[2/3] 웜업"
warm_up

echo "[3/3] 오래된 jar 정리"
RUNNING="$(readlink "$JAR_LINK")"
ls -1 "$RELEASE_DIR"/like-knu-*.jar | sort -r | tail -n +$((KEEP_RELEASES + 1)) | grep -vxF "$RUNNING" | xargs -r rm -f
ls -1 "$RELEASE_DIR"/like-knu-*.jar.failed 2>/dev/null | sort -r | tail -n +2 | xargs -r rm -f

echo "=== 완료: $(basename "$RUNNING") ==="
