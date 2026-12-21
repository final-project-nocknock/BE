package com.nocknock.domain.review.entity;

import com.nocknock.domain.review.dto.ReviewCriteriaSnapshot;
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
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;
import java.util.Map;

@Getter
@Entity
@Table(name = "reviews")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Review extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "need_id", nullable = false)
    private Long needId;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 20)
    private Status status;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "criteria_snapshot", nullable = false, updatable = false)
    private ReviewCriteriaSnapshot criteriaSnapshot;

    @Column(name = "applicant_count")
    private Integer applicantCount;

    @Column(name = "passed_count")
    private Integer passedCount;

    @Column(name = "knock_count")
    private Integer knockCount;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "rejection_counts")
    private Map<String, Integer> rejectionCounts;

    @JdbcTypeCode(SqlTypes.LOCAL_DATE_TIME)
    @Column(name = "started_at", nullable = false)
    private LocalDateTime startedAt;

    @JdbcTypeCode(SqlTypes.LOCAL_DATE_TIME)
    @Column(name = "completed_at")
    private LocalDateTime completedAt;

    @Column(name = "error_message", columnDefinition = "TEXT")
    private String errorMessage;

    public Review(Long needId, ReviewCriteriaSnapshot criteriaSnapshot, LocalDateTime startedAt) {
        this.needId = needId;
        this.status = Status.PROCESSING;
        this.criteriaSnapshot = criteriaSnapshot;
        this.startedAt = startedAt;
    }

    public void complete(
            int applicantCount,
            int passedCount,
            int knockCount,
            Map<String, Integer> rejectionCounts,
            LocalDateTime completedAt
    ) {
        if (status != Status.PROCESSING) {
            throw new IllegalStateException("진행 중인 심사만 완료할 수 있습니다.");
        }
        this.applicantCount = applicantCount;
        this.passedCount = passedCount;
        this.knockCount = knockCount;
        this.rejectionCounts = Map.copyOf(rejectionCounts);
        this.completedAt = completedAt;
        this.status = Status.COMPLETED;
    }

    public void fail(String errorMessage, LocalDateTime completedAt) {
        if (status != Status.PROCESSING) {
            throw new IllegalStateException("진행 중인 심사만 실패 처리할 수 있습니다.");
        }
        this.errorMessage = errorMessage;
        this.completedAt = completedAt;
        this.status = Status.FAILED;
    }

    public enum Status {
        PROCESSING,
        COMPLETED,
        FAILED
    }
}
