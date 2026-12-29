#!/bin/bash
# Mac에서 빌드, 업로드, 배포를 한 번에 한다.
#   deploy/release.sh           현재 코드를 빌드해 배포한다.
#   deploy/release.sh rollback  서버를 바로 이전 jar로 되돌린다.
# 서버는 SSH 별칭 like-knu-aws를 쓴다. 다른 서버는 LIKE_KNU_HOST로 정한다.

set -euo pipefail
cd "$(dirname "$0")/.."

HOST="${LIKE_KNU_HOST:-like-knu-aws}"
JAR="like-knu-api/build/libs/like-knu.jar"
SSH_OPTIONS=(-o ConnectTimeout=15 -o ServerAliveInterval=15)

confirm() {
  read -r -p "$1 (y/N) " answer
  [ "$answer" = "y" ] || { echo "취소했습니다."; exit 1; }
}

ADDRESS="$(ssh -G "$HOST" | awk '$1 == "hostname" { print $2 }')"

if [ "${1:-}" = "rollback" ]; then
  confirm "$HOST($ADDRESS)를 이전 버전으로 되돌릴까요?"
  exec ssh "${SSH_OPTIONS[@]}" "$HOST" './deploy.sh rollback'
elif [ $# -gt 0 ]; then
  echo "사용법: deploy/release.sh [rollback]"
  exit 1
fi

echo "브랜치: $(git branch --show-current)"
echo "커밋: $(git log -1 --format='%h %s')"
if [ -n "$(git status --porcelain)" ]; then
  echo "주의: 커밋하지 않은 변경이 있습니다."
  git status --short
fi
confirm "$HOST($ADDRESS)에 배포할까요? 배포하는 동안 서비스가 잠시 끊깁니다."

./gradlew :like-knu-api:bootJar

echo "업로드 중"
SUM="$(shasum -a 256 "$JAR" | cut -d' ' -f1)"
scp "${SSH_OPTIONS[@]}" "$JAR" "$HOST:like-knu-new.jar.part"
ssh "${SSH_OPTIONS[@]}" "$HOST" "echo '$SUM  like-knu-new.jar.part' | sha256sum -c --quiet && mv like-knu-new.jar.part like-knu-new.jar && ./deploy.sh"
