# DB 초기 설정

로컬 개발용 DB를 구성할 때 사용하는 SQL이다. 각자 빈 MySQL DB에 아래 순서대로 한 번 적용한다.

- DB: MySQL 8.0.16 이상
- ERD: https://www.erdcloud.com/d/YFPFj4pSgb52EnqyM
- 테이블 11개, FK 16개
- 초기 데이터는 포함하지 않음

## 파일 구성

| 파일 | 내용 |
| --- | --- |
| `01_erdcloud_import.sql` | 테이블, PK, FK, 기본 UNIQUE 생성 |
| `02_mysql_constraints.sql` | 추가 CHECK, 진행 중 필요 중복 방지, 조회 인덱스 생성 |

01 파일은 ERDCloud 가져오기에도 사용할 수 있다. 실제 DB에는 02 파일까지 적용해야 한다.

## 적용 순서

### MySQL Workbench

1. 로컬 MySQL에 접속한다.
2. 빈 개발용 스키마(DB)를 만든다. 이름은 애플리케이션 접속 설정과 맞춘다.
3. 왼쪽 SCHEMAS에서 사용할 스키마를 더블클릭해 기본 스키마로 선택한다.
4. `01_erdcloud_import.sql`을 열어 파일 전체를 실행한다.
5. 오류가 없는지 확인한 뒤 `02_mysql_constraints.sql`도 같은 스키마에서 전체 실행한다.
6. 아래 확인 쿼리로 결과를 확인한다.

두 SQL 파일에는 DB 생성이나 선택 명령이 없으므로 실행 전에 대상 스키마를 선택해야 한다.

### 터미널

백엔드 프로젝트 최상위에서 실행한다. 아래 `DB계정`, `DB이름`은 각자 로컬 설정으로 바꾼다.

```bash
mysql --default-character-set=utf8mb4 -u DB계정 -p DB이름 < docs/db/01_erdcloud_import.sql
```

첫 번째 실행이 성공하면 두 번째 파일을 적용한다. 비밀번호는 각 명령 실행 후 입력한다.

```bash
mysql --default-character-set=utf8mb4 -u DB계정 -p DB이름 < docs/db/02_mysql_constraints.sql
```

## 적용 확인

대상 스키마를 선택한 상태에서 실행한다.

```sql
SELECT DATABASE();
SHOW TABLES;
SHOW CREATE TABLE needs;
SHOW CREATE TABLE return_feedbacks;
```

- 테이블이 11개 생성됐는지 확인한다.
- `needs`: `open_slot` 생성 컬럼, `uq_needs_open_user_category` UNIQUE가 있어야 한다.
- `return_feedbacks`: `uq_return_feedbacks_knock` UNIQUE가 있어야 한다.
- 각 파일 실행 중 오류가 없었는지 함께 확인한다.

`open_slot`은 진행 중인 필요의 중복을 막는 기술 컬럼이다. ERDCloud의 95개 컬럼에 이 컬럼이 추가되어 실제 DB에는 96개 컬럼이 생성된다.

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

`docs/db`의 SQL은 앱 실행 시 자동으로 실행되지 않는다. 현재는 수동 초기 설정용이며, Flyway 도입 여부는 별도로 정한다.

## 변경 및 재실행

- 두 파일은 빈 DB의 최초 구성용이다. 이미 테이블이 있는 DB에 그대로 다시 실행하지 않는다.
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
