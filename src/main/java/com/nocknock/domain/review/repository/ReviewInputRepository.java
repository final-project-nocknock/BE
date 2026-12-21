package com.nocknock.domain.review.repository;

import com.nocknock.domain.review.dto.ReviewCandidate;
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

    public List<ReviewCandidate> findProducts(long categoryId) {
        return jdbcTemplate.query("""
                SELECT id, category_id, price, name, features, description
                FROM products
                WHERE category_id = ?
                ORDER BY id
                """, (row, rowNumber) -> new ReviewCandidate(
                row.getLong("id"),
                row.getLong("category_id"),
                row.getInt("price"),
                row.getString("name"),
                readFeatures(row.getString("features")),
                row.getString("description")
        ), categoryId);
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
