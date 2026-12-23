-- 인증 토큰 저장 테이블
-- 기존 01, 02 SQL 적용 후 한 번 실행
-- 실행 전에 대상 개발용 DB 선택
-- 토큰 원문 대신 SHA-256 해시의 64자리 16진수 문자열 저장

CREATE TABLE `auth_tokens` (
                               `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '인증 토큰 ID',
                               `user_id` BIGINT NOT NULL COMMENT '사용자 ID',
                               `token_hash` VARCHAR(64)
                                        CHARACTER SET ascii COLLATE ascii_bin
                                   NOT NULL COMMENT '토큰 해시',
                               `expires_at` DATETIME(6) NOT NULL COMMENT '만료 시각',
                               `revoked_at` DATETIME(6) NULL COMMENT '폐기 시각',
                               `created_at` DATETIME(6) NOT NULL
        DEFAULT CURRENT_TIMESTAMP(6) COMMENT '생성 시각',
                               `updated_at` DATETIME(6) NOT NULL
        DEFAULT CURRENT_TIMESTAMP(6) COMMENT '수정 시각',
                               PRIMARY KEY (`id`),
                               UNIQUE KEY `uq_auth_tokens_token_hash` (`token_hash`),
                               KEY `idx_auth_tokens_user_id` (`user_id`),
                               KEY `idx_auth_tokens_expires_at` (`expires_at`),
                               CONSTRAINT `fk_auth_tokens_user_id`
                                   FOREIGN KEY (`user_id`)
                                       REFERENCES `users` (`id`)
                                       ON DELETE RESTRICT
                                       ON UPDATE RESTRICT
) ENGINE=InnoDB
  DEFAULT CHARSET=utf8mb4
  COLLATE=utf8mb4_unicode_ci
  COMMENT='인증 토큰';