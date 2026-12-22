#!/usr/bin/env bash
set -Eeuo pipefail

# SSM에서 실행한다. 기존 .env와 Docker 볼륨은 서버에 유지한다.
image=${1:?image digest is required}
region=${2:?AWS region is required}
release=${3:?release directory is required}
base=${DEPLOY_DIR:-/opt/nocknock}
backup=''
docker_config=''
changed=0
old_image=''
keep_backup=0

if [[ ! "$region" =~ ^[a-z]{2}(-[a-z]+)+-[0-9]+$ ]] ||
   [[ ! "$image" =~ ^[0-9]{12}\.dkr\.ecr\.[a-z0-9-]+\.amazonaws\.com/[a-z0-9][a-z0-9._/-]*@sha256:[a-f0-9]{64}$ ]]; then
  echo 'Invalid image digest or region' >&2
  exit 2
fi
registry=${image%%/*}
if [[ "$registry" != *".dkr.ecr.${region}.amazonaws.com" ]]; then
  echo 'Image registry region does not match' >&2
  exit 2
fi

cleanup() {
  if [[ "$keep_backup" == 0 && -n "$backup" ]]; then
    rm -rf -- "$backup"
  fi
  [[ -z "$docker_config" ]] || rm -rf -- "$docker_config"
  return 0
}
trap cleanup EXIT

compose() {
  docker compose --env-file "$base/.env" -p nocknock \
    -f "$base/compose.yaml" -f "$base/compose.https.yaml" "$@"
}
candidate() {
  docker compose --env-file "$base/.env" -p nocknock \
    -f "$release/compose.yaml" -f "$release/compose.https.yaml" "$@"
}

write_image() {
  python3 - "$base/.env" "$1" <<'PY'
import os
from pathlib import Path
import re
import sys
import tempfile

path = Path(sys.argv[1])
info = path.stat()
lines = [line for line in path.read_text().splitlines()
         if not re.match(r"^\s*(?:export\s+)?APP_IMAGE\s*=", line)]
lines.append("APP_IMAGE=" + sys.argv[2])
fd, temporary = tempfile.mkstemp(prefix=".env-deploy-", dir=str(path.parent))
try:
    with os.fdopen(fd, "w") as stream:
        stream.write("\n".join(lines) + "\n")
        stream.flush()
        os.fsync(stream.fileno())
    os.chmod(temporary, 0o600)
    if os.geteuid() == 0:
        os.chown(temporary, info.st_uid, info.st_gid)
    os.replace(temporary, path)
finally:
    if os.path.exists(temporary):
        os.unlink(temporary)
PY
}

verify_https() {
  local attempts=${DEPLOY_HEALTH_ATTEMPTS:-10}
  local interval=${DEPLOY_HEALTH_INTERVAL:-3}
  local status
  local index
  for ((index = 0; index < attempts; index++)); do
    status=$(curl --silent --show-error --connect-timeout 5 --max-time 10 \
      --output /dev/null --write-out '%{http_code}' \
      https://nock-nock.duckdns.org/api/v1/users/me) || status=000
    if [[ "$status" == 401 ]]; then
      return 0
    fi
    sleep "$interval"
  done
  return 1
}

on_error() {
  local result=$1
  local restored=1
  trap - ERR INT TERM
  set +e
  echo 'Deployment failed' >&2
  if [[ "$changed" == 1 ]]; then
    echo 'Restoring previous application and configuration' >&2
    for name in .env compose.yaml compose.https.yaml Caddyfile; do
      cp -p "$backup/$name" "$base/$name" || restored=0
    done
    export APP_IMAGE="$old_image"
    write_image "$old_image" || restored=0
    compose up -d --no-deps --pull never --wait --wait-timeout 180 app || restored=0
    compose up -d --no-deps --force-recreate --pull never --wait --wait-timeout 60 caddy || restored=0
    verify_https || restored=0
    if [[ "$restored" == 1 ]]; then
      echo 'Rollback succeeded; deployment remains failed' >&2
    else
      keep_backup=1
      echo 'ROLLBACK FAILED: inspect the EC2 instance manually' >&2
      echo "Protected recovery files retained at: $backup" >&2
    fi
  fi
  exit "$result"
}
trap 'on_error $?' ERR
trap 'on_error 130' INT
trap 'on_error 143' TERM

umask 077
cd "$base"
exec 9>"$base/.deploy.lock"
flock -w 900 9

for name in .env compose.yaml compose.https.yaml Caddyfile; do
  test -f "$base/$name"
done
for name in compose.yaml compose.https.yaml Caddyfile; do
  test -f "$release/$name"
done
container=$(compose ps -q app)
test -n "$container"
old_image=$(docker inspect --format '{{.Config.Image}}' "$container")
test -n "$old_image"
docker image inspect "$old_image" >/dev/null

docker_config=$(mktemp -d "$base/.docker-login.XXXXXX")
export DOCKER_CONFIG="$docker_config"
aws ecr get-login-password --region "$region" |
  docker login --username AWS --password-stdin "$registry" >/dev/null
docker pull "$image" >/dev/null

export APP_IMAGE="$image"
candidate config --quiet
candidate pull caddy
candidate run --rm --no-deps caddy caddy validate \
  --config /etc/caddy/Caddyfile --adapter caddyfile

backup=$(mktemp -d "$base/.rollback.XXXXXX")
for name in .env compose.yaml compose.https.yaml Caddyfile; do
  cp -p "$base/$name" "$backup/$name"
done

changed=1
for name in compose.yaml compose.https.yaml Caddyfile; do
  cp "$release/$name" "$base/$name"
done
write_image "$image"

# MySQL 컨테이너와 SQL은 자동 갱신하지 않는다.
compose up -d --no-deps --pull never --wait --wait-timeout 180 app
# 파일 바인드 마운트가 새 파일을 확실히 읽도록 Caddy를 재생성한다.
compose up -d --no-deps --force-recreate --pull never --wait --wait-timeout 60 caddy
verify_https
trap - ERR INT TERM
echo 'Deployment succeeded'
