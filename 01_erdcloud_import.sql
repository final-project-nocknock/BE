-- NOCKNOCK 초기 테이블 생성
-- MySQL 8.0.16 이상 / 빈 개발용 DB에서 한 번 실행
-- 실행 순서: 01_erdcloud_import.sql → 02_mysql_constraints.sql
-- DB 생성·선택은 실행 전에 별도로 진행

CREATE TABLE `users` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '사용자 ID',
  `user_type` VARCHAR(20) NOT NULL DEFAULT 'GUEST' COMMENT '사용자 유형',
  `email` VARCHAR(255) NULL COMMENT '이메일',
  `password_hash` VARCHAR(255) NULL COMMENT '비밀번호 해시',
  `onboarding_completed_at` DATETIME(6) NULL COMMENT '온보딩 완료 시각',
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '생성 시각',
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '수정 시각',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uq_users_email` (`email`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='사용자';

CREATE TABLE `categories` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '카테고리 ID',
  `name` VARCHAR(100) NOT NULL COMMENT '카테고리명',
  `recommended_chips` JSON NOT NULL COMMENT '추천 조건 칩',
  `classification_keywords` JSON NOT NULL COMMENT '판별 키워드',
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '생성 시각',
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '수정 시각',
  PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='카테고리';

CREATE TABLE `advertisers` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '광고주 ID',
  `name` VARCHAR(100) NOT NULL COMMENT '광고주명',
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '생성 시각',
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '수정 시각',
  PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='광고주';

CREATE TABLE `products` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '상품 ID',
  `category_id` BIGINT NOT NULL COMMENT '카테고리 ID',
  `advertiser_id` BIGINT NOT NULL COMMENT '광고주 ID',
  `name` VARCHAR(255) NOT NULL COMMENT '상품명',
  `price` INT NOT NULL COMMENT '판매 가격',
  `image_url` VARCHAR(2048) NULL COMMENT '이미지 URL',
  `summary` VARCHAR(255) NOT NULL COMMENT '한 줄 소개',
  `features` JSON NOT NULL COMMENT '상품 특징',
  `description` TEXT NOT NULL COMMENT '상세 설명',
  `ad_copy` VARCHAR(255) NULL COMMENT '광고주 문구',
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '생성 시각',
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '수정 시각',
  PRIMARY KEY (`id`),
  CONSTRAINT `fk_products_category_id` FOREIGN KEY (`category_id`) REFERENCES `categories` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT `fk_products_advertiser_id` FOREIGN KEY (`advertiser_id`) REFERENCES `advertisers` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='상품';

CREATE TABLE `criteria_sets` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '기준 세트 ID',
  `user_id` BIGINT NOT NULL COMMENT '사용자 ID',
  `category_id` BIGINT NOT NULL COMMENT '카테고리 ID',
  `budget_max` INT NOT NULL COMMENT '예산 상한',
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '생성 시각',
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '수정 시각',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uq_criteria_sets_user_category` (`user_id`, `category_id`),
  CONSTRAINT `fk_criteria_sets_user_id` FOREIGN KEY (`user_id`) REFERENCES `users` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT `fk_criteria_sets_category_id` FOREIGN KEY (`category_id`) REFERENCES `categories` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='기준 세트';

CREATE TABLE `criteria_items` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '개별 조건 ID',
  `criteria_set_id` BIGINT NOT NULL COMMENT '기준 세트 ID',
  `condition_type` VARCHAR(20) NOT NULL COMMENT '조건 종류',
  `content` VARCHAR(20) NOT NULL COMMENT '조건 내용',
  `source` VARCHAR(20) NOT NULL COMMENT '입력 출처',
  `sort_order` INT NOT NULL COMMENT '표시 순서',
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '생성 시각',
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '수정 시각',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uq_criteria_items_set_content` (`criteria_set_id`, `content`),
  CONSTRAINT `fk_criteria_items_criteria_set_id` FOREIGN KEY (`criteria_set_id`) REFERENCES `criteria_sets` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='개별 조건';

CREATE TABLE `needs` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '필요 ID',
  `user_id` BIGINT NOT NULL COMMENT '사용자 ID',
  `category_id` BIGINT NOT NULL COMMENT '카테고리 ID',
  `content` VARCHAR(100) NOT NULL COMMENT '필요 내용',
  `status` VARCHAR(20) NOT NULL DEFAULT 'OPEN' COMMENT '필요 상태',
  `closed_at` DATETIME(6) NULL COMMENT '종료 시각',
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '생성 시각',
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '수정 시각',
  PRIMARY KEY (`id`),
  CONSTRAINT `fk_needs_user_id` FOREIGN KEY (`user_id`) REFERENCES `users` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT `fk_needs_category_id` FOREIGN KEY (`category_id`) REFERENCES `categories` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='필요';

CREATE TABLE `reviews` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '심사 ID',
  `need_id` BIGINT NOT NULL COMMENT '필요 ID',
  `status` VARCHAR(20) NOT NULL DEFAULT 'PROCESSING' COMMENT '심사 상태',
  `criteria_snapshot` JSON NOT NULL COMMENT '심사 당시 기준 사본',
  `applicant_count` INT NULL COMMENT '지원 상품 수',
  `passed_count` INT NULL COMMENT '통과 상품 수',
  `knock_count` INT NULL COMMENT '생성 노크 수',
  `rejection_counts` JSON NULL COMMENT '탈락 사유별 건수',
  `started_at` DATETIME(6) NOT NULL COMMENT '시작 시각',
  `completed_at` DATETIME(6) NULL COMMENT '종료 시각',
  `error_message` TEXT NULL COMMENT '오류 내용',
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '생성 시각',
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '수정 시각',
  PRIMARY KEY (`id`),
  CONSTRAINT `fk_reviews_need_id` FOREIGN KEY (`need_id`) REFERENCES `needs` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='심사';

CREATE TABLE `knocks` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '노크 ID',
  `review_id` BIGINT NOT NULL COMMENT '심사 ID',
  `need_id` BIGINT NOT NULL COMMENT '필요 ID',
  `user_id` BIGINT NOT NULL COMMENT '사용자 ID',
  `product_id` BIGINT NOT NULL COMMENT '상품 ID',
  `status` VARCHAR(20) NOT NULL DEFAULT 'WAITING' COMMENT '노크 상태',
  `checks` JSON NOT NULL COMMENT '기준 점검 결과',
  `fit_score` INT NOT NULL COMMENT '적합도 점수',
  `recommendation_reason` TEXT NOT NULL COMMENT '추천 이유',
  `sort_order` INT NOT NULL COMMENT '표시 순서',
  `opened_at` DATETIME(6) NULL COMMENT '최초 열람 시각',
  `decided_at` DATETIME(6) NULL COMMENT '결정 시각',
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '생성 시각',
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '수정 시각',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uq_knocks_user_product` (`user_id`, `product_id`),
  UNIQUE KEY `uq_knocks_review_order` (`review_id`, `sort_order`),
  CONSTRAINT `fk_knocks_review_id` FOREIGN KEY (`review_id`) REFERENCES `reviews` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT `fk_knocks_need_id` FOREIGN KEY (`need_id`) REFERENCES `needs` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT `fk_knocks_user_id` FOREIGN KEY (`user_id`) REFERENCES `users` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT `fk_knocks_product_id` FOREIGN KEY (`product_id`) REFERENCES `products` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='노크';

CREATE TABLE `return_feedbacks` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '돌려보내기 피드백 ID',
  `knock_id` BIGINT NOT NULL COMMENT '노크 ID',
  `reasons` JSON NOT NULL COMMENT '선택한 이유 목록',
  `incorrect_criterion_ids` JSON NOT NULL COMMENT '판정 오류 조건 ID 목록',
  `returned_price` INT NOT NULL COMMENT '돌려보낼 당시 상품 가격',
  `memo` VARCHAR(50) NULL COMMENT '기타 메모',
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '생성 시각',
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '수정 시각',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uq_return_feedbacks_knock` (`knock_id`),
  CONSTRAINT `fk_return_feedbacks_knock_id` FOREIGN KEY (`knock_id`) REFERENCES `knocks` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='돌려보내기 피드백';

CREATE TABLE `rules` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '심사 반영 규칙 ID',
  `user_id` BIGINT NOT NULL COMMENT '사용자 ID',
  `category_id` BIGINT NULL COMMENT '적용 카테고리 ID',
  `rule_type` VARCHAR(30) NOT NULL COMMENT '규칙 종류',
  `payload` JSON NOT NULL COMMENT '규칙 내용',
  `source_knock_id` BIGINT NOT NULL COMMENT '발생 원인 노크 ID',
  `deleted_at` DATETIME(6) NULL COMMENT '규칙 삭제 시각',
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '생성 시각',
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '수정 시각',
  PRIMARY KEY (`id`),
  CONSTRAINT `fk_rules_user_id` FOREIGN KEY (`user_id`) REFERENCES `users` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT `fk_rules_category_id` FOREIGN KEY (`category_id`) REFERENCES `categories` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT `fk_rules_source_knock_id` FOREIGN KEY (`source_knock_id`) REFERENCES `knocks` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='심사 반영 규칙';
