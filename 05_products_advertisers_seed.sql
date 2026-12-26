

-- NOCK NOCK 상품·광고주 시드 v1
-- 출처: https://app.notion.com/p/5f9e77d836cb82269f5901dcf43bd26a
--
-- MySQL 8.0.16 이상.
-- 01~04 SQL 적용 후 대상 DB를 선택하고 파일 전체를 실행한다.
-- 다른 시드 및 상품·광고주 쓰기 작업과 동시에 실행하지 않는다.
-- 전용 연결에서 실행하며 진행 중인 트랜잭션이 없어야 한다.
-- CREATE ROUTINE 권한이 필요하다.
-- 애플리케이션 자동 초기화 스크립트로 등록하지 않는다.
--
-- 광고주 ID 1~6, 상품 ID 1~12를 사용한다.
-- 다른 데이터와 충돌하면 덮어쓰지 않고 중단한다.
-- 품목 ID는 고정하지 않고 '숏패딩' 행에서 조회한다.
-- 동일 데이터 재실행 시 기존 행과 생성·수정 시각을 변경하지 않는다.

DELIMITER $$

DROP PROCEDURE IF EXISTS seed_nocknock_products_v1$$

CREATE PROCEDURE seed_nocknock_products_v1()
    SQL SECURITY INVOKER
BEGIN
    DECLARE category_count INT DEFAULT 0;
    DECLARE short_padding_id BIGINT;
    DECLARE seed_lock INT DEFAULT 0;

    DECLARE EXIT HANDLER FOR SQLEXCEPTION
BEGIN
ROLLBACK;

DROP TEMPORARY TABLE IF EXISTS expected_seed_products;
        DROP TEMPORARY TABLE IF EXISTS expected_seed_advertisers;

        IF seed_lock = 1 THEN
            DO RELEASE_LOCK('nocknock_product_seed_v1');
END IF;

        RESIGNAL;
END;

SELECT GET_LOCK('nocknock_product_seed_v1', 10)
INTO seed_lock;

IF seed_lock IS NULL OR seed_lock <> 1 THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'Product seed lock unavailable';
END IF;

    CREATE TEMPORARY TABLE expected_seed_advertisers (
        id BIGINT PRIMARY KEY,
        name VARCHAR(100) NOT NULL
    ) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;

    CREATE TEMPORARY TABLE expected_seed_products (
        id BIGINT PRIMARY KEY,
        advertiser_id BIGINT NOT NULL,
        name VARCHAR(255) NOT NULL,
        price INT NOT NULL,
        summary VARCHAR(255) NOT NULL,
        features JSON NOT NULL,
        description TEXT NOT NULL,
        ad_copy VARCHAR(255) NOT NULL
    ) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;

INSERT INTO expected_seed_advertisers (id, name)
VALUES
    (1, '오브넬'),
    (2, '노스폴드'),
    (3, '서릿결'),
    (4, '하이버노'),
    (5, '카르델'),
    (6, '브루엔');

INSERT INTO expected_seed_products (
    id,
    advertiser_id,
    name,
    price,
    summary,
    features,
    description,
    ad_copy
)
VALUES
    (
        1,
        1,
        '하프문 후드 다운',
        198000,
        '로고 없이 깔끔한 데일리 후드 숏패딩',
        JSON_ARRAY(
                '충전재: 거위 솜털 80% · 깃털 20%',
                '기장: 총장 59cm (M)',
                '후드: 일체형 후드',
                '로고: 겉면 로고 없음',
                '색상: 차콜',
                '무게: 590g (M)',
                '겉감: 나일론 100%',
                '세탁 방법: 찬물 손세탁'
        ),
        '반달처럼 둥근 후드가 얼굴을 감싸는 숏패딩입니다. 거위 솜털 80%를 채워 590g으로 가볍게 입을 수 있습니다. 엉덩이 위에서 끝나는 기장이고, 겉면에 로고가 없어 어떤 옷에도 무난하게 어울립니다. 퍼 장식 없이 광택 없는 겉감으로 만들었습니다. 찬물에 중성세제로 손세탁할 수 있습니다.',
        '매일 꺼내 입게 되는 한 벌.'
    ),
    (
        2,
        2,
        '리브 스탠드 다운',
        168000,
        '가볍게 겹쳐 입는 스탠드칼라 경량 다운',
        JSON_ARRAY(
                '충전재: 거위 솜털 90% · 깃털 10%',
                '기장: 총장 61cm (M)',
                '후드: 없음 (스탠드칼라)',
                '로고: 겉면 로고 없음',
                '색상: 펄 아이보리',
                '무게: 480g (M)',
                '겉감: 나일론 100%',
                '세탁 방법: 세탁기 울코스'
        ),
        '목까지 올라오는 스탠드칼라와 가로 퀼팅이 특징인 경량 다운입니다. 거위 솜털 90%를 넣고도 480g으로 가볍습니다. 광택 없는 나일론 겉감이라 색 이름과 달리 반짝이지 않습니다. 퍼 장식 없이 만들었고, 발수 가공은 하지 않았습니다. 세탁기 울코스로 집에서 빨 수 있습니다.',
        '가볍게, 그래도 충분히 따뜻하게.'
    ),
    (
        3,
        3,
        '울 칼라 다운',
        185000,
        '코트처럼 단정하게 입는 울 겉감 숏 다운',
        JSON_ARRAY(
                '충전재: 거위 솜털 80% · 깃털 20%',
                '기장: 총장 63cm (M)',
                '후드: 없음 (셔츠 칼라)',
                '로고: 왼쪽 소매 작은 라벨',
                '색상: 네이비',
                '무게: 640g (M)',
                '겉감: 울 60% · 폴리에스터 40%',
                '세탁 방법: 드라이클리닝만 가능'
        ),
        '울 혼방 겉감을 써서 패딩보다 코트에 가까운 인상을 줍니다. 안쪽은 거위 솜털 80%로 채웠습니다. 셔츠 칼라라 니트나 셔츠와 겹쳐 입기 좋습니다. 퍼 장식 없이 광택 없는 겉감으로 만들었고, 발수 가공은 하지 않았습니다. 울 겉감이 줄어들 수 있어 드라이클리닝만 가능합니다.',
        '패딩의 온기, 코트의 단정함.'
    ),
    (
        4,
        4,
        '글로시 볼륨 다운',
        159000,
        '빛을 받으면 윤이 나는 크롭 숏패딩',
        JSON_ARRAY(
                '충전재: 거위 솜털 80% · 깃털 20%',
                '기장: 총장 55cm (M)',
                '후드: 탈부착 후드',
                '로고: 왼쪽 가슴 작은 자수',
                '색상: 블랙',
                '무게: 620g (M)',
                '겉감: 나일론 100% · 유광 코팅',
                '세탁 방법: 물세탁 불가 · 드라이클리닝'
        ),
        '유광 코팅 겉감이 빛을 받아 반짝이는 볼륨 숏패딩입니다. 거위 솜털 80%를 채웠고, 허리선에서 끝나는 짧은 기장입니다. 후드는 떼어 낼 수 있습니다. 퍼 장식 없이 만들었고, 발수 가공은 하지 않았습니다. 코팅이 상할 수 있어 물세탁은 할 수 없고 드라이클리닝을 맡겨야 합니다.',
        '겨울 거리에서 먼저 눈에 띄는 한 벌.'
    ),
    (
        5,
        5,
        '퍼 후드 다운',
        205000,
        '퍼 후드로 바람을 막는 엉덩이 기장 다운',
        JSON_ARRAY(
                '충전재: 거위 솜털 85% · 깃털 15%',
                '기장: 총장 68cm (M)',
                '후드: 일체형 후드 · 인조 퍼 트리밍',
                '로고: 겉면 로고 없음',
                '색상: 베이지',
                '무게: 780g (M)',
                '겉감: 폴리에스터 100% · 발수 가공',
                '세탁 방법: 물세탁 불가 · 전문 세탁'
        ),
        '후드 가장자리에 인조 퍼를 둘러 찬 바람을 막아 주는 다운입니다. 총장 68cm로 엉덩이를 덮는 기장입니다. 겉감은 광택 없는 무광에 발수 가공을 해 눈이나 가벼운 비에 강합니다. 퍼가 달려 있어 물세탁은 할 수 없고 전문 세탁을 맡겨야 합니다.',
        '한겨울 등굣길에도 든든하게.'
    ),
    (
        6,
        6,
        '백 프린트 숏 다운',
        179000,
        '등판 로고 프린트가 포인트인 숏패딩',
        JSON_ARRAY(
                '충전재: 거위 솜털 80% · 깃털 20%',
                '기장: 총장 57cm (M)',
                '후드: 일체형 후드',
                '로고: 등판 큰 프린트 로고',
                '색상: 블랙',
                '무게: 600g (M)',
                '겉감: 나일론 100%',
                '세탁 방법: 세탁기 울코스'
        ),
        '등판 전체에 브랜드 로고를 크게 프린트한 숏패딩입니다. 거위 솜털 80%를 채웠고 무게는 600g입니다. 허리선 아래, 엉덩이 위에서 끝나는 기장입니다. 퍼 장식 없이 광택 없는 겉감으로 만들었고, 발수 가공은 하지 않았습니다. 세탁기 울코스로 빨 수 있습니다.',
        '뒷모습까지 브루엔답게.'
    ),
    (
        7,
        3,
        '와펜 후드 다운',
        139000,
        '큰 와펜이 달린 캐주얼 후드 패딩',
        JSON_ARRAY(
                '충전재: 거위 솜털 75% · 깃털 25%',
                '기장: 총장 60cm (M)',
                '후드: 탈부착 후드',
                '로고: 가슴 가운데 큰 와펜',
                '색상: 카키',
                '무게: 560g (M)',
                '겉감: 나일론 100% · 발수 가공',
                '세탁 방법: 찬물 손세탁'
        ),
        '가슴 가운데에 손바닥만 한 와펜 로고를 단 캐주얼 후드 패딩입니다. 거위 솜털 75%를 채웠고 겉감은 발수 가공했습니다. 후드는 떼어 낼 수 있습니다. 퍼 장식 없이 광택 없는 겉감으로 만들었습니다. 찬물 손세탁이 가능합니다.',
        '가볍게 걸치는 주말 패딩.'
    ),
    (
        8,
        1,
        '서클 퀼팅 다운',
        229000,
        '둥근 퀼팅으로 볼륨을 살린 후드 다운',
        JSON_ARRAY(
                '충전재: 거위 솜털 90% · 깃털 10%',
                '기장: 총장 62cm (M)',
                '후드: 일체형 후드',
                '로고: 겉면 로고 없음',
                '색상: 오트밀',
                '무게: 540g (M)',
                '겉감: 나일론 100%',
                '세탁 방법: 찬물 손세탁'
        ),
        '원형 퀼팅으로 칸마다 솜털이 고르게 머물도록 만든 숏패딩입니다. 거위 솜털 90%를 넣어 540g으로 가볍습니다. 겉면에 로고가 없고 오트밀 색이라 밝은 옷과 잘 어울립니다. 퍼 장식 없이 광택 없는 겉감으로 만들었고, 발수 가공은 하지 않았습니다. 찬물 손세탁이 가능합니다.',
        '오브넬에서 가장 가벼운 한 벌.'
    ),
    (
        9,
        2,
        '익스페디션 후드 다운',
        289000,
        '한파에 입는 두툼한 헤비 숏패딩',
        JSON_ARRAY(
                '충전재: 거위 솜털 90% · 깃털 10%',
                '기장: 총장 66cm (M)',
                '후드: 일체형 후드',
                '로고: 왼쪽 가슴 작은 자수',
                '색상: 블랙',
                '무게: 820g (M)',
                '겉감: 나일론 100% · 발수 가공',
                '세탁 방법: 세탁기 울코스'
        ),
        '영하의 날씨를 위해 거위 솜털을 넉넉히 채운 헤비 숏패딩입니다. 무게는 820g으로 묵직하고, 엉덩이를 덮는 기장입니다. 겉감은 발수 가공했고 로고는 왼쪽 가슴에 작게 수놓았습니다. 퍼 장식 없이 광택 없는 겉감으로 만들었습니다. 세탁기 울코스로 빨 수 있습니다.',
        '가장 추운 날을 위한 노스폴드.'
    ),
    (
        10,
        4,
        '매트 하이넥 다운',
        249000,
        '넉넉한 오버핏의 무광 하이넥 다운',
        JSON_ARRAY(
                '충전재: 거위 솜털 80% · 깃털 20%',
                '기장: 총장 64cm (M)',
                '후드: 없음 (하이넥)',
                '로고: 겉면 로고 없음',
                '색상: 그레이',
                '무게: 690g (M)',
                '겉감: 폴리에스터 100% · 무광',
                '세탁 방법: 찬물 손세탁'
        ),
        '어깨선을 내린 오버핏에 목을 높게 감싸는 하이넥 다운입니다. 광택 없는 무광 겉감이라 차분해 보입니다. 거위 솜털 80%를 채웠고 엉덩이 위까지 오는 기장입니다. 퍼 장식 없이 만들었고, 발수 가공은 하지 않았습니다. 찬물 손세탁이 가능합니다.',
        '넉넉하게, 차분하게.'
    ),
    (
        11,
        5,
        '리버시블 다운',
        268000,
        '뒤집어 두 가지 색으로 입는 양면 다운',
        JSON_ARRAY(
                '충전재: 거위 솜털 80% · 깃털 20%',
                '기장: 총장 58cm (M)',
                '후드: 없음 (스탠드칼라)',
                '로고: 겉면 로고 없음',
                '색상: 블랙 · 아이보리',
                '무게: 650g (M)',
                '겉감: 나일론 100%',
                '세탁 방법: 세탁기 울코스'
        ),
        '겉은 블랙, 안은 아이보리로 뒤집어 입을 수 있는 양면 다운입니다. 거위 솜털 80%를 채웠고 스탠드칼라로 목을 감쌉니다. 엉덩이 위에서 끝나는 기장입니다. 퍼 장식 없이 광택 없는 겉감으로 만들었고, 발수 가공은 하지 않았습니다. 세탁기 울코스로 빨 수 있습니다.',
        '한 벌로 두 가지 겨울.'
    ),
    (
        12,
        6,
        '테크 셸 다운',
        319000,
        '방수 겉감을 씌운 아웃도어 숏 다운',
        JSON_ARRAY(
                '충전재: 거위 솜털 90% · 깃털 10%',
                '기장: 총장 65cm (M)',
                '후드: 일체형 후드',
                '로고: 오른쪽 소매 작은 고무 패치',
                '색상: 다크 그린',
                '무게: 610g (M)',
                '겉감: 나일론 100% · 3레이어 방수',
                '세탁 방법: 세탁기 울코스'
        ),
        '3레이어 방수 겉감을 씌워 눈비를 막는 아웃도어 숏 다운입니다. 거위 솜털 90%를 채웠고, 엉덩이를 덮는 기장입니다. 로고는 오른쪽 소매에 작은 고무 패치로만 달았습니다. 퍼 장식 없이 광택 없는 겉감으로 만들었습니다. 세탁기 울코스로 빨 수 있습니다.',
        '날씨를 가리지 않는 한 벌.'
    );

START TRANSACTION;

SELECT COUNT(*)
INTO category_count
FROM categories
WHERE name = '숏패딩';

IF category_count <> 1 THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'Exactly one short-padding category is required';
END IF;

SELECT id
INTO short_padding_id
FROM categories
WHERE name = '숏패딩'
    FOR SHARE;

-- 같은 광고주 ID에 다른 이름이 저장되어 있으면 중단한다.
IF EXISTS (
        SELECT 1
        FROM advertisers a
        JOIN expected_seed_advertisers e ON e.id = a.id
        WHERE CAST(a.name AS BINARY) <> CAST(e.name AS BINARY)
    ) THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'Advertiser seed conflict; existing rows were not changed';
END IF;

    -- 같은 광고주 이름이 다른 ID에 저장되어 있으면 중단한다.
    IF EXISTS (
        SELECT 1
        FROM advertisers a
        JOIN expected_seed_advertisers e ON e.name = a.name
        WHERE a.id <> e.id
    ) THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'Advertiser seed conflict; existing rows were not changed';
END IF;

    -- 같은 상품 ID에 다른 내용이 저장되어 있으면 중단한다.
    IF EXISTS (
        SELECT 1
        FROM products p
        JOIN expected_seed_products e ON e.id = p.id
        WHERE p.category_id <> short_padding_id
           OR p.advertiser_id <> e.advertiser_id
           OR CAST(p.name AS BINARY) <> CAST(e.name AS BINARY)
           OR p.price <> e.price
           OR p.image_url IS NOT NULL
           OR CAST(p.summary AS BINARY) <> CAST(e.summary AS BINARY)
           OR NOT (p.features <=> e.features)
           OR CAST(p.description AS BINARY) <> CAST(e.description AS BINARY)
           OR NOT (
               CAST(p.ad_copy AS BINARY)
               <=>
               CAST(e.ad_copy AS BINARY)
           )
    ) THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'Product seed conflict; existing rows were not changed';
END IF;

    -- 같은 상품 이름이 다른 ID에 저장되어 있으면 중단한다.
    IF EXISTS (
        SELECT 1
        FROM products p
        JOIN expected_seed_products e ON e.name = p.name
        WHERE p.id <> e.id
    ) THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'Product seed conflict; existing rows were not changed';
END IF;

INSERT INTO advertisers (
    id,
    name
)
SELECT
    e.id,
    e.name
FROM expected_seed_advertisers e
WHERE NOT EXISTS (
    SELECT 1
    FROM advertisers a
    WHERE a.id = e.id
);

INSERT INTO products (
    id,
    category_id,
    advertiser_id,
    name,
    price,
    image_url,
    summary,
    features,
    description,
    ad_copy
)
SELECT
    e.id,
    short_padding_id,
    e.advertiser_id,
    e.name,
    e.price,
    NULL,
    e.summary,
    e.features,
    e.description,
    e.ad_copy
FROM expected_seed_products e
WHERE NOT EXISTS (
    SELECT 1
    FROM products p
    WHERE p.id = e.id
);

IF (
SELECT COUNT(*)
FROM advertisers a
         JOIN expected_seed_advertisers e ON a.id = e.id
    ) <> 6
    OR (
        SELECT COUNT(*)
        FROM products p
        JOIN expected_seed_products e ON p.id = e.id
    ) <> 12 THEN
        SIGNAL SQLSTATE '45000'
SET MESSAGE_TEXT = 'Product seed count verification failed';
END IF;

    DROP TEMPORARY TABLE expected_seed_products;
    DROP TEMPORARY TABLE expected_seed_advertisers;

COMMIT;

DO RELEASE_LOCK('nocknock_product_seed_v1');
END$$

CALL seed_nocknock_products_v1()$$

DROP PROCEDURE seed_nocknock_products_v1$$

    DELIMITER ;