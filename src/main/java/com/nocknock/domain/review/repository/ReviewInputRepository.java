package com.nocknock.domain.review.repository;

import com.nocknock.domain.review.dto.ReviewCandidate;
import com.nocknock.domain.review.dto.ReviewPreference;
import com.nocknock.domain.rule.entity.Rule;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class ReviewInputRepository {

    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;

    public Optional<NeedInput> findNeed(long needId) {
        return jdbcTemplate.query("""
                SELECT user_id, category_id, content, status
                FROM needs
                WHERE id = ?
                """, (row, rowNumber) -> new NeedInput(
                row.getLong("user_id"), row.getLong("category_id"), row.getString("content"), row.getString("status")
        ), needId).stream().findFirst();
    }

    public List<ReviewCandidate> findProducts(long categoryId, long userId) {
        return jdbcTemplate.query("""
                SELECT p.id, p.category_id, p.price, p.name, p.features, p.description,
                       EXISTS (
                           SELECT 1 FROM rules r
                           WHERE r.user_id = ? AND r.category_id IS NULL
                             AND r.rule_type = 'BLOCK_ADVERTISER' AND r.deleted_at IS NULL
                             AND r.payload->>'$.advertiserId' = CAST(p.advertiser_id AS CHAR)
                       ) AS blocked_advertiser
                FROM products p
                WHERE p.category_id = ?
                ORDER BY p.id
                """, (row, rowNumber) -> {
            boolean blocked = row.getBoolean("blocked_advertiser");
            return new ReviewCandidate(
                    row.getLong("id"), row.getLong("category_id"), row.getInt("price"), row.getString("name"),
                    blocked ? List.of() : readFeatures(row.getString("features")),
                    row.getString("description"), blocked);
        }, userId, categoryId);
    }

    public List<ReviewPreference> findPreferences(long userId, long categoryId) {
        return jdbcTemplate.query("""
                SELECT r.rule_type, r.payload->>'$.memo' AS memo, p.features
                FROM rules r
                LEFT JOIN products p ON r.payload->>'$.productId' = CAST(p.id AS CHAR)
                                    AND p.category_id = r.category_id
                WHERE r.user_id = ? AND r.category_id = ? AND r.deleted_at IS NULL
                  AND (r.rule_type = 'MEMO' OR
                       (r.rule_type IN ('AVOID_DESIGN', 'SIMILAR_OWNED') AND p.id IS NOT NULL))
                ORDER BY r.id
                """, (row, index) -> {
            var type = Rule.Type.valueOf(row.getString("rule_type"));
            return new ReviewPreference(type,
                    type == Rule.Type.MEMO ? List.of() : readFeatures(row.getString("features")),
                    row.getString("memo"));
        }, userId, categoryId);
    }

    private List<String> readFeatures(String json) {
        var array = objectMapper.readTree(json);
        if (!array.isArray()) {
            throw new IllegalArgumentException("상품 특징은 JSON 배열이어야 합니다.");
        }

        List<String> features = new ArrayList<>();
        for (var item : array) {
            if (item.isString()) {
                features.add(item.asString());
                continue;
            }
            var name = item.path("name");
            var value = item.path("value");
            if (!name.isString() || !value.isString()) {
                throw new IllegalArgumentException("상품 특징의 이름과 값은 문자열이어야 합니다.");
            }
            features.add(name.asString() + ": " + value.asString());
        }
        return List.copyOf(features);
    }

    public record NeedInput(long userId, long categoryId, String content, String status) {
    }
}
