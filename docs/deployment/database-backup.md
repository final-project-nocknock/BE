# MySQL 백업·복원 안내

## 적용 범위

- EC2의 `/opt/nocknock`, Compose 프로젝트 `nocknock`, 서비스 `mysql`, DB `nocknock`을 기준으로 한다.
- EC2에서 논리 백업을 만들고 Mac으로 복사한 뒤, Mac의 별도 MySQL 8.4 컨테이너에 복원한다.
- 백업과 검증 중에는 자동배포, 초기 SQL 실행, 테이블 구조 변경을 진행하지 않는다.
- InnoDB 데이터는 `--single-transaction`으로 백업 시작 시점의 일관된 상태를 읽는다. 백업 후 발생한 변경은 포함하지 않는다.
- 사용자·비밀번호 해시·인증 토큰 해시가 포함되므로 백업 파일은 Git, PR, 채팅, 공개 저장소에 올리지 않는다. 압축은 암호화가 아니다.
- MySQL 사용자/권한, 서버 `.env`, Caddy 인증서는 이 DB 백업에 포함되지 않는다. 별도의 보호된 보관 방법이 필요하다.
- 서버 디스크의 백업만으로는 EC2/EBS 손실에 대비할 수 없다. 최소한 Mac으로 별도 복사하고 접근을 제한한다.

## 1. EC2 접속 및 확인

Mac 터미널에서 실행한다.

```bash
ssh -i ~/.ssh/nocknock-dev-key.pem ubuntu@nock-nock.duckdns.org
```

이후 EC2 터미널에서 실행한다.

```bash
cd /opt/nocknock
docker compose --env-file .env -p nocknock -f compose.yaml -f compose.https.yaml ps
df -h /opt/nocknock
```

MySQL과 앱이 정상인지 확인하고 디스크에 여유 공간을 확보한다. 백업은 DB 크기에 따라 공간과 시간이 필요하다.

다음 명령에서 모든 기본 테이블의 엔진이 InnoDB인지 확인한다.

```bash
docker compose --env-file .env -p nocknock -f compose.yaml -f compose.https.yaml exec -T mysql sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql --user=root --batch --execute="SELECT ENGINE, COUNT(*) AS table_count FROM information_schema.TABLES WHERE TABLE_SCHEMA = '\''nocknock'\'' AND TABLE_TYPE = '\''BASE TABLE'\'' GROUP BY ENGINE;"'
```

InnoDB 외의 엔진이 있으면 아래 방식의 일관성 보장 범위가 달라지므로 먼저 검토한다.

## 2. EC2에서 백업 생성

아래 블록 전체를 EC2 터미널에 붙여 넣는다. 별도 Bash 안에서 실행되므로 실패해도 SSH 세션 자체를 종료하지 않는다. 비밀번호를 직접 입력하거나 `.env`를 source하지 않는다.

```bash
bash <<'BASH'
set -euo pipefail
umask 077
cd /opt/nocknock
backup_dir=/opt/nocknock/backups
mkdir -p "$backup_dir"
chmod 700 "$backup_dir"
backup_name="nocknock-$(date -u +%Y%m%dT%H%M%S%NZ).sql.gz"
backup_file="$backup_dir/$backup_name"
partial_file=$(mktemp "$backup_dir/.backup-partial.XXXXXX")
trap 'rm -f -- "$partial_file"' EXIT

docker compose --env-file .env -p nocknock \
  -f compose.yaml -f compose.https.yaml exec -T mysql \
  sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" exec mysqldump \
    --user=root \
    --single-transaction --quick \
    --routines --events --triggers \
    --no-tablespaces --set-gtid-purged=OFF \
    --default-character-set=utf8mb4 --hex-blob \
    nocknock' | gzip > "$partial_file"

gzip -t "$partial_file"
test -s "$partial_file"
mv -- "$partial_file" "$backup_file"
cd "$backup_dir"
sha256sum "$backup_name" > "$backup_name.sha256"
printf '백업 완료: %s\n' "$backup_file"
printf '검증 파일: %s.sha256\n' "$backup_file"
ls -lh -- "$backup_file" "$backup_file.sha256"
BASH
```

`백업 완료:`가 출력되고 오류가 없는지 확인한다. 출력된 파일 이름을 다음 단계에서 사용한다.
`pipefail`로 mysqldump 실패를 감지하며, 실패한 압축 파일을 정상 백업으로 확정하지 않는다.

## 3. Mac으로 복사

EC2 터미널은 그대로 두고 Mac에서 새 터미널을 연다.

아래 이름은 예시다. `BACKUP_NAME`의 값을 앞 단계에서 실제 출력된 이름으로 바꾼다.

```bash
BACKUP_NAME='nocknock-실제출력된이름.sql.gz'
BACKUP_DIR="$HOME/nocknock-backups"
mkdir -p "$BACKUP_DIR"
chmod 700 "$BACKUP_DIR"
scp -i ~/.ssh/nocknock-dev-key.pem "ubuntu@nock-nock.duckdns.org:/opt/nocknock/backups/$BACKUP_NAME" "$BACKUP_DIR/"
scp -i ~/.ssh/nocknock-dev-key.pem "ubuntu@nock-nock.duckdns.org:/opt/nocknock/backups/$BACKUP_NAME.sha256" "$BACKUP_DIR/"
chmod 600 "$BACKUP_DIR/$BACKUP_NAME" "$BACKUP_DIR/$BACKUP_NAME.sha256"
cd "$BACKUP_DIR"
shasum -a 256 -c "$BACKUP_NAME.sha256"
gzip -t "$BACKUP_NAME"
BACKUP_FILE="$BACKUP_DIR/$BACKUP_NAME"
```

체크섬은 `OK`, `gzip -t`는 출력 없이 종료하면 정상이다. 같은 Mac 터미널에서 다음 단계까지 진행한다.

## 4. Mac의 별도 MySQL에 복원·검증

Docker Desktop을 실행한다. EC2가 아니라 **Mac** 터미널에서 실행한다.

```bash
docker info >/dev/null
```

아래 블록을 복사한다. 원본 서버 DB와 네트워크 연결이 없는 전용 컨테이너를 만든다.
기존에 `nocknock-restore-check` 컨테이너가 있으면 중단한다. 다른 컨테이너나 기존 볼륨은 삭제하지 않는다.

```bash
bash -s -- "$BACKUP_FILE" <<'BASH'
set -euo pipefail
backup_file=${1:?백업 파일 경로가 필요합니다}
test -s "$backup_file"
gzip -t "$backup_file"
restore_container=nocknock-restore-check
if docker container inspect "$restore_container" >/dev/null 2>&1; then
  printf '이미 %s 컨테이너가 있습니다. 소유와 용도를 확인한 뒤 진행하세요.\n' "$restore_container" >&2
  exit 1
fi

docker pull mysql:8.4
export MYSQL_ROOT_PASSWORD
MYSQL_ROOT_PASSWORD=$(openssl rand -hex 24)
created=0
cleanup() {
  if [ "$created" = 1 ]; then
    docker rm -fv "$restore_container" >/dev/null
  fi
  unset MYSQL_ROOT_PASSWORD
}
trap cleanup EXIT

docker run -d --name "$restore_container" \
  --network none --memory 512m \
  --env MYSQL_ROOT_PASSWORD --env MYSQL_DATABASE=nocknock --env TZ=UTC \
  mysql:8.4 \
  --character-set-server=utf8mb4 --collation-server=utf8mb4_unicode_ci \
  --default-time-zone=+00:00 --skip-log-bin >/dev/null
created=1
unset MYSQL_ROOT_PASSWORD

ready=0
for attempt in $(seq 1 90); do
  if docker exec "$restore_container" sh -c \
        'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql --protocol=TCP --host=127.0.0.1 --user=root --database=nocknock --execute="SELECT 1"' \
    >/dev/null 2>&1; then
    ready=1
    break
  fi
  sleep 2
done
if [ "$ready" != 1 ]; then
  printf '검증용 MySQL 시작 실패\n' >&2
  docker logs --tail 30 "$restore_container" >&2
  exit 1
fi

gzip -dc "$backup_file" | docker exec -i "$restore_container" sh -c \
  'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" exec mysql --user=root --default-character-set=utf8mb4 --database=nocknock'

actual=$(docker exec "$restore_container" sh -c \
  'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql --user=root --database=nocknock --batch --skip-column-names --execute="SELECT (SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA = '\''nocknock'\'' AND TABLE_TYPE = '\''BASE TABLE'\''), COUNT(*), SUM(JSON_LENGTH(recommended_chips)), SUM(JSON_LENGTH(classification_keywords)) FROM categories;"')
printf '테이블 / 품목 / 추천 칩 / 키워드: %s\n' "$actual"
expected=$(printf '12\t4\t22\t15')
if [ "$actual" != "$expected" ]; then
  printf '현재 기준값 12 / 4 / 22 / 15와 다릅니다. 백업 시점과 스키마 변경 여부를 확인하세요.\n' >&2
  exit 1
fi

docker exec "$restore_container" sh -c \
  'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql --user=root --database=nocknock --table --execute="SELECT COUNT(*) AS users_count FROM users; SELECT COUNT(*) AS auth_tokens_count FROM auth_tokens; SELECT name, JSON_LENGTH(recommended_chips) AS chips, JSON_LENGTH(classification_keywords) AS keywords FROM categories ORDER BY id;"'

printf '복원 및 기본 데이터 검증 성공\n'
BASH
```

확인할 내용:

- SQL 복원이 오류 없이 끝난다.
- 테이블 12개, 품목 4개, 추천 칩 22개, 키워드 15개가 확인된다.
- 회원/토큰 개수가 출력된다. 정확한 개수는 백업 시점에 따라 다르며 0이면 백업 당시 생성 여부를 확인한다.
- 한글 품목명이 정상이다.
- 끝에 `복원 및 기본 데이터 검증 성공`이 나온다.

성공·실패 후 검증 스크립트가 생성한 컨테이너와 그 컨테이너의 익명 볼륨을 정리한다. 내려받은 백업은 유지한다.
이 검증은 복원 가능성과 기본 구조·데이터를 확인한다. 모든 업무 데이터의 의미와 앱 연결까지 검증하는 완전한 재해 복구 훈련은 아니다.
스키마 또는 기획 데이터가 변경되면 기대값도 검토해서 갱신한다.

## 5. 기존 서비스 확인

Mac에서 실행한다.

```bash
curl --connect-timeout 5 --max-time 15 -sS -o /dev/null -w 'HTTPS API HTTP %{http_code}\n' https://nock-nock.duckdns.org/api/v1/users/me
```

토큰 없는 요청의 예상 상태는 401이다. 이 결과는 인증 진입점의 정상 응답 확인이며 전체 업무 API 검증을 대신하지 않는다.

## 6. 실제 장애 시 복구 순서

검증용 복원과 운영 DB 덮어쓰기는 구분한다. 다음은 실제 장애 때의 절차이며 이번 검증에서는 운영 DB를 덮어쓰지 않는다.

1. 자동배포와 쓰기 요청을 중단하고 팀에 복구 시점 및 영향 범위를 공유한다.
2. 읽을 수 있는 기존 DB가 있다면 현재 상태도 별도 백업한다. 기존 볼륨을 바로 삭제하지 않는다.
3. 서버 외부에 보관한 백업의 체크섬과 gzip 무결성을 검사한다.
4. 기존 DB와 분리된 새 MySQL 8.4 인스턴스/볼륨을 준비하고 위 방식으로 복원한다.
5. DB 계정·권한은 보호된 환경 설정을 기준으로 별도 생성한다. 이 덤프는 mysql 시스템 DB를 포함하지 않는다.
6. 백업 시점의 스키마와 호환되는 앱 이미지로 연결해 ddl-auto=validate 통과 및 업무 API를 확인한다.
7. 쓰기 중단 상태에서 새 DB로 전환하고 인증·품목 및 관련 업무 기능을 확인한 뒤 요청을 재개한다.
8. 원래 볼륨은 복구 확인 및 보존 기한 검토 전까지 유지한다.

백업 이후의 데이터는 이 논리 백업만으로 복구할 수 없다. 앱 이미지 롤백은 DB를 되돌리지 않는다.

## 7. 보관과 운영

- 이번 단계는 수동 백업·복원 검증이다. 정기 백업, 보관 기간에 따른 정리, 원격 보관 자동화가 구성됐다고 표현하지 않는다.
- 중간 점검 기간에는 최소한 DB 변경 전과 중요한 데이터 입력 후 백업하고, 서버 밖 복사 및 복원 확인까지 수행한다.
- 실제 개인정보를 저장하기 전에는 암호화된 원격 보관, 접근 통제, 보관 기간, 자동 백업과 복구 목표를 정한다.
- `.env`와 인증서의 별도 복구 방법도 준비한다. 실제 비밀값을 운영 문서에 적지 않는다.
- 백업 파일은 `~/nocknock-backups`와 서버의 보호된 backups 폴더에 보관하며 저장소 밖에 둔다.

## 8. 수행한 백업·복원 검증

EC2의 nocknock DB를 백업하고 Mac의 별도 MySQL 8.4 컨테이너에 복원했다.

### 확인 결과

- EC2에서 SQL 백업 생성 및 gzip 압축 검사를 완료했다.
- 백업과 SHA-256 체크섬 파일을 Mac으로 복사했다.
- Mac에서 체크섬 일치와 압축 무결성을 확인했다.
- 외부 네트워크와 공개 포트가 없는 별도 MySQL 컨테이너에 복원했다.
- 기본 테이블 12개를 확인했다.
- 품목 4개, 추천 칩 22개, 판별 키워드 15개를 확인했다.
- 회원과 인증 토큰 테이블의 레코드 개수를 확인했다.
- 검증용 컨테이너와 연결된 익명 볼륨을 정리했다.
- 압축 백업은 서버와 Mac의 저장소 외부 경로에 보관했다.

### 검증 범위

이번 검증은 백업 파일의 복원 가능성과 기본 구조·데이터 확인을 대상으로 한다.
복원 DB에 앱을 연결하는 전체 장애 복구 훈련과 정기 자동 백업은 포함하지 않는다.

GitHub Actions 자동배포와 배포 실패 시 앱·설정 복원은 별도로 검증한다.
앱 이미지 롤백은 DB 데이터를 복원하지 않는다.


## 참고

- [MySQL 8.4 mysqldump](https://dev.mysql.com/doc/refman/8.4/en/mysqldump.html)
- [SQL 형식 백업 복원](https://dev.mysql.com/doc/refman/8.4/en/reloading-sql-format-dumps.html)
