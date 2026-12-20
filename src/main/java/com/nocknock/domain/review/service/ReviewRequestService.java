package com.nocknock.domain.review.service;

import com.nocknock.domain.review.entity.Review;
import com.nocknock.domain.review.exception.ReviewErrorCode;
import com.nocknock.domain.review.repository.ReviewRepository;
import com.nocknock.domain.review.repository.ReviewRequestRepository;
import com.nocknock.global.exception.CustomException;
import com.nocknock.global.exception.GlobalErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
public class ReviewRequestService {

    // 워커 2개와 대기열 20건 기준으로 접수 후 대기 시간과 60초 심사 시간을 합쳐 여유를 둔다.
    private static final Duration STALE_REVIEW_AGE = Duration.ofMinutes(15);

    private final ReviewRequestRepository requestRepository;
    private final ReviewRepository reviewRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final Clock clock;

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public AcceptedReview requestReview(long needId, long userId) {
        if (needId <= 0) {
            throw new CustomException(GlobalErrorCode.BAD_REQUEST);
        }

        var need = requestRepository.findOwnedNeedForUpdate(needId, userId)
                .orElseThrow(() -> new CustomException(ReviewErrorCode.NEED_NOT_FOUND));
        if (!"OPEN".equals(need.status())) {
            throw new CustomException(ReviewErrorCode.NEED_CLOSED);
        }
        var processingReviews = reviewRepository.findAllByNeedIdAndStatus(needId, Review.Status.PROCESSING);
        var acceptedAt = LocalDateTime.now(clock);
        var staleBefore = acceptedAt.minus(STALE_REVIEW_AGE);
        if (processingReviews.stream().anyMatch(review -> review.getStartedAt().isAfter(staleBefore))) {
            throw new CustomException(ReviewErrorCode.REVIEW_IN_PROGRESS);
        }

        var snapshot = requestRepository.findCriteriaSnapshot(userId, need.categoryId())
                .orElseThrow(() -> new CustomException(ReviewErrorCode.CRITERIA_NOT_FOUND));
        processingReviews.forEach(review -> review.fail("처리 시간이 초과된 심사입니다.", acceptedAt));
        var review = reviewRepository.save(new Review(needId, snapshot, acceptedAt));
        eventPublisher.publishEvent(new ReviewRequested(review.getId()));
        return new AcceptedReview(review.getNeedId(), review.getId(), review.getStatus());
    }

    record ReviewRequested(long reviewId) {
    }

    public record AcceptedReview(long needId, long reviewId, Review.Status status) {
    }
}
