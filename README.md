# NOCK NOCK 백엔드

로컬 DB 초기 설정과 인증·온보딩·품목 조회 API의 사용 및 검증 안내다.

## 개발 환경

- Java 21
- Spring Boot 4.2.0
- 프로젝트에 포함된 Gradle Wrapper 사용
- 통합 테스트 DB: MySQL 8.4
- 통합 테스트 실행에는 Docker 호환 엔진이 필요하다.
- 스키마 SQL의 CHECK 제약조건에는 MySQL 8.0.16 이상이 필요하다. 실제 품목 통합 검증은 MySQL 8.4를 사용한다.
- ERD: [NOCK NOCK ERD](https://www.erdcloud.com/d/YFPFj4pSgb52EnqyM)

## SQL 파일 구성

| 파일 | 내용 | 적용 시점 |
| --- | --- | --- |
| `01_erdcloud_import.sql` | 기본 테이블, PK, FK, UNIQUE 생성 | 빈 개발 DB에 한 번 |
| `02_mysql_constraints.sql` | CHECK, 진행 중 필요 중복 방지, 조회 인덱스 생성 | 01 적용 후 한 번 |
| `03_auth_tokens.sql` | 인증 토큰 해시·사용자 연결·만료 및 폐기 시각 저장 테이블 생성 | 02 적용 후 한 번 |
| `04_categories_seed.sql` | 품목 4개, 추천 칩 22개, 판별 키워드 15개 입력 | 스키마 적용 후 별도 실행 |

- 01 → 02 → 03 적용 후 테이블은 12개, FK는 17개다.
- 01은 ERDCloud 가져오기에도 사용할 수 있다.
- 01~03은 구조 생성용이며 초기 데이터는 포함하지 않는다.
- 04는 기존 `categories`에 데이터만 넣으며 영구 테이블을 추가하지 않는다.
- 프로젝트 루트의 SQL 파일은 일반 애플리케이션 실행 시 자동 실행되지 않는다.

## 로컬 DB 초기 설정

아래 작업은 로컬 개발 DB를 대상으로 한다. 이미 적용한 구조 생성 SQL을 같은 DB에 다시 실행하지 않는다.

### DB 생성

로컬 MySQL에 접속해 빈 개발 DB를 만든다.

```sql
CREATE DATABASE IF NOT EXISTS nocknock
    CHARACTER SET utf8mb4
    COLLATE utf8mb4_unicode_ci;
```

### MySQL Workbench로 구조 생성

1. 로컬 MySQL에 접속한다.
2. 사용할 스키마를 기본 스키마로 선택한다.
3. `01_erdcloud_import.sql` 전체를 실행한다.
4. 오류가 없으면 `02_mysql_constraints.sql` 전체를 실행한다.
5. 오류가 없으면 `03_auth_tokens.sql` 전체를 실행한다.

01~03에는 DB 선택 명령이 없으므로 실행 전에 대상 스키마를 선택해야 한다.

기존 01·02 적용을 완료한 개발 DB에는 03만 추가 적용한다.

### 터미널로 구조 생성

백엔드 프로젝트 루트에서 실행한다. 아래는 로컬 `root` 계정과 `nocknock` DB를 사용하는 예시다. 접속 정보는 각자 환경에 맞춘다.

```bash
mysql --default-character-set=utf8mb4 -h 127.0.0.1 -P 3306 -u root -p nocknock < 01_erdcloud_import.sql
```

성공을 확인한 뒤 다음 명령을 실행한다.

```bash
mysql --default-character-set=utf8mb4 -h 127.0.0.1 -P 3306 -u root -p nocknock < 02_mysql_constraints.sql
```

성공을 확인한 뒤 세 번째 파일을 적용한다.

```bash
mysql --default-character-set=utf8mb4 -h 127.0.0.1 -P 3306 -u root -p nocknock < 03_auth_tokens.sql
```

비밀번호는 명령 실행 후 입력한다. 명령에 비밀번호 원문을 적지 않는다.

### 구조 확인

```sql
USE nocknock;

SELECT DATABASE();
SHOW TABLES;
SHOW CREATE TABLE categories;
SHOW CREATE TABLE needs;
SHOW CREATE TABLE return_feedbacks;
SHOW CREATE TABLE auth_tokens;
```

- 테이블 12개가 있어야 한다.
- `categories`: 추천 칩과 판별 키워드의 JSON 배열 CHECK가 있어야 한다.
- `needs`: `open_slot` 생성 컬럼과 `uq_needs_open_user_category` UNIQUE가 있어야 한다.
- `return_feedbacks`: `uq_return_feedbacks_knock` UNIQUE가 있어야 한다.
- `auth_tokens`: `uq_auth_tokens_token_hash` UNIQUE와 `fk_auth_tokens_user_id` FK가 있어야 한다.

실행 중 오류가 나면 다음 파일로 넘어가지 않는다. DDL은 앞부분이 이미 적용됐을 수 있으므로 현재 구조부터 확인한다.

기존 데이터가 있는 DB를 초기화하거나 팀원이 적용한 구조를 변경할 때는 별도 변경 SQL과 적용 순서를 관리한다.

## 기존 품목 데이터와 배포 준비 확인

- 애플리케이션은 시작 시 전체 품목을 JPA로 읽고 추천 칩을 검증한다. JSON 매핑 오류나 잘못된 칩이 있으면 시작을 실패시키며 준비 완료 상태로 전환하지 않는다.
- 빈 품목 목록과 빈 추천 칩 배열은 허용한다. 칩 원소는 null일 수 없고, type은 MUST_HAVE/AVOID, order는 1 이상, content는 공백이 아닌 문자열이어야 한다.
- 시드와 문구가 다르더라도 위 형식을 충족하면 허용한다. 시드 불일치 검사는 별도이며 자동으로 덮어쓰지 않는다.
- 배포는 프로세스 실행이나 포트 연결만으로 성공 처리하지 않는다. ApplicationRunner 검증 완료 후의 ApplicationReadyEvent 또는 이에 연동한 readiness 확인 후 트래픽을 전환해야 한다. 검증 실패 시 기존 인스턴스를 유지하고 데이터와 연결 관계를 확인한다.
- 시작 검증은 기동 시점의 데이터에 적용한다. 실행 중 DB를 직접 수정할 때도 위 계약을 지켜야 한다. 기존 데이터의 자동 삭제·수정이나 오류 품목의 조용한 누락은 하지 않는다.

## 품목 초기 데이터

`04_categories_seed.sql`은 현재 품목 API 명세와 NOCK NOCK 기획 데이터를 기준으로 한다.

| 품목 | 추천 칩 | 판별 키워드 |
| --- | ---: | ---: |
| 숏패딩 | 10 | 5 |
| 롱패딩 | 10 | 4 |
| 통학 백팩 | 1 | 3 |
| 독서등 | 1 | 3 |
| 합계 | 22 | 15 |

- 숏패딩·롱패딩에는 필수 추천 칩 6개와 제외 추천 칩 4개가 있다.
- 추천 칩 제공 개수와 사용자가 저장할 수 있는 조건 종류별 최대 5개 제한은 구분한다.
- 통학 백팩의 `14인치 노트북 수납`, 독서등의 `밝기 조절`은 현재 API 예시에 포함된 시연용 값이다. 기획 문서에는 최종 확정이 필요한 항목으로 남아 있다.
- 칩 판정 기준, 검증용 메모, 상품 수는 `categories`에 함께 저장하지 않는다.
- 엑셀의 C1~C4는 원본 식별 코드이며 DB의 숫자 ID와 구분한다.
- 이 파일에는 상품·광고주·사용자·사용자 기준·의뢰 데이터가 포함되지 않는다.

### 시드 실행

01~03 적용을 완료한 뒤 MySQL 명령줄 클라이언트로 파일 전체를 실행한다.

```bash
mysql --default-character-set=utf8mb4 -h 127.0.0.1 -P 3306 -u root -p < 04_categories_seed.sql
```

Apple Silicon Homebrew 환경에서 `mysql` 명령을 찾지 못하면 설치된 바이너리 경로를 지정할 수 있다.

```bash
/opt/homebrew/bin/mysql --default-character-set=utf8mb4 -h 127.0.0.1 -P 3306 -u root -p < 04_categories_seed.sql
```

- 파일 안에 `USE nocknock;`이 있다. 다른 개발 DB에 적용할 경우 이 DB 선택문도 함께 맞춰야 한다.
- 프로시저·임시 테이블 생성과 `categories` 조회·추가·수정 권한이 있는 개발용 계정을 사용한다.
- 프로시저 생성·삭제 DDL이 포함되므로 미완료 작업이 없는 연결에서 실행한다.
- `DELIMITER`, 프로시저 정의, 호출, 삭제까지 파일 전체를 실행한다.
- 애플리케이션의 자동 SQL 초기화 대상으로 등록하지 않는다.
- 다른 데이터 입력 작업이나 다른 시드 실행과 동시에 실행하지 않는다.
- 정상 완료 시 보조 프로시저와 임시 테이블은 정리된다.

### 재실행 규칙

- 기존 품목 ID를 유지하고 없는 품목만 추가한다.
- 기존 JSON이 빈 배열이면 초기 데이터로 보완한다.
- 이미 같은 데이터가 있으면 중복 생성하거나 생성·수정 시각을 변경하지 않는다.
- 빈 배열을 보완한 행의 수정 시각은 갱신한다.
- 기존의 비어 있지 않은 JSON이 다르면 덮어쓰지 않고 중단한다.
- 중복된 품목명이나 예상 밖 품목이 있으면 중단한다.
- 프로시저의 데이터 변경 처리 중 SQL 오류가 발생하면 해당 트랜잭션을 롤백한다.

| 오류 문구 | 의미 |
| --- | --- |
| `Existing category JSON differs` | 기존 JSON이 시드와 다름 |
| `Duplicate category names` | 같은 품목명이 여러 행에 존재 |
| `Unexpected category exists` | 현재 시드에 없는 품목이 존재 |
| `Category seed lock unavailable` | 시드 실행 잠금을 확보하지 못함 |

오류가 발생하면 기존 데이터와 연결 관계를 확인한다. 데이터를 삭제하거나 오류 검사를 제거해서 재실행하지 않는다.

### 데이터 확인

```sql
USE nocknock;

SELECT
    id,
    name,
    JSON_LENGTH(recommended_chips) AS chip_count,
    JSON_LENGTH(classification_keywords) AS keyword_count
FROM categories
ORDER BY id;

SELECT
    COUNT(*) AS category_count,
    SUM(JSON_LENGTH(recommended_chips)) AS total_chip_count,
    SUM(JSON_LENGTH(classification_keywords)) AS total_keyword_count
FROM categories;
```

초기 데이터 적용 결과는 품목 4개·추천 칩 22개·키워드 15개다. 품목 ID는 기존 DB 상태에 따라 달라질 수 있으며, 클라이언트는 API에서 반환한 ID를 사용한다.

## 애플리케이션 설정

IntelliJ의 `NocknockApplication` 실행 설정 등에 개발용 환경 변수를 등록한다.

| 환경 변수 | 내용 |
| --- | --- |
| `SPRING_PROFILES_ACTIVE` | 로컬 개발은 `dev` |
| `DB_URL` | 로컬 MySQL JDBC URL |
| `DB_USERNAME` | 로컬 DB 계정 |
| `DB_PASSWORD` | 로컬 DB 비밀번호 |

로컬 JDBC URL 예시:

```text
jdbc:mysql://localhost:3306/nocknock?serverTimezone=UTC&characterEncoding=UTF-8
```

- dev/prod의 `ddl-auto`는 `validate`, `open-in-view`는 `false`로 유지한다.
- dev에서는 `show-sql: true`, prod에서는 `show-sql: false`를 사용한다.
- `validate`는 모든 UNIQUE·CHECK·인덱스까지 검증하는 기능이 아니다.
- 엔티티의 테이블명·컬럼명·타입은 SQL과 일치시킨다.
- `created_at`, `updated_at`은 DATETIME(6)이며 수정 시각은 JPA Auditing 등에서 관리한다.
- `open_slot`은 자동 생성 컬럼으로 직접 입력하거나 수정하지 않는다.
- 사용하는 Hibernate 버전에 맞는 JSON 매핑을 적용한다.
- 실제 비밀값은 환경 변수로 관리하고 `.env`, `application-local.yml` 등은 Git에서 제외한다.
- 환경 변수 변경 시 팀원에게 공유한다.

## 인증 및 품목 API

| 기능 | 메서드 | 경로 | Bearer 인증 |
| --- | --- | --- | --- |
| 회원가입 | POST | `/api/v1/auth/signup` | 불필요 |
| 로그인 | POST | `/api/v1/auth/login` | 불필요 |
| 로그아웃 | POST | `/api/v1/auth/logout` | 필요 |
| 내 정보 조회 | GET | `/api/v1/users/me` | 필요 |
| 온보딩 완료 | PATCH | `/api/v1/users/me/onboarding` | 필요 |
| 품목 목록 조회 | GET | `/api/v1/categories` | 필요 |

### 공통 응답과 보안

- 일반 JSON API는 `BaseResponse`의 `success`, `code`, `message`, `data` 형식을 사용한다.
- 실제 HTTP 상태와 응답 코드의 상태를 일치시킨다.
- 반환할 데이터가 없는 성공 응답과 일반 오류 응답의 `data`는 `null`이다.
- 조회 결과가 빈 목록이면 해당 목록 필드는 `[]`이다.
- 비밀번호는 PBKDF2 해시로, 인증 토큰은 SHA-256 해시로 저장한다.
- 원문 비밀번호와 토큰은 로그·Git 저장소·이슈·PR 본문에 남기지 않는다.
- 서버 내부 오류와 Stack Trace는 응답에 노출하지 않는다.

## 회원가입

```http
POST /api/v1/auth/signup
Content-Type: application/json
```

```json
{
  "email": "user@example.com",
  "password": "Example123!"
}
```

- MEMBER 사용자를 생성하고 30일 유효 Bearer 토큰을 발급한다.
- 이메일은 앞뒤 공백 제거 후 소문자로 정규화한다.
- 비밀번호는 공백 제거와 대소문자 변환 없이 사용한다.
- 사용자와 토큰 저장은 하나의 트랜잭션으로 처리한다.
- 성공 시 토큰과 사용자 정보를 `data`에 반환한다.

| 상황 | HTTP 상태 | 응답 코드 |
| --- | --- | --- |
| 성공 | 200 | COMMON200 |
| 요청 형식·입력값 오류 | 400 | COMMON400 |
| 이미 가입된 이메일 | 409 | AUTH409 |

## 로그인

```http
POST /api/v1/auth/login
Content-Type: application/json
```

```json
{
  "email": "user@example.com",
  "password": "Example123!"
}
```

예시는 실제 로컬에서 가입한 계정 정보로 바꾼다.

- 이메일은 공백 제거와 소문자 정규화 후 검증한다. 필수·이메일 형식·최대 255자를 검사한다.
- 비밀번호는 필수이며 8~64자를 검증한다. 원문을 변경하지 않고 PasswordEncoder의 `matches()`로 확인한다.
- 성공할 때마다 새로운 30일 유효 토큰을 발급하고 기존 유효 토큰은 유지한다.
- Bearer 토큰 없이 호출할 수 있다. 만료·폐기된 토큰이 헤더에 남아 있어도 계정 정보로 로그인할 수 있다.
- 성공 시 `accessToken`, `tokenType`, `expiresIn`, `expiresAt`, `user`를 반환한다.
- `tokenType`은 `Bearer`, `expiresIn`은 `2592000`초다.
- 사용자 정보에는 비밀번호 해시를, 인증 응답에는 토큰 해시를 포함하지 않는다.

| 상황 | HTTP 상태 | 응답 코드 |
| --- | --- | --- |
| 성공 | 200 | COMMON200 |
| 요청 형식·입력값 오류 | 400 | COMMON400 |
| 이메일·비밀번호 불일치 | 401 | AUTH401 |

없는 이메일과 잘못된 비밀번호는 모두 `이메일이나 비밀번호가 맞지 않습니다.`라는 같은 메시지를 반환한다.

## Bearer 인증 및 내 정보 조회

회원가입 또는 로그인 응답의 `data.accessToken`을 헤더에 전달한다.

```http
GET /api/v1/users/me
Authorization: Bearer {accessToken}
```

- `{accessToken}`을 토큰 원문으로 바꾸며 중괄호는 포함하지 않는다.
- 발급 시점부터 30일이며 만료 시각부터 인증에 사용할 수 없다.
- 서버는 토큰 해시를 DB에서 조회하고 만료·폐기 여부를 확인한다.
- 쿼리 파라미터로 전달한 토큰은 인증에 사용하지 않는다.
- HTTP 세션에 인증 정보를 유지하지 않고 요청마다 검증한다.
- 사용자 ID는 인증 정보에서 가져오므로 요청에 다른 ID를 전달해도 조회 대상이 바뀌지 않는다.

| 응답 필드 | 내용 |
| --- | --- |
| `userId` | 본인 사용자 ID |
| `email` | 이메일 |
| `onboardingCompleted` | 온보딩 완료 여부 |
| `onboardingCompletedAt` | UTC 완료 시각. 미완료 시 null |
| `createdAt` | UTC 가입 시각 |

내 정보에는 비밀번호·비밀번호 해시·토큰 원문·토큰 해시를 포함하지 않는다.

| 상황 | HTTP 상태 | 응답 코드 |
| --- | --- | --- |
| 정상 조회 | 200 | COMMON200 |
| 토큰 누락·형식 오류·미등록·만료·폐기 등 | 401 | COMMON401 |
| 예상하지 못한 서버 오류 | 500 | COMMON500 |

## 로그아웃

```http
POST /api/v1/auth/logout
Authorization: Bearer {accessToken}
```

- 요청 본문 없이 현재 헤더의 토큰만 폐기한다.
- 사용자 ID나 다른 토큰을 본문·쿼리로 전달해 폐기 대상을 변경할 수 없다.
- 토큰 행을 삭제하지 않고 `revoked_at`에 폐기 시각을 기록한다.
- 폐기한 토큰은 이후 인증에 사용할 수 없으며 다른 유효 토큰은 유지한다.
- 브라우저의 토큰 제거와 화면 이동은 프론트엔드에서 처리한다.

성공 응답:

```json
{
  "success": true,
  "code": "COMMON200",
  "message": "요청이 성공적으로 처리되었습니다.",
  "data": null
}
```

정상 로그아웃은 `200 / COMMON200`이다. 토큰 누락·형식 오류·미등록·만료·폐기는 `401 / COMMON401`이며 이미 폐기한 토큰으로 반복 로그아웃해도 401을 반환한다.

## 온보딩 완료

```http
PATCH /api/v1/users/me/onboarding
Authorization: Bearer {accessToken}
```

- 요청 본문 없이 인증된 사용자 본인의 완료 시각을 기록한다.
- 사용자 ID와 완료 시각은 요청값으로 받지 않는다.
- 서버 Clock의 UTC 시각을 마이크로초 단위로 기존 `users.onboarding_completed_at`에 저장한다.
- 최초 완료 시각을 유지하며 같은 사용자의 동시 요청은 사용자 행 잠금으로 순서대로 처리한다.
- 응답은 기존 UserResponse이며 내 정보 조회에서도 같은 상태와 시각을 반환한다.
- 화면 표시 여부와 홈 이동은 프론트엔드에서 처리한다.

| 상황 | HTTP 상태 | 응답 코드 |
| --- | --- | --- |
| 최초 완료·반복 호출 | 200 | COMMON200 |
| 인증 실패 | 401 | COMMON401 |
| 예상하지 못한 서버 오류 | 500 | COMMON500 |

`onboarding_completed_at`은 `@JdbcTypeCode(SqlTypes.LOCAL_DATE_TIME)`으로 매핑한다. UTC LocalDateTime을 DATETIME(6)에 그대로 저장하며 JDBC 직접 조회로 저장 값을 검증한다.

## 품목 목록 조회

```http
GET /api/v1/categories
Authorization: Bearer {accessToken}
```

요청 본문과 필수 쿼리 파라미터는 없다.

| 응답 필드 | 내용 |
| --- | --- |
| `data.categories` | 품목 목록. 없으면 [] |
| `categories[].categoryId` | DB의 숫자형 품목 ID |
| `categories[].name` | 품목명 |
| `categories[].recommendedChips` | 추천 칩 배열 |
| `recommendedChips[].type` | MUST_HAVE 또는 AVOID |
| `recommendedChips[].order` | 같은 종류 내 표시 순서 |
| `recommendedChips[].content` | 추천 조건 문구 |

- 품목은 ID 오름차순으로 반환한다.
- 추천 칩은 MUST_HAVE, AVOID 순으로 묶고 각 종류 안에서 order 오름차순으로 반환한다.
- 상품이 없는 품목도 반환한다.
- `classification_keywords`, 내부 판정 기준, 생성·수정 시각은 응답에 포함하지 않는다.
- 조회는 `@Transactional(readOnly = true)`로 처리한다.
- 판별 키워드 적재와 품목 판별 API 구현은 별개이며, 이 API는 목록 조회만 담당한다.

| 상황 | HTTP 상태 | 응답 코드 |
| --- | --- | --- |
| 정상 조회·빈 목록 | 200 | COMMON200 |
| 인증 실패 | 401 | COMMON401 |
| 예상하지 못한 서버 오류 | 500 | COMMON500 |

명세: [품목 목록 조회 API](https://app.notion.com/p/57ee77d836cb82ac875c016d81f3d779)

## Swagger에서 사용하기

DB 환경 변수를 설정하고 `dev` 프로필로 `NocknockApplication`을 실행한다.

```text
http://localhost:8080/swagger-ui/index.html
```

### 로그인 및 내 정보

1. 계정이 없다면 회원가입한다.
2. 로그인 API에 이메일과 비밀번호를 입력한다.
3. 응답의 `data.accessToken`을 복사한다.
4. `Authorize`에 토큰 원문만 입력한다. Bearer 접두사는 자동으로 붙는다.
5. 내 정보 조회에서 본인 정보가 반환되는지 확인한다.

### 온보딩

1. 미완료 사용자의 토큰으로 내 정보를 조회한다.
2. 본문 없이 온보딩 완료 API를 호출한다.
3. `onboardingCompleted: true`와 UTC 완료 시각을 확인한다.
4. 내 정보 조회와 반복 완료 호출에서도 최초 시각이 유지되는지 확인한다.

### 품목

1. 로컬 DB에 04 시드를 적용한다.
2. 로그인 토큰을 Authorize에 등록한다.
3. `GET /api/v1/categories`를 호출한다.
4. 품목 4개와 추천 칩 합계 22개를 확인한다.
5. 상품이 없는 품목도 포함되고 판별 키워드는 응답에 없는지 확인한다.
6. 인증 값을 제거하고 다시 호출하면 `401 / COMMON401`인지 확인한다.

### 로그아웃과 다른 토큰 유지

1. 같은 계정으로 두 번 로그인해 토큰 A와 B를 받는다.
2. A로 내 정보 조회가 성공하는지 확인한다.
3. A로 로그아웃 API를 호출해 `200 / COMMON200`, `data: null`을 확인한다.
4. A를 유지한 채 내 정보를 조회하면 `401 / COMMON401`이어야 한다.
5. B로 바꾸면 내 정보 조회가 성공해야 한다.

Swagger Authorize 창의 `Logout`은 화면에 저장한 인증 값을 제거한다. 서버 토큰 폐기는 로그아웃 API로 처리한다.

`prod` 프로필에서는 Swagger UI와 API 문서를 비활성화한다.

## 테스트 실행

통합 테스트는 실행 중인 Docker 호환 엔진을 사용한다. Testcontainers가 별도 MySQL 8.4 컨테이너를 생성하며 로컬 개발 DB 데이터를 사용하지 않는다. 최초 실행 시 이미지를 다운로드한다.

| 테스트 클래스 | 테스트 DB |
| --- | --- |
| `AuthSignupIntegrationTest` | `nocknock_test` |
| `AuthTokenAuthenticationIntegrationTest` | `nocknock_token_test` |
| `AuthLoginLogoutIntegrationTest` | `nocknock_login_logout_test` |
| `UserOnboardingIntegrationTest` | `nocknock_onboarding_test` |
| `CategoryIntegrationTest` | `nocknock_category_test` |

위 테스트는 01~03을 테스트 DB에 적용하고 JPA 매핑을 검증한다. `processTestResources`는 01~04를 `db` 리소스로 복사하지만 04는 일반 스키마 초기화에 등록하지 않는다.

### 인증·온보딩 통합 테스트

각 명령은 프로젝트 루트에서 실행한다.

```bash
bash gradlew test --tests '*AuthSignupIntegrationTest'
```

정상 가입, 비밀번호·토큰 해시 저장, 중복 가입, 실제 UNIQUE 위반, 토큰 저장 실패 시 사용자 저장 롤백을 검증한다.

```bash
bash gradlew test --tests '*AuthTokenAuthenticationIntegrationTest'
```

실제 가입 토큰으로 본인 조회, 만료 경계, DB에 저장한 폐기 상태, 변조 토큰과 쿼리 전달 토큰의 인증 차단을 검증한다.

```bash
bash gradlew test --tests '*AuthLoginLogoutIntegrationTest'
```

실제 비밀번호 검증, 새 토큰과 30일 유효기간, DB 토큰 해시, 현재 토큰 폐기, 다른 토큰 유지, 동일한 로그인 실패 응답, 실패 시 추가 저장 없음, 폐기 토큰이 남은 재로그인, 만료·쿼리 토큰의 로그아웃 차단을 검증한다.

```bash
bash gradlew test --tests '*UserOnboardingIntegrationTest'
```

실제 MySQL 완료 시각 저장·재조회, UTC·마이크로초 값, 반복 호출 시 최초 시각 유지, 본인 처리, 인증 실패 시 상태 유지, 동시 요청과 실제 행 잠금, 응답의 민감 정보 제외를 검증한다.

토큰 인증·로그인·로그아웃·온보딩 통합 테스트는 Clock을 제어하고 실제 인증 필터·서비스·Repository·비밀번호 검증·토큰 생성 및 해시 변환을 사용한다.

### 품목 서비스·컨트롤러 테스트

```bash
bash gradlew test --tests '*CategoryServiceTest' --tests '*CategoryControllerTest' --tests '*CategoryDataValidatorTest'
```

- 시작 검증: 빈 DB·빈 칩·정상 칩 허용, null 원소·잘못된 필드·JSON 매핑 실패 시 기동 차단
- 서비스: 빈 목록, 칩 종류·순서 정렬, 원래 칩 목록 유지, 추천 칩이 없는 품목 포함
- 컨트롤러: 응답 구조, 내부 필드 제외, 빈 배열, 인증 실패, 내부 오류의 공통 응답 처리

### 품목 MySQL 통합 테스트

```bash
bash gradlew test --tests '*CategoryIntegrationTest'
```

다음을 검증한다.

- MySQL JSON을 추천 칩 record·enum과 키워드 목록으로 매핑
- 빈 JSON 배열을 빈 Java 목록으로 매핑
- 실제 가입 토큰을 통한 품목 조회와 칩 정렬
- 상품이 0개인 상태에서도 시드 품목 4개 반환
- 품목이 없으면 빈 배열 반환, 토큰이 없으면 401 반환
- 시드 결과의 품목 4개·추천 칩 22개·키워드 15개
- 재실행 시 품목 ID·JSON·생성/수정 시각·상품 연결 유지
- 기존 빈 배열 보완 시 품목 ID 유지
- 기존 JSON 불일치·중복 품목명·예상 밖 품목이 있으면 중단하고 데이터 유지

품목 통합 테스트는 실제 인증 필터·서비스·Repository·MySQL을 사용한다. 04 파일에서 DB 선택문만 테스트 DB 이름으로 바꾸고 컨테이너 안의 MySQL 명령줄 클라이언트로 전체 실행한다. DELIMITER와 프로시저를 테스트 코드에서 임의로 분할하지 않는다.

### 공통 검증 방식

- 통합 테스트 전체를 `@Transactional`로 감싸지 않는다. API 트랜잭션이 끝난 뒤 DB를 다시 조회한다.
- 동시 요청 테스트는 제한 시간을 설정하고 작업 스레드와 DB 연결을 정리한다.
- 통합 테스트의 요청·응답 자동 출력은 비활성화한다.
- 일반 앱은 기존 DB 환경 변수를 사용하고 통합 테스트 DB 접속 정보는 Testcontainers가 제공한다.
- 운영 환경 Swagger 비활성화는 별도 테스트로 검증한다.

### 전체 빌드 및 테스트

```bash
bash gradlew build
```

- Docker가 없으면 MySQL 통합 테스트를 건너뛰지 않고 실패로 처리한다.
- CI는 Java 21에서 `./gradlew build`를 실행하며 `-x test`를 사용하지 않는다.
- 결과는 `build/reports/tests/test/index.html`에서 확인한다.
- 실제 Gemini 호출 시나리오는 `RUN_GEMINI_REVIEW_TEST=true`일 때 실행하도록 되어 있어 기본 빌드에서는 해당 테스트가 건너뛰어진다.

## DB 제약 외 서버 처리 항목

- 조건 종류별 최대 5개 제한
- 같은 필요의 동시 심사 방지와 필요 종료·결과 저장의 충돌 처리
- 노크의 심사·필요·사용자·상품 카테고리 일치 확인
- 돌려보내기 상태 변경·피드백 저장·규칙 생성의 트랜잭션 처리
- 동일 사용자·광고주의 활성 차단 규칙 중복 방지
- 심사 당시 기준 사본 유지와 JSON 내부 값 검사

위 항목의 구현 여부는 각 기능 이슈에서 관리한다.
