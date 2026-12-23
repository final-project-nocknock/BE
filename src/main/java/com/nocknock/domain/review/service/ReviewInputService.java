package com.nocknock.domain.review.service;

import com.nocknock.domain.knock.repository.KnockRepository;
import com.nocknock.domain.review.dto.ReviewCandidate;
import com.nocknock.domain.review.dto.ReviewCriteriaSnapshot;
import com.nocknock.domain.review.dto.ReviewPreference;
import com.nocknock.domain.review.entity.Review;
import com.nocknock.domain.review.exception.ReviewErrorCode;
import com.nocknock.domain.review.repository.ReviewInputRepository;
import com.nocknock.domain.review.repository.ReviewRepository;
import com.nocknock.global.exception.CustomException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class ReviewInputService {

    private final ReviewRepository reviewRepository;
    private final ReviewInputRepository inputRepository;
    private final KnockRepository knockRepository;

    @Transactional(readOnly = true)
    public ReviewInput load(long reviewId) {
        var review = reviewRepository.findById(reviewId)
                .orElseThrow(() -> new IllegalArgumentException("심사를 찾을 수 없습니다."));
        if (review.getStatus() != Review.Status.PROCESSING) {
            throw new IllegalStateException("진행 중인 심사만 입력을 조회할 수 있습니다.");
        }

        var need = inputRepository.findNeed(review.getNeedId())
                .orElseThrow(() -> new IllegalStateException("심사의 의뢰를 찾을 수 없습니다."));
        if (!"OPEN".equals(need.status())) {
            throw new CustomException(ReviewErrorCode.NEED_CLOSED);
        }
        return new ReviewInput(
                reviewId,
                review.getNeedId(),
                need.userId(),
                need.categoryId(),
                need.content(),
                review.getCriteriaSnapshot(),
                inputRepository.findProducts(need.categoryId(), need.userId()),
                knockRepository.findDeliveredProductIds(need.userId()),
                inputRepository.findPreferences(need.userId(), need.categoryId())
        );
    }

    public record ReviewInput(
            long reviewId,
            long needId,
            long userId,
            long categoryId,
            String needContent,
            ReviewCriteriaSnapshot criteriaSnapshot,
            List<ReviewCandidate> products,
            Set<Long> previouslyDeliveredProductIds,
            List<ReviewPreference> preferences
    ) {
        public ReviewInput(long reviewId, long needId, long userId, long categoryId, String needContent,
                           ReviewCriteriaSnapshot criteriaSnapshot, List<ReviewCandidate> products,
                           Set<Long> previouslyDeliveredProductIds) {
            this(reviewId, needId, userId, categoryId, needContent, criteriaSnapshot, products,
                    previouslyDeliveredProductIds, List.of());
        }

        public ReviewInput {
            products = List.copyOf(products);
            previouslyDeliveredProductIds = Set.copyOf(previouslyDeliveredProductIds);
            preferences = List.copyOf(preferences);
        }
    }
}
