# DB 초기 설정

로컬 개발용 DB를 구성할 때 사용하는 SQL이다. 각자 빈 MySQL DB에 아래 순서대로 한 번 적용한다.

- DB: MySQL 8.0.16 이상
- ERD: https://www.erdcloud.com/d/YFPFj4pSgb52EnqyM
- 테이블 12개, FK 17개
- 초기 데이터는 포함하지 않음

## 파일 구성

| 파일 | 내용 |
| --- | --- |
| `01_erdcloud_import.sql` | 테이블, PK, FK, 기본 UNIQUE 생성 |
| `02_mysql_constraints.sql` | 추가 CHECK, 진행 중 필요 중복 방지, 조회 인덱스 생성 |
| `03_auth_tokens.sql` | 인증 토큰 해시, 사용자 연결, 만료·폐기 시각 저장 테이블 생성 |

01 파일은 ERDCloud 가져오기에도 사용할 수 있다. 빈 DB에는 01 → 02 → 03 순서로 적용한다. 기존 01·02 적용을 완료한 개발 DB에는 03만 추가 적용한다.

## 적용 순서

### MySQL Workbench

1. 로컬 MySQL에 접속한다.
2. 빈 개발용 스키마(DB)를 만든다. 이름은 애플리케이션 접속 설정과 맞춘다.
3. 왼쪽 SCHEMAS에서 사용할 스키마를 더블클릭해 기본 스키마로 선택한다.
4. `01_erdcloud_import.sql`을 열어 파일 전체를 실행한다.
5. 오류가 없는지 확인한 뒤 `02_mysql_constraints.sql`도 같은 스키마에서 전체 실행한다.
6. 오류가 없는지 확인한 뒤 `03_auth_tokens.sql`을 같은 스키마에서 전체 실행한다.
7. 아래 확인 쿼리로 결과를 확인한다.

세 SQL 파일에는 DB 생성이나 선택 명령이 없으므로 실행 전에 대상 스키마를 선택해야 한다.

### 터미널

백엔드 프로젝트 최상위에서 실행한다. 아래 `DB계정`, `DB이름`은 각자 로컬 설정으로 바꾼다.

```bash
mysql --default-character-set=utf8mb4 -u DB계정 -p DB이름 < 01_erdcloud_import.sql
```

첫 번째 실행이 성공하면 두 번째 파일을 적용한다. 비밀번호는 각 명령 실행 후 입력한다.

```bash
mysql --default-character-set=utf8mb4 -u DB계정 -p DB이름 < 02_mysql_constraints.sql
```

두 번째 실행이 성공하면 세 번째 파일을 적용한다.

```bash
mysql --default-character-set=utf8mb4 -u DB계정 -p DB이름 < 03_auth_tokens.sql
```

## 적용 확인

대상 스키마를 선택한 상태에서 실행한다.

```sql
SELECT DATABASE();
SHOW TABLES;
SHOW CREATE TABLE needs;
SHOW CREATE TABLE return_feedbacks;
SHOW CREATE TABLE auth_tokens;
```

- 테이블이 12개 생성됐는지 확인한다.
- `needs`: `open_slot` 생성 컬럼, `uq_needs_open_user_category` UNIQUE가 있어야 한다.
- `return_feedbacks`: `uq_return_feedbacks_knock` UNIQUE가 있어야 한다.
- `auth_tokens`: `uq_auth_tokens_token_hash` UNIQUE와 `fk_auth_tokens_user_id` FK가 있어야 한다.
- 각 파일 실행 중 오류가 없었는지 함께 확인한다.

`open_slot`은 진행 중인 필요의 중복을 막는 기술 컬럼이다. 초기 11개 테이블은 ERDCloud의 95개 컬럼에 이 컬럼을 더한 96개 컬럼이며, 인증 토큰 테이블을 추가하면 총 103개 컬럼이다.

## 애플리케이션 설정

dev 환경의 기존 JPA 설정에서 `ddl-auto`를 `validate`로 변경한다.

```yaml
spring:
  jpa:
    hibernate:
      ddl-auto: validate
```

엔티티는 SQL의 테이블명, 컬럼명, 타입에 맞춰 작성한다. 아직 작성하지 않은 엔티티까지 검사해주는 것은 아니며, `validate`가 모든 UNIQUE·CHECK·인덱스를 확인하는 것도 아니다.

- `id`: BIGINT 자동 증가
- `created_at`, `updated_at`: DATETIME(6). 수정 시각 갱신은 JPA Auditing 등에서 처리
- `open_slot`: 엔티티에서 생략하거나 읽기 전용으로 매핑. 직접 INSERT/UPDATE하지 않음
- JSON 컬럼: 사용하는 Hibernate 버전에 맞는 JSON 매핑 적용

프로젝트 루트의 SQL 세 개는 일반 앱 실행 시 자동으로 실행되지 않는다. 개발 DB에는 수동으로 적용하며, Flyway 도입 여부는 별도로 정한다. 통합 테스트에서는 테스트용 MySQL에만 세 SQL을 자동 적용한다.

## 변경 및 재실행

- 01·02는 초기 11개 테이블 구성용이며, 03은 인증 토큰 테이블 추가용이다. 적용이 끝난 파일을 같은 DB에 다시 실행하지 않는다.
- 실행 중 오류가 나면 다음 파일로 넘어가지 않는다. DDL은 앞부분이 이미 적용됐을 수 있으므로 오류 원인과 현재 구조를 먼저 확인한다.
- 기존 데이터가 있는 DB의 초기화가 필요하면 팀과 먼저 확인한다.
- 팀원이 적용한 뒤 구조를 변경할 때는 별도의 변경 SQL을 추가하고 실행 순서를 공유한다.

## 서버에서 처리할 항목

DB 제약과 별개로 다음 항목을 구현한다.

- 조건 종류별 최대 5개 제한
- 같은 필요의 동시 심사 방지, 필요 종료와 심사 결과 저장의 충돌 처리
- 노크의 심사·필요·사용자 및 상품 카테고리 일치 확인
- 돌려보내기 상태 변경·피드백 저장·규칙 생성의 트랜잭션 처리
- 동일 사용자·광고주의 활성 차단 규칙 중복 방지
- 심사 당시 기준 사본 유지, JSON 내부 형식과 값 검사

## 검증 기록

기존 SQL 실행 검증 25개 항목을 통과했다. 실행 서버 버전은 `26.10.0`이며, MySQL 8.0.16 이상을 대상으로 작성했다. 팀에서 사용하는 MySQL 버전과 실제 엔티티 매핑에 대해서는 추가 확인이 필요하다.


## 회원가입 구현 및 테스트

- API: `POST /api/v1/auth/signup`
- 가입 시 MEMBER 사용자와 30일 유효 Bearer 토큰을 생성한다.
- 비밀번호는 PBKDF2 해시로, 인증 토큰은 SHA-256 해시로 저장한다. 원문 비밀번호와 토큰은 로그에 남기지 않는다.
- 회원과 토큰 저장은 하나의 트랜잭션으로 처리한다.
- 토큰 발급과 저장은 구현했으며, Bearer 토큰 인증 필터·로그인·로그아웃·내 정보 조회는 후속 인증·사용자 작업에서 연결한다.

### 테스트 실행

통합 테스트에는 실행 중인 Docker 호환 엔진이 필요하다. Testcontainers가 별도 MySQL 8.4 컨테이너와 `nocknock_test` DB를 생성하므로 로컬 개발 DB의 데이터를 사용하지 않는다. 최초 실행 시 컨테이너 이미지를 다운로드한다.

회원가입 통합 테스트만 실행:

```bash
bash gradlew test --tests '*AuthSignupIntegrationTest'
```

전체 빌드·테스트:

```bash
bash gradlew build
```

- Docker가 없는 경우 통합 테스트를 건너뛰지 않고 실패로 처리한다.
- 테스트 결과는 `build/reports/tests/test/index.html`에서 확인한다.
- 정상 저장, 일반 중복 가입, 실제 DB UNIQUE 위반 처리, 토큰 저장 실패 시 사용자 롤백을 검증한다.
- 일반 앱 실행은 기존 DB 환경 변수 설정을 사용한다. 통합 테스트용 DB 접속 정보는 Testcontainers가 제공한다.
