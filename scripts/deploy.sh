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
old_domain=''
keep_backup=0
preparing=0
preparation_deadline=0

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

# Ubuntu의 GNU timeout으로 외부 명령을 제한한다.
# 준비 단계는 명령별 제한과 별개로 총 600초의 예산을 공유한다.
bounded() {
  local seconds=$1
  shift
  local remaining
  if [[ "$preparing" == 1 ]]; then
    remaining=$((preparation_deadline - SECONDS))
    if ((remaining <= 0)); then
      echo 'Deployment preparation budget exceeded' >&2
      return 124
    fi
    if ((remaining < seconds)); then
      seconds=$remaining
    fi
  fi
  timeout --signal=TERM --kill-after=10s "$seconds" "$@"
}

compose_for() {
  local seconds=$1
  shift
  bounded "$seconds" docker compose --env-file "$base/.env" -p nocknock \
    -f "$base/compose.yaml" -f "$base/compose.https.yaml" "$@"
}
compose() {
  compose_for 30 "$@"
}
candidate_for() {
  local seconds=$1
  shift
  bounded "$seconds" docker compose --env-file "$base/.env" -p nocknock \
    -f "$release/compose.yaml" -f "$release/compose.https.yaml" "$@"
}
candidate() {
  candidate_for 30 "$@"
}

read_domain() {
  # .env를 셸로 실행하지 않는다. 설정 전체나 비밀값을 로그에 출력하지 않는다.
  "$@" config --format json | python3 -c '
import json
import re
import sys

configuration = json.load(sys.stdin)
domain = configuration.get("services", {}).get("caddy", {}).get("environment", {}).get("API_DOMAIN")
label = r"[a-zA-Z0-9](?:[a-zA-Z0-9-]{0,61}[a-zA-Z0-9])?"
if not isinstance(domain, str) or len(domain) > 253 or not re.fullmatch(label + r"(?:\." + label + r")+", domain):
    raise SystemExit("API_DOMAIN must be a DNS hostname without a scheme, port, or path")
print(domain)
'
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
  local domain=$1
  local attempts=${DEPLOY_HEALTH_ATTEMPTS:-10}
  local interval=${DEPLOY_HEALTH_INTERVAL:-3}
  local local_status
  local public_status
  local index
  # 테스트용 단축만 허용하고 운영 시의 시간 예산을 늘리지 않는다.
  if [[ ! "$attempts" =~ ^([1-9]|10)$ || ! "$interval" =~ ^[0-3]$ ]]; then
    echo 'Invalid HTTPS verification retry settings' >&2
    return 2
  fi
  for ((index = 0; index < attempts; index++)); do
    # 실제 도메인의 URL/SNI/인증서 검증을 유지하며 이 EC2의 Caddy에 연결한다.
    local_status=$(curl --silent --show-error --noproxy '*' \
      --connect-timeout 5 --max-time 10 --resolve "$domain:443:127.0.0.1" \
      --output /dev/null --write-out '%{http_code}' \
      "https://$domain/api/v1/users/me") || local_status=000
    public_status=$(curl --silent --show-error --noproxy '*' \
      --connect-timeout 5 --max-time 10 \
      --output /dev/null --write-out '%{http_code}' \
      "https://$domain/api/v1/users/me") || public_status=000
    if [[ "$local_status" == 401 && "$public_status" == 401 ]]; then
      return 0
    fi
    if ((index + 1 < attempts)); then
      sleep "$interval"
    fi
  done
  return 1
}

on_error() {
  local result=$1
  local restored=1
  trap - ERR INT TERM
  set +e
  preparing=0
  echo 'Deployment failed' >&2
  if [[ "$changed" == 1 ]]; then
    echo 'Restoring previous application and configuration' >&2
    for name in .env compose.yaml compose.https.yaml Caddyfile; do
      cp -p "$backup/$name" "$base/$name" || restored=0
    done
    export APP_IMAGE="$old_image"
    write_image "$old_image" || restored=0
    compose_for 210 up -d --no-deps --pull never --wait --wait-timeout 180 app || restored=0
    compose_for 90 up -d --no-deps --force-recreate --pull never --wait --wait-timeout 60 caddy || restored=0
    verify_https "$old_domain" || restored=0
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
command -v timeout >/dev/null
cd "$base"
exec 9>"$base/.deploy.lock"
flock -w 60 9
preparation_deadline=$((SECONDS + 600))
preparing=1

for name in .env compose.yaml compose.https.yaml Caddyfile; do
  test -f "$base/$name"
done
for name in compose.yaml compose.https.yaml Caddyfile; do
  test -f "$release/$name"
done
container=$(compose ps -q app)
test -n "$container"
old_image=$(bounded 30 docker inspect --format '{{.Config.Image}}' "$container")
test -n "$old_image"
bounded 30 docker image inspect "$old_image" >/dev/null
old_domain=$(read_domain compose)
new_domain=$(read_domain candidate)

docker_config=$(mktemp -d "$base/.docker-login.XXXXXX")
export DOCKER_CONFIG="$docker_config"
bounded 30 aws ecr get-login-password --region "$region" |
  bounded 30 docker login --username AWS --password-stdin "$registry" >/dev/null
bounded 300 docker pull "$image" >/dev/null

export APP_IMAGE="$image"
candidate config --quiet
candidate_for 180 pull caddy
candidate_for 60 run --rm --no-deps caddy caddy validate \
  --config /etc/caddy/Caddyfile --adapter caddyfile

backup=$(mktemp -d "$base/.rollback.XXXXXX")
for name in .env compose.yaml compose.https.yaml Caddyfile; do
  cp -p "$base/$name" "$backup/$name"
done
preparing=0

changed=1
for name in compose.yaml compose.https.yaml Caddyfile; do
  cp "$release/$name" "$base/$name"
done
write_image "$image"

# MySQL 컨테이너와 SQL은 자동 갱신하지 않는다.
compose_for 210 up -d --no-deps --pull never --wait --wait-timeout 180 app
# 파일 바인드 마운트가 새 설정을 읽도록 Caddy를 재생성한다.
compose_for 90 up -d --no-deps --force-recreate --pull never --wait --wait-timeout 60 caddy
verify_https "$new_domain"
trap - ERR INT TERM
echo 'Deployment succeeded'
