# 상품·광고주 시드

## 기준 자료

- [NOCK NOCK 더미 상품 데이터](https://app.notion.com/p/5f9e77d836cb82269f5901dcf43bd26a)
- 원문 확인일: 2026-12-22
- 확인 시점의 원문 상태: 작성 중
- 대상: 광고주 6곳, 숏패딩 상품 12개

상품 특징은 원본 순서대로 8개의 문자열을 JSON 배열로 저장한다.

사진 URL은 현재 원문에 없어 `NULL`로 저장한다. 하프문 후드 다운의 발수 정보는 의도적으로 비워 둔다.

정답지, 판정 결과, 시연 계정, 사용자 기준, 의뢰, 심사, 지원서는 이 시드에 넣지 않는다.

## 파일 구성

| 파일 | 역할 |
| --- | --- |
| `05_products_advertisers_seed.sql` | 광고주와 상품 적재 |
| `ProductSeedIntegrationTest.java` | 별도 MySQL 컨테이너에서 시드 검증 |
| `docs/db/PRODUCT_SEED.md` | 실행 및 충돌 처리 안내 |

SQL 파일은 백엔드 프로젝트 루트에 둔다.

테스트 파일 경로는 다음과 같다.

```text
src/test/java/com/nocknock/domain/product/repository/ProductSeedIntegrationTest.java
```

## 적재 데이터

### 광고주 및 상품 매핑

| 광고주 ID | 광고주 | 상품 ID |
| --- | --- | --- |
| 1 | 오브넬 | 1, 8 |
| 2 | 노스폴드 | 2, 9 |
| 3 | 서릿결 | 3, 7 |
| 4 | 하이버노 | 4, 10 |
| 5 | 카르델 | 5, 11 |
| 6 | 브루엔 | 6, 12 |

### 상품 목록

| 상품 ID | 상품명 | 가격 |
| --- | --- | --- |
| 1 | 하프문 후드 다운 | 198,000원 |
| 2 | 리브 스탠드 다운 | 168,000원 |
| 3 | 울 칼라 다운 | 185,000원 |
| 4 | 글로시 볼륨 다운 | 159,000원 |
| 5 | 퍼 후드 다운 | 205,000원 |
| 6 | 백 프린트 숏 다운 | 179,000원 |
| 7 | 와펜 후드 다운 | 139,000원 |
| 8 | 서클 퀼팅 다운 | 229,000원 |
| 9 | 익스페디션 후드 다운 | 289,000원 |
| 10 | 매트 하이넥 다운 | 249,000원 |
| 11 | 리버시블 다운 | 268,000원 |
| 12 | 테크 셸 다운 | 319,000원 |

모든 상품은 실제 DB에서 이름이 `숏패딩`인 품목에 연결한다. 품목 ID가 `1`이라고 가정하지 않는다.

상품 특징의 순서는 다음과 같다.

1. 충전재
2. 기장
3. 후드
4. 로고
5. 색상
6. 무게
7. 겉감
8. 세탁 방법

각 요소는 `충전재: 거위 솜털 80% · 깃털 20%`와 같은 문자열이다.

## 실행 전 확인

1. MySQL 8.0.16 이상을 사용한다.
2. 기존 `01~04` SQL을 적용한다.
3. 접속한 DB가 적재 대상인지 확인한다.
4. 진행 중인 트랜잭션을 먼저 커밋하거나 롤백한다.
5. 기존 데이터가 있는 DB는 백업하고 ID 사용 여부를 확인한다.
6. 실행 계정의 프로시저 생성·호출·삭제 권한과 임시 테이블 생성 및 대상 테이블 접근 권한을 확인한다.
    - 생성: `CREATE ROUTINE`
    - 호출: `EXECUTE`
    - 삭제: 해당 프로시저의 `ALTER ROUTINE`
    - 임시 테이블 생성: `CREATE TEMPORARY TABLES`
    - 데이터 조회·적재: 대상 테이블의 필요한 권한
    - 재실행 계정이 다른 경우에도 남아 있는 프로시저를 삭제할 수 있는지 확인한다.
7. 별도 연결에서 실행하고 다른 시드나 상품·광고주 쓰기 작업과 동시에 실행하지 않는다.

이 파일은 애플리케이션 자동 초기화 스크립트로 등록하지 않는다.

## 실행 방법

### 터미널

백엔드 프로젝트 루트에서 실행한다.

아래의 `실제DB계정`, `실제DB이름`은 실행 환경에 맞게 변경한다. 비밀번호는 명령 실행 후 입력한다.

```bash
mysql --default-character-set=utf8mb4 -u 실제DB계정 -p 실제DB이름 < 05_products_advertisers_seed.sql
```

오류를 무시하고 계속 실행하는 `--force` 옵션은 사용하지 않는다.

### MySQL Workbench

1. 개발 DB에 접속한다.
2. 사용할 스키마를 선택한다.
3. 다음 쿼리로 대상 DB를 확인한다.

```sql
SELECT DATABASE();
```

4. `05_products_advertisers_seed.sql`을 연다.
5. 파일 전체를 실행한다.
6. 오류 여부와 적재 결과를 확인한다.

프로시저와 `DELIMITER`를 사용하는 파일이므로 INSERT 일부만 선택해서 실행하지 않는다.

## 재실행 및 충돌 처리

### 동일한 데이터로 재실행

- 기존 광고주와 상품을 중복 삽입하지 않는다.
- 기존 행의 생성·수정 시각을 변경하지 않는다.
- 동일 시드에서 누락된 행은 보완한다.

### 품목 확인

이름이 `숏패딩`인 품목이 정확히 하나 있어야 한다.

해당 품목이 없거나 같은 이름의 품목이 여러 개면 광고주·상품 적재를 중단한다.

### 기존 데이터 충돌

다음 경우에는 오류로 중단하며 기존 데이터를 덮어쓰지 않는다.

- 같은 광고주 ID에 다른 이름이 저장된 경우
- 같은 광고주 이름이 다른 ID에 저장된 경우
- 같은 상품 ID의 내용이 원본과 다른 경우
- 같은 상품 이름이 다른 ID에 저장된 경우

충돌이 발생하면 기존 데이터와 원본을 확인한 뒤 별도 변경 절차로 처리한다.

상품 이미지 URL을 나중에 추가한 경우에도 원본 시드의 `NULL`과 달라졌으므로 재실행은 충돌로 중단한다.

### 오류 및 롤백

- INSERT 도중 실패하면 이번 실행의 광고주·상품 DML을 롤백한다.
- 기존 사용자·기준·의뢰·심사·지원서 데이터를 초기화하지 않는다.
- 프로시저 DDL과 AUTO_INCREMENT 번호 증가 자체는 롤백 대상이 아니다.
- 실패하여 프로시저가 남으면 다음 실행의 `DROP PROCEDURE`에서 정리한다.
- 재실행 계정에 해당 프로시저의 삭제 권한이 없으면 DB 관리자에게 정리를 요청한다.
- 커밋 후 프로시저 정리에 실패했을 수 있으므로, 오류가 발생했다고 데이터가 미적재 상태라고 단정하지 않는다.
- 재실행 전 광고주·상품 적재 상태를 조회한다. 기존 데이터를 임의로 삭제하지 않는다.
- 오류 발생 후 같은 연결을 계속 사용해야 한다면 트랜잭션 상태를 확인한다.

## 적재 결과 확인

다른 데이터가 있는 DB에서는 전체 행 개수 대신 시드 ID 범위를 조회한다.

### 광고주 확인

```sql
SELECT
    id,
    name
FROM advertisers
WHERE id BETWEEN 1 AND 6
ORDER BY id;
```

기대 결과는 광고주 6개이다.

### 상품 및 FK 매핑 확인

```sql
SELECT
    p.id,
    c.name AS category_name,
    a.name AS advertiser_name,
    p.name,
    p.price,
    JSON_LENGTH(p.features) AS feature_count,
    p.image_url
FROM products p
JOIN categories c ON c.id = p.category_id
JOIN advertisers a ON a.id = p.advertiser_id
WHERE p.id BETWEEN 1 AND 12
ORDER BY p.id;
```

확인할 내용은 다음과 같다.

- 상품 12개
- 모든 상품의 품목이 숏패딩
- 원본과 동일한 광고주 연결
- 각 상품의 특징 배열 길이가 8
- 이미지 URL은 `NULL`

### 광고주별 상품 수 확인

```sql
SELECT
    advertiser_id,
    COUNT(*) AS product_count
FROM products
WHERE id BETWEEN 1 AND 12
GROUP BY advertiser_id
ORDER BY advertiser_id;
```

기대 결과는 광고주별 상품 2개이다.

### 첫 번째 상품의 근거 확인

```sql
SELECT
    id,
    name,
    JSON_PRETTY(features) AS features,
    description
FROM products
WHERE id = 1;
```

하프문 후드 다운의 특징과 설명에 발수·방수 여부를 임의로 추가하지 않았는지 확인한다.

## 테스트

Docker Desktop을 실행한 뒤 백엔드 프로젝트 루트에서 실행한다.

```bash
./gradlew test --tests "com.nocknock.domain.product.repository.ProductSeedIntegrationTest"
```

통과하면 전체 빌드와 변경 사항을 확인한다.

```bash
./gradlew build
git diff --check
```

테스트는 별도의 MySQL 컨테이너에서 실행하며 개발 DB를 사용하지 않는다.

테스트에서 검증하는 내용은 다음과 같다.

- 광고주 6곳·상품 12개 및 실제 품목 ID 연결
- 광고주별 상품 2개 및 특징 문자열 8개
- 첫 번째 상품의 발수 정보 미기재 유지
- 동일 시드 재실행 시 데이터와 시각 유지
- 누락된 시드 행 보완
- 상품 내용 및 광고주 ID 충돌 시 기존 데이터 유지
- 품목 누락 시 적재 중단
- 상품 INSERT 도중 실제 DB 오류 발생 시 전체 롤백
- 기존 사용자·기준 데이터 유지
- 연결 종료 전 같은 세션에서 롤백 확인
- 정상·오류 종료 후 별도 연결에서 명명된 잠금 해제 확인
- 최종 개수 검증 실패 시 전체 롤백

## 테스트 리소스 설정

`build.gradle`의 기존 `processTestResources`에 시드 파일을 포함한다.

```groovy
tasks.named('processTestResources') {
    from(projectDir) {
        include '01_erdcloud_import.sql',
                '02_mysql_constraints.sql',
                '03_auth_tokens.sql',
                '04_categories_seed.sql',
                '05_products_advertisers_seed.sql'
        into 'db'
    }
}
```

## 기존 기능과의 연동

적재한 데이터는 기존 조회 코드에서 사용한다.

- `ReviewInputRepository.findProducts()`: 품목별 심사 후보 조회
- `KnockQueryRepository.findProductDetails()`: 상품·광고주 JOIN 조회

이번 작업에서는 공개 상품 목록·검색 API, 상품 등록 API, 광고주 가입 API를 추가하지 않는다.

심사 결과나 지원서를 시드로 미리 생성하지 않으며 실제 심사 실행 흐름에서 생성한다.