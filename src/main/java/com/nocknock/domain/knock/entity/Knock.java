package com.nocknock.domain.knock.entity;

import com.nocknock.domain.knock.exception.KnockErrorCode;
import com.nocknock.global.common.BaseTimeEntity;
import com.nocknock.global.exception.CustomException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@Getter
@Entity
@Table(name = "knocks")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Knock extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "review_id", nullable = false)
    private Long reviewId;

    @Column(name = "need_id", nullable = false)
    private Long needId;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "product_id", nullable = false)
    private Long productId;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 20)
    private Status status;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false)
    private List<Map<String, Object>> checks;

    @Column(name = "fit_score", nullable = false)
    private int fitScore;

    @Column(name = "recommendation_reason", nullable = false, columnDefinition = "TEXT")
    private String recommendationReason;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    @JdbcTypeCode(SqlTypes.LOCAL_DATE_TIME)
    @Column(name = "opened_at")
    private LocalDateTime openedAt;

    @JdbcTypeCode(SqlTypes.LOCAL_DATE_TIME)
    @Column(name = "decided_at")
    private LocalDateTime decidedAt;

    public Knock(
            Long reviewId,
            Long needId,
            Long userId,
            Long productId,
            List<Map<String, Object>> checks,
            int fitScore,
            String recommendationReason,
            int sortOrder
    ) {
        this.reviewId = reviewId;
        this.needId = needId;
        this.userId = userId;
        this.productId = productId;
        this.status = Status.WAITING;
        this.checks = checks;
        this.fitScore = fitScore;
        this.recommendationReason = recommendationReason;
        this.sortOrder = sortOrder;
    }

    public void open(LocalDateTime openedAt) {
        if (status == Status.WAITING) {
            this.status = Status.OPENED;
            this.openedAt = openedAt;
        }
    }

    public enum Status {
        WAITING,
        OPENED,
        ADMITTED,
        RETURNED,
        EXPIRED
    }

    public void admit(LocalDateTime decidedAt) {
        decide(Status.ADMITTED, decidedAt);
    }

    public void returnToSender(LocalDateTime decidedAt) {
        decide(Status.RETURNED, decidedAt);
    }

    private void decide(Status decision, LocalDateTime decidedAt) {
        if (status != Status.OPENED) {
            throw new CustomException(KnockErrorCode.KNOCK_CONFLICT);
        }
        this.status = decision;
        this.decidedAt = decidedAt;
    }
}
