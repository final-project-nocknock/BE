# DB 초기 설정

로컬 개발용 DB를 구성할 때 사용하는 SQL이다. 각자 빈 MySQL DB에 아래 순서대로 한 번 적용한다.

- DB: MySQL 8.0.16 이상
- ERD: [NOCK NOCK ERD](https://www.erdcloud.com/d/YFPFj4pSgb52EnqyM)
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

dev 환경의 JPA 설정은 다음과 같이 유지한다.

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

## 인증 API

| 기능 | 메서드 | 경로 | Bearer 인증 |
| --- | --- | --- | --- |
| 회원가입 | POST | `/api/v1/auth/signup` | 불필요 |
| 로그인 | POST | `/api/v1/auth/login` | 불필요 |
| 로그아웃 | POST | `/api/v1/auth/logout` | 필요 |
| 내 정보 조회 | GET | `/api/v1/users/me` | 필요 |
| 온보딩 완료 | PATCH | `/api/v1/users/me/onboarding` | 필요 |

- 회원가입, 로그인, 토큰 발급·저장, Bearer 인증, 로그아웃, 내 정보 조회 및 온보딩 완료 API를 구현했다.
- 비밀번호는 PBKDF2 해시로, 인증 토큰은 SHA-256 해시로 저장한다.
- 원문 비밀번호와 토큰은 로그, Git 저장소, 이슈 및 PR 본문에 남기지 않는다.

### 공통 응답

일반 JSON 응답은 `BaseResponse`의 `success`, `code`, `message`, `data` 형식을 사용한다.

- 실제 HTTP 상태와 응답 코드의 상태를 일치시킨다.
- 반환할 데이터가 없거나 오류가 발생하면 `data`는 `null`이다.
- 서버 내부 오류와 Stack Trace는 응답에 노출하지 않는다.

## 회원가입

```http
POST /api/v1/auth/signup
Content-Type: application/json
```

요청 예시:

```json
{
  "email": "user@example.com",
  "password": "Example123!"
}
```

- MEMBER 사용자를 생성하고 30일 유효 Bearer 토큰을 발급한다.
- 이메일은 앞뒤 공백을 제거하고 소문자로 정규화한다.
- 비밀번호는 공백 제거 및 대소문자 변환 없이 사용한다.
- 회원과 토큰 저장은 하나의 트랜잭션으로 처리한다.
- 성공 시 토큰과 사용자 정보를 `data`에 반환한다.

| 상황 | HTTP 상태 | 응답 코드 |
| --- | --- | --- |
| 회원가입 성공 | `200` | `COMMON200` |
| 요청 형식·입력값 오류 | `400` | `COMMON400` |
| 이미 가입된 이메일 | `409` | `AUTH409` |

## 로그인

```http
POST /api/v1/auth/login
Content-Type: application/json
```

요청 예시:

```json
{
  "email": "user@example.com",
  "password": "Example123!"
}
```

예시 값은 실제 로컬에서 가입한 계정 정보로 바꾼다.

- 이메일은 회원가입과 동일하게 앞뒤 공백 제거 후 소문자로 정규화한다.
- 이메일은 필수이며 올바른 이메일 형식과 최대 255자 제한을 검증한다.
- 비밀번호는 필수이며 현재 회원가입 정책과 동일하게 8~64자를 검증한다.
- 비밀번호 원문을 변경하지 않고 기존 PasswordEncoder의 `matches()`로 검증한다.
- 로그인 성공 시 기존 사용자에게 새로운 30일 유효 토큰을 발급한다.
- 로그인마다 별도의 토큰을 발급하며 기존의 유효 토큰은 유지한다.
- 로그인 API는 Bearer 토큰 없이 호출할 수 있다.
- Authorization 헤더에 만료되거나 폐기된 토큰이 남아 있어도 이메일·비밀번호로 로그인할 수 있다.

성공 응답의 `data`에는 다음 필드를 포함한다.

| 필드 | 설명 |
| --- | --- |
| `accessToken` | 발급한 토큰 원문 |
| `tokenType` | `Bearer` |
| `expiresIn` | 유효기간(초), `2592000` |
| `expiresAt` | 만료 시각(UTC) |
| `user` | 기존 UserResponse 형식의 사용자 정보 |

사용자 정보에는 비밀번호와 비밀번호 해시를 포함하지 않으며, 인증 응답에 토큰 해시를 포함하지 않는다.

| 상황 | HTTP 상태 | 응답 코드 |
| --- | --- | --- |
| 로그인 성공 | `200` | `COMMON200` |
| 요청 형식·입력값 오류 | `400` | `COMMON400` |
| 이메일·비밀번호 불일치 | `401` | `AUTH401` |

이메일이 없거나 비밀번호가 일치하지 않는 경우 모두 다음 메시지를 반환한다.

```text
이메일이나 비밀번호가 맞지 않습니다.
```

## Bearer 인증 및 내 정보 조회

### 인증 방법

회원가입 또는 로그인 응답의 `data.accessToken`을 사용한다. 인증이 필요한 API를 호출할 때 다음 HTTP 요청 헤더를 전달한다.

```http
Authorization: Bearer {accessToken}
```

`{accessToken}`은 발급받은 실제 토큰으로 바꾼다. 중괄호는 포함하지 않는다.

- 토큰 유효기간은 발급 시점부터 30일이다.
- 만료 시각에 도달한 토큰과 폐기된 토큰은 인증에 사용할 수 없다.
- 서버는 전달받은 토큰을 해시로 변환한 뒤 DB에서 조회하고 만료·폐기 여부를 확인한다.
- 인증에는 Authorization 헤더를 사용한다. 쿼리 파라미터로 전달한 토큰은 인증에 사용하지 않는다.
- HTTP 세션에 인증 정보를 유지하지 않으며 요청마다 토큰을 검증한다.

### 내 정보 조회

```http
GET /api/v1/users/me
Authorization: Bearer {accessToken}
```

인증된 사용자 본인의 정보를 반환한다. 사용자 ID는 인증 정보에서 가져오며, 요청에 다른 사용자 ID를 전달해도 조회 대상을 변경할 수 없다.

| 필드 | 설명 |
| --- | --- |
| `userId` | 사용자 ID |
| `email` | 이메일 |
| `onboardingCompleted` | 온보딩 완료 여부 |
| `onboardingCompletedAt` | 온보딩 완료 시각. 미완료 시 `null` |
| `createdAt` | 가입 시각 |

내 정보 응답에는 비밀번호, 비밀번호 해시, 토큰 원문 및 토큰 해시를 포함하지 않는다.

| 상황 | HTTP 상태 | 응답 코드 |
| --- | --- | --- |
| 정상 조회 | `200` | `COMMON200` |
| 토큰 누락·형식 오류·미등록·만료·폐기 등 인증 실패 | `401` | `COMMON401` |
| 인증 처리 중 예상하지 못한 서버 오류 | `500` | `COMMON500` |

## 로그아웃

```http
POST /api/v1/auth/logout
Authorization: Bearer {accessToken}
```

요청 본문은 필요하지 않다.

- Authorization 헤더에 담긴 현재 토큰만 폐기한다.
- 사용자 ID나 별도의 토큰을 요청 본문·쿼리로 지정하여 폐기 대상을 변경할 수 없다.
- 토큰 행을 삭제하지 않고 `revoked_at`에 폐기 시각을 기록한다.
- 폐기한 토큰은 이후 인증에 사용할 수 없다.
- 같은 사용자의 다른 유효 토큰은 유지한다.
- 브라우저의 토큰 삭제와 시작 화면 이동은 프론트엔드에서 처리한다.

| 상황 | HTTP 상태 | 응답 코드 |
| --- | --- | --- |
| 로그아웃 성공 | `200` | `COMMON200` |
| 토큰 누락·형식 오류·미등록·만료·폐기 | `401` | `COMMON401` |

성공 응답:

```json
{
  "success": true,
  "code": "COMMON200",
  "message": "요청이 성공적으로 처리되었습니다.",
  "data": null
}
```

이미 폐기된 토큰으로 다시 로그아웃하면 `401 / COMMON401`을 반환한다.

## 온보딩 완료

기능명세의 U-2 온보딩 완료 기록을 처리한다.

```http
PATCH /api/v1/users/me/onboarding
Authorization: Bearer {accessToken}
```

요청 본문은 필요하지 않다.

- 인증된 사용자 본인의 온보딩 완료 시각을 기록한다.
- 사용자 ID와 완료 시각은 요청값으로 받지 않는다.
- 서버 Clock을 사용해 UTC 기준 시각을 계산한다.
- 기존 `users.onboarding_completed_at` 컬럼에 마이크로초 단위로 저장한다.
- 최초 완료 시각을 기록하고 반복 호출 시 기존 시각을 유지한다.
- 같은 사용자의 동시 완료 요청은 트랜잭션과 사용자 행 잠금으로 순서대로 처리한다.
- 완료 응답에는 기존 UserResponse를 사용한다.
- 온보딩 화면 표시 여부와 홈 이동은 프론트엔드에서 처리한다.

| 상황 | HTTP 상태 | 응답 코드 |
| --- | --- | --- |
| 최초 완료 | `200` | `COMMON200` |
| 반복 완료 요청 | `200` | `COMMON200` |
| 토큰 누락·형식 오류·미등록·만료·폐기 등 인증 실패 | `401` | `COMMON401` |
| 예상하지 못한 서버 오류 | `500` | `COMMON500` |

성공 응답 예시:

```json
{
  "success": true,
  "code": "COMMON200",
  "message": "요청이 성공적으로 처리되었습니다.",
  "data": {
    "userId": 1,
    "email": "user@example.com",
    "onboardingCompleted": true,
    "onboardingCompletedAt": "2026-12-21T03:01:00.123456Z",
    "createdAt": "2026-12-21T03:00:00.123456Z"
  }
}
```

완료 후 내 정보 조회에서도 `onboardingCompleted: true`와 같은 완료 시각을 반환한다.

`onboarding_completed_at`은 `@JdbcTypeCode(SqlTypes.LOCAL_DATE_TIME)`으로 매핑한다. 계산한 UTC LocalDateTime을 DATETIME(6)에 그대로 저장하고, JDBC 직접 조회로 실제 저장 값까지 검증한다.

## Swagger에서 사용하기

기존 DB 환경 변수를 설정하고 `dev` 프로필로 애플리케이션을 실행한다.

접속 주소:

```text
http://localhost:8080/swagger-ui/index.html
```

### 로그인 및 내 정보 조회

1. 계정이 없다면 `POST /api/v1/auth/signup`으로 가입한다.
2. `POST /api/v1/auth/login`에 가입한 이메일·비밀번호를 입력한다.
3. 응답의 `data.accessToken` 값을 복사한다.
4. Swagger의 `Authorize` 버튼을 누른다.
5. 토큰 값만 입력한다. `Bearer ` 접두사는 Swagger가 자동으로 붙인다.
6. `GET /api/v1/users/me`를 호출해 본인 정보가 반환되는지 확인한다.

### 온보딩 완료 확인

1. 온보딩 미완료 계정의 토큰을 Authorize에 입력한다.
2. 내 정보 조회에서 `onboardingCompleted: false`인지 확인한다.
3. 요청 본문 없이 `PATCH /api/v1/users/me/onboarding`을 호출한다.
4. `onboardingCompleted: true`와 서버의 UTC 완료 시각이 반환되는지 확인한다.
5. 내 정보 조회에서도 같은 완료 상태와 시각이 반환되는지 확인한다.
6. 완료 API를 다시 호출해 최초 완료 시각이 유지되는지 확인한다.

### 로그아웃 및 다른 토큰 유지 확인

1. 같은 계정으로 두 번 로그인해 토큰 A와 토큰 B를 받는다.
2. Authorize에 토큰 A를 입력한다.
3. 내 정보 조회가 성공하는지 확인한다.
4. `POST /api/v1/auth/logout`을 호출한다.
5. `200 / COMMON200`, `data: null`인지 확인한다.
6. 토큰 A를 유지한 상태로 내 정보 조회를 다시 호출한다.
7. `401 / COMMON401`인지 확인한다.
8. Authorize 값을 토큰 B로 바꾼다.
9. 내 정보 조회가 다시 성공하는지 확인한다.

Swagger의 Authorize 창에 있는 `Logout` 버튼은 Swagger에 저장한 인증 값을 제거한다. 서버 토큰 폐기는 `POST /api/v1/auth/logout` API를 호출해야 한다.

운영 환경인 `prod` 프로필에서는 Swagger UI와 API 문서를 비활성화한다.

## 테스트 실행

통합 테스트에는 실행 중인 Docker 호환 엔진이 필요하다. Testcontainers가 별도 MySQL 8.4 컨테이너를 생성하므로 로컬 개발 DB의 데이터를 사용하지 않는다. 최초 실행 시 컨테이너 이미지를 다운로드한다.

| 테스트 클래스 | 테스트 DB |
| --- | --- |
| `AuthSignupIntegrationTest` | `nocknock_test` |
| `AuthTokenAuthenticationIntegrationTest` | `nocknock_token_test` |
| `AuthLoginLogoutIntegrationTest` | `nocknock_login_logout_test` |
| `UserOnboardingIntegrationTest` | `nocknock_onboarding_test` |

프로젝트 루트의 SQL 세 개를 테스트 DB에 자동 적용한 뒤 JPA 매핑을 검증한다.

### 회원가입 통합 테스트

```bash
bash gradlew test --tests '*AuthSignupIntegrationTest'
```

다음을 검증한다.

- 정상 회원가입과 비밀번호·토큰 해시 저장
- 일반 중복 가입 처리
- 실제 DB UNIQUE 위반 처리
- 토큰 저장 실패 시 사용자 저장 롤백

### Bearer 인증 통합 테스트

```bash
bash gradlew test --tests '*AuthTokenAuthenticationIntegrationTest'
```

다음을 검증한다.

- 회원가입 → 토큰 발급 → 내 정보 조회
- 인증된 사용자 본인의 정보 반환
- 만료 직전 인증 성공 및 만료 시각부터 인증 차단
- DB에 폐기 상태를 저장한 토큰 차단
- 변조 토큰 차단
- Authorization 헤더가 없거나 쿼리로만 전달한 토큰의 인증 실패
- 내 정보 응답의 비밀번호 해시·토큰 관련 값 제외

### 로그인·로그아웃 통합 테스트

```bash
bash gradlew test --tests '*AuthLoginLogoutIntegrationTest'
```

다음을 검증한다.

- 실제 비밀번호 검증 후 새 토큰 발급 및 내 정보 조회
- 로그인 토큰의 DB 해시 저장과 30일 유효기간
- 로그아웃 API 호출 후 DB의 폐기 시각 저장
- 폐기된 토큰의 내 정보 조회 및 반복 로그아웃 차단
- 같은 사용자의 다른 로그인 토큰과 가입 토큰 유지
- 없는 이메일·잘못된 비밀번호에 동일한 로그인 실패 응답 반환
- 로그인 실패 시 새 사용자·토큰 생성 없음
- 폐기된 토큰이 헤더에 남아 있는 상태에서 재로그인
- 만료 시각에 도달한 토큰의 로그아웃 차단
- Authorization 헤더 없이 쿼리로만 토큰을 전달한 로그아웃 차단

### 온보딩 통합 테스트

```bash
bash gradlew test --tests '*UserOnboardingIntegrationTest'
```

다음 항목을 검증한다.

- 회원가입 시 발급한 토큰으로 온보딩 완료 API를 호출한다.
- 완료 시각이 MySQL에 저장되고 별도 요청의 내 정보 조회에서 같은 값을 반환한다.
- JDBC 직접 조회에서도 UTC·마이크로초 기준의 실제 DB 값이 일치한다.
- 반복 호출 시 최초 완료 시각과 기존 수정 시각을 유지한다.
- 요청에 다른 사용자 ID나 완료 시각을 전달해도 인증된 사용자 본인만 처리한다.
- 토큰 누락·잘못된 형식·미등록·만료·폐기·쿼리 전달의 6가지 인증 실패 상황에서 사용자 상태가 변경되지 않는다.
- 서로 다른 서버 시각을 사용하는 동시 요청이 모두 최초 완료 시각을 반환한다.
- 별도 DB 연결로 MySQL의 실제 사용자 행 잠금을 확인한다.
- 완료 응답에 비밀번호·비밀번호 해시·토큰 정보가 포함되지 않는다.

통합 테스트는 Clock만 제어하고 실제 인증 필터·서비스·Repository와 MySQL을 사용한다.

테스트 클래스에는 전체 요청을 감싸는 `@Transactional`을 적용하지 않는다. API 요청의 트랜잭션 종료 후 DB를 새로 조회해 저장 결과를 확인한다.

동시 요청 테스트는 래치로 요청 순서를 제어하고 제한 시간을 설정한다. 테스트 종료 시 작업 스레드와 DB 연결을 정리한다.

통합 테스트의 요청·응답 자동 출력은 비활성화해 원문 토큰이 출력되지 않도록 한다.

토큰 인증·로그인·로그아웃·온보딩 통합 테스트는 Clock만 제어한다. 인증 필터·서비스·Repository·비밀번호 검증·토큰 생성과 해시 변환은 실제 구현을 사용한다.

테스트 클래스에는 전체 요청을 감싸는 `@Transactional`을 적용하지 않는다. API 요청의 트랜잭션 종료 후 DB를 다시 조회해 저장 결과를 확인한다.

### 전체 빌드 및 테스트

```bash
bash gradlew build
```

- Docker가 없는 경우 통합 테스트를 건너뛰지 않고 실패로 처리한다.
- 테스트 결과는 `build/reports/tests/test/index.html`에서 확인한다.
- 일반 앱 실행은 기존 DB 환경 변수 설정을 사용한다.
- 통합 테스트용 DB 접속 정보는 Testcontainers가 제공한다.
- 통합 테스트의 요청·응답 자동 출력은 비활성화한다.
- 요청 검증, 서비스 처리, 인증 필터, API 보안 설정, Swagger 문서 및 운영 환경 문서 비활성화는 별도 테스트로 검증한다.
