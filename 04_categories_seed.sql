-- 최신 NOCK NOCK 기획 데이터 기준: 4품목, 추천 칩 22개, 판별 키워드 15개
-- MySQL 명령줄 클라이언트로 이 파일 전체를 실행하세요.
-- 기존 작업을 먼저 커밋/롤백하고, 다른 데이터 입력 작업과 동시에 실행하지 마세요.
-- 기존 ID를 유지합니다. 빈 배열만 보완하며, 다른 비어 있지 않은 데이터는 오류로 중단합니다.
-- CREATE ROUTINE 권한이 필요합니다. 애플리케이션 자동 초기화 스크립트로 등록하지 마세요.
USE nocknock;
DELIMITER $$
DROP PROCEDURE IF EXISTS seed_nocknock_categories_v1$$
CREATE PROCEDURE seed_nocknock_categories_v1()
    SQL SECURITY INVOKER
BEGIN
    DECLARE seed_lock INT DEFAULT 0;
    DECLARE EXIT HANDLER FOR SQLEXCEPTION
BEGIN
ROLLBACK;
DROP TEMPORARY TABLE IF EXISTS expected_nocknock_categories;
        IF seed_lock = 1 THEN
            DO RELEASE_LOCK('nocknock_category_seed_v1');
END IF;
        RESIGNAL;
END;

SELECT GET_LOCK('nocknock_category_seed_v1', 10) INTO seed_lock;
IF seed_lock IS NULL OR seed_lock <> 1 THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Category seed lock unavailable';
END IF;

    CREATE TEMPORARY TABLE expected_nocknock_categories (
        name VARCHAR(100) NOT NULL PRIMARY KEY,
        recommended_chips JSON NOT NULL,
        classification_keywords JSON NOT NULL
    ) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
INSERT INTO expected_nocknock_categories
(name, recommended_chips, classification_keywords)
VALUES
    ('숏패딩', '[{"type": "MUST_HAVE", "order": 1, "content": "거위털 충전재"}, {"type": "MUST_HAVE", "order": 2, "content": "물세탁 가능"}, {"type": "MUST_HAVE", "order": 3, "content": "후드 있음"}, {"type": "MUST_HAVE", "order": 4, "content": "엉덩이를 덮는 기장"}, {"type": "MUST_HAVE", "order": 5, "content": "600g 이하"}, {"type": "MUST_HAVE", "order": 6, "content": "발수"}, {"type": "AVOID", "order": 1, "content": "큰 로고"}, {"type": "AVOID", "order": 2, "content": "광택 있는 소재"}, {"type": "AVOID", "order": 3, "content": "퍼 장식"}, {"type": "AVOID", "order": 4, "content": "드라이클리닝만 가능"}]', '["숏패딩", "숏 다운", "경량 패딩", "푸퍼", "패딩 점퍼"]'),
    ('롱패딩', '[{"type": "MUST_HAVE", "order": 1, "content": "거위털 충전재"}, {"type": "MUST_HAVE", "order": 2, "content": "물세탁 가능"}, {"type": "MUST_HAVE", "order": 3, "content": "후드 있음"}, {"type": "MUST_HAVE", "order": 4, "content": "엉덩이를 덮는 기장"}, {"type": "MUST_HAVE", "order": 5, "content": "600g 이하"}, {"type": "MUST_HAVE", "order": 6, "content": "발수"}, {"type": "AVOID", "order": 1, "content": "큰 로고"}, {"type": "AVOID", "order": 2, "content": "광택 있는 소재"}, {"type": "AVOID", "order": 3, "content": "퍼 장식"}, {"type": "AVOID", "order": 4, "content": "드라이클리닝만 가능"}]', '["롱패딩", "롱 다운", "벤치파카", "롱 점퍼"]'),
    ('통학 백팩', '[{"type": "MUST_HAVE", "order": 1, "content": "14인치 노트북 수납"}]', '["백팩", "책가방", "노트북 가방"]'),
    ('독서등', '[{"type": "MUST_HAVE", "order": 1, "content": "밝기 조절"}]', '["독서등", "스탠드 조명", "책상 조명"]');

START TRANSACTION;

IF EXISTS (
        SELECT 1 FROM categories c
        LEFT JOIN expected_nocknock_categories e ON e.name = c.name
        WHERE e.name IS NULL
    ) THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Unexpected category exists; inspect before seeding';
END IF;

    IF EXISTS (
        SELECT c.name FROM categories c GROUP BY c.name HAVING COUNT(*) > 1
    ) THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Duplicate category names; inspect before seeding';
END IF;

    IF EXISTS (
        SELECT 1 FROM categories c
        JOIN expected_nocknock_categories e ON e.name = c.name
        WHERE (JSON_LENGTH(c.recommended_chips) > 0
               AND c.recommended_chips <> e.recommended_chips)
           OR (JSON_LENGTH(c.classification_keywords) > 0
               AND c.classification_keywords <> e.classification_keywords)
    ) THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Existing category JSON differs; inspect before seeding';
END IF;

UPDATE categories c
    JOIN expected_nocknock_categories e ON e.name = c.name
    SET c.recommended_chips = IF(JSON_LENGTH(c.recommended_chips) = 0,
        e.recommended_chips, c.recommended_chips),
        c.classification_keywords = IF(JSON_LENGTH(c.classification_keywords) = 0,
        e.classification_keywords, c.classification_keywords),
        c.updated_at = UTC_TIMESTAMP(6)
WHERE JSON_LENGTH(c.recommended_chips) = 0
   OR JSON_LENGTH(c.classification_keywords) = 0;

INSERT INTO categories
(name, recommended_chips, classification_keywords, created_at, updated_at)
SELECT e.name, e.recommended_chips, e.classification_keywords,
       UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)
FROM expected_nocknock_categories e
         LEFT JOIN categories c ON c.name = e.name
WHERE c.id IS NULL
ORDER BY FIELD(e.name, '숏패딩', '롱패딩', '통학 백팩', '독서등');

COMMIT;
DROP TEMPORARY TABLE expected_nocknock_categories;
    DO RELEASE_LOCK('nocknock_category_seed_v1');
END$$
CALL seed_nocknock_categories_v1()$$
DROP PROCEDURE seed_nocknock_categories_v1$$
    DELIMITER ;

SELECT id, name,
       JSON_LENGTH(recommended_chips) AS chip_count,
       JSON_LENGTH(classification_keywords) AS keyword_count
FROM categories ORDER BY id;