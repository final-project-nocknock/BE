package com.nocknock.domain.rule.entity;

import com.nocknock.global.common.BaseTimeEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;
import java.util.Map;

@Entity
@Table(name = "rules")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Rule extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long userId;

    private Long categoryId;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 30)
    private Type ruleType;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false)
    private Map<String, Object> payload;

    @Column(nullable = false)
    private Long sourceKnockId;

    @JdbcTypeCode(SqlTypes.LOCAL_DATE_TIME)
    private LocalDateTime deletedAt;

    public Rule(long userId, Long categoryId, Type ruleType, Map<String, Object> payload, long sourceKnockId) {
        this.userId = userId;
        this.categoryId = categoryId;
        this.ruleType = ruleType;
        this.payload = Map.copyOf(payload);
        this.sourceKnockId = sourceKnockId;
    }

    public enum Type {
        BLOCK_ADVERTISER, AVOID_DESIGN, SIMILAR_OWNED, MEMO
    }
}
