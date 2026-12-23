package com.nocknock.domain.knock.entity;

import com.nocknock.global.common.BaseTimeEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.util.List;

@Entity
@Table(name = "return_feedbacks")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ReturnFeedback extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "knock_id", nullable = false, unique = true)
    private Long knockId;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false)
    private List<String> reasons;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "incorrect_criterion_ids", nullable = false)
    private List<Long> incorrectCriterionIds;

    @Column(name = "returned_price", nullable = false)
    private int returnedPrice;

    @Column(length = 50)
    private String memo;

    public ReturnFeedback(long knockId, List<String> reasons, List<Long> incorrectCriterionIds,
                          int returnedPrice, String memo) {
        this.knockId = knockId;
        this.reasons = List.copyOf(reasons);
        this.incorrectCriterionIds = List.copyOf(incorrectCriterionIds);
        this.returnedPrice = returnedPrice;
        this.memo = memo;
    }
}
