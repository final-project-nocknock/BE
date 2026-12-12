-- NOCKNOCK 추가 제약조건 및 인덱스
-- 01_erdcloud_import.sql 적용 후 같은 DB에서 한 번 실행
-- open_slot은 DB 자동 생성 컬럼이며 JPA에서 직접 쓰지 않음

ALTER TABLE needs
  ADD COLUMN open_slot TINYINT GENERATED ALWAYS AS
    (CASE WHEN status = 'OPEN' THEN 1 ELSE NULL END) STORED
    COMMENT 'OPEN 중복 방지용 기술 컬럼',
  ADD UNIQUE KEY uq_needs_open_user_category (user_id, category_id, open_slot);

ALTER TABLE users
  ADD CONSTRAINT ck_users_type CHECK (user_type IN ('GUEST', 'MEMBER'));
ALTER TABLE categories
  ADD CONSTRAINT ck_categories_chips CHECK (JSON_TYPE(recommended_chips) = 'ARRAY'),
  ADD CONSTRAINT ck_categories_keywords CHECK (JSON_TYPE(classification_keywords) = 'ARRAY');
ALTER TABLE products
  ADD CONSTRAINT ck_products_price CHECK (price > 0),
  ADD CONSTRAINT ck_products_features CHECK (JSON_TYPE(features) = 'ARRAY');
ALTER TABLE criteria_sets
  ADD CONSTRAINT ck_criteria_sets_budget CHECK (budget_max >= 1000);
ALTER TABLE criteria_items
  ADD CONSTRAINT ck_criteria_items_type CHECK (condition_type IN ('MUST_HAVE', 'AVOID')),
  ADD CONSTRAINT ck_criteria_items_source CHECK (source IN ('CHIP', 'CUSTOM')),
  ADD CONSTRAINT ck_criteria_items_content CHECK (CHAR_LENGTH(TRIM(content)) BETWEEN 1 AND 20),
  ADD CONSTRAINT ck_criteria_items_order CHECK (sort_order BETWEEN 1 AND 5);
ALTER TABLE needs
  ADD CONSTRAINT ck_needs_status CHECK (status IN ('OPEN', 'CLOSED')),
  ADD CONSTRAINT ck_needs_content CHECK (CHAR_LENGTH(TRIM(content)) BETWEEN 1 AND 100),
  ADD CONSTRAINT ck_needs_closed_at CHECK
    ((status = 'OPEN' AND closed_at IS NULL) OR (status = 'CLOSED' AND closed_at IS NOT NULL));
ALTER TABLE reviews
  ADD CONSTRAINT ck_reviews_status CHECK (status IN ('PROCESSING', 'COMPLETED', 'FAILED')),
  ADD CONSTRAINT ck_reviews_snapshot CHECK (JSON_TYPE(criteria_snapshot) = 'OBJECT'),
  ADD CONSTRAINT ck_reviews_applicant CHECK (applicant_count IS NULL OR applicant_count >= 0),
  ADD CONSTRAINT ck_reviews_passed CHECK (passed_count IS NULL OR passed_count >= 0),
  ADD CONSTRAINT ck_reviews_knock_count CHECK (knock_count IS NULL OR knock_count BETWEEN 0 AND 3),
  ADD CONSTRAINT ck_reviews_finished CHECK
    ((status = 'PROCESSING' AND completed_at IS NULL) OR
     (status IN ('COMPLETED', 'FAILED') AND completed_at IS NOT NULL)),
  ADD CONSTRAINT ck_reviews_completed_counts CHECK
    (status <> 'COMPLETED' OR
     (applicant_count IS NOT NULL AND passed_count IS NOT NULL AND knock_count IS NOT NULL
      AND passed_count <= applicant_count AND knock_count <= passed_count));
ALTER TABLE knocks
  ADD CONSTRAINT ck_knocks_status CHECK (status IN ('WAITING', 'OPENED', 'ADMITTED', 'RETURNED', 'EXPIRED')),
  ADD CONSTRAINT ck_knocks_checks CHECK (JSON_TYPE(checks) = 'ARRAY'),
  ADD CONSTRAINT ck_knocks_score CHECK (fit_score BETWEEN 0 AND 100),
  ADD CONSTRAINT ck_knocks_order CHECK (sort_order BETWEEN 1 AND 3),
  ADD CONSTRAINT ck_knocks_decided CHECK
    ((status IN ('ADMITTED', 'RETURNED') AND decided_at IS NOT NULL) OR
     (status IN ('WAITING', 'OPENED', 'EXPIRED') AND decided_at IS NULL));
ALTER TABLE return_feedbacks
  ADD CONSTRAINT ck_return_feedbacks_reasons CHECK (JSON_TYPE(reasons) = 'ARRAY'),
  ADD CONSTRAINT ck_return_feedbacks_incorrect_ids CHECK (JSON_TYPE(incorrect_criterion_ids) = 'ARRAY'),
  ADD CONSTRAINT ck_return_feedbacks_price CHECK (returned_price > 0);
ALTER TABLE rules
  ADD CONSTRAINT ck_rules_type CHECK
    (rule_type IN ('BLOCK_ADVERTISER', 'AVOID_DESIGN', 'SIMILAR_OWNED', 'MEMO')),
  ADD CONSTRAINT ck_rules_scope CHECK
    ((rule_type = 'BLOCK_ADVERTISER' AND category_id IS NULL) OR
     (rule_type IN ('AVOID_DESIGN', 'SIMILAR_OWNED', 'MEMO') AND category_id IS NOT NULL)),
  ADD CONSTRAINT ck_rules_payload CHECK (JSON_TYPE(payload) = 'OBJECT');

CREATE INDEX ix_products_category_price ON products (category_id, price);
CREATE INDEX ix_needs_user_status ON needs (user_id, status);
CREATE INDEX ix_reviews_need_created ON reviews (need_id, created_at);
CREATE INDEX ix_knocks_user_status_created ON knocks (user_id, status, created_at);
CREATE INDEX ix_knocks_need_status ON knocks (need_id, status);
CREATE INDEX ix_rules_user_deleted_category ON rules (user_id, deleted_at, category_id);

-- 서버에서 별도로 보장할 사항:
-- 1) 조건은 종류별 0~5개. 같은 기준 세트 행을 잠근 뒤 저장.
-- 2) 노크의 review_id/need_id/user_id와 상품 카테고리의 일관성.
-- 3) 필요 종료와 심사 완료의 경합. needs 행 잠금 후 OPEN 재확인.
-- 4) 피드백은 RETURNED 노크에만 생성. 상태 변경·규칙 생성은 같은 트랜잭션.
-- 5) 심사 당시 기준 사본은 변경하지 않음. JSON 안의 ID는 일반 FK가 아님.
