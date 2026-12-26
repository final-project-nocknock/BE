package com.nocknock.domain.rule.repository;

import com.nocknock.domain.rule.entity.Rule;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface RuleRepository extends JpaRepository<Rule, Long> {

    @Query(value = """
            SELECT COUNT(*) FROM rules
            WHERE user_id = :userId AND category_id IS NULL AND rule_type = 'BLOCK_ADVERTISER'
              AND deleted_at IS NULL AND payload->>'$.advertiserId' = :advertiserId
            """, nativeQuery = true)
    long countActiveAdvertiserBlocks(long userId, String advertiserId);
}
