package com.nocknock.domain.category.entity;

import com.nocknock.global.common.BaseTimeEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.List;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "categories")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Category extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "name", nullable = false, length = 100)
    private String name;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(
            name = "recommended_chips",
            nullable = false,
            columnDefinition = "json"
    )
    private List<RecommendedChip> recommendedChips;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(
            name = "classification_keywords",
            nullable = false,
            columnDefinition = "json"
    )
    private List<String> classificationKeywords;

    public enum ChipType {
        MUST_HAVE,
        AVOID
    }

    public record RecommendedChip(
            ChipType type,
            int order,
            String content
    ) {
    }
}