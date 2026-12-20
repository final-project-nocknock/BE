package com.nocknock.domain.review.service;

import com.nocknock.domain.review.dto.ReviewCriteriaSnapshot;
import com.nocknock.domain.review.dto.ReviewCriterion;
import com.nocknock.domain.review.entity.Review;
import com.nocknock.domain.review.exception.ReviewErrorCode;
import com.nocknock.domain.review.repository.ReviewRepository;
import com.nocknock.domain.review.repository.ReviewRequestRepository;
import com.nocknock.global.exception.CustomException;
import com.nocknock.global.exception.GlobalErrorCode;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ReviewRequestServiceTest {

    private static final long NEED_ID = 11L;
    private static final long USER_ID = 7L;
    private static final long CATEGORY_ID = 3L;
    private static final long REVIEW_ID = 22L;

    private final ReviewRequestRepository requestRepository = mock(ReviewRequestRepository.class);
    private final ReviewRepository reviewRepository = mock(ReviewRepository.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-19T12:00:00Z"), ZoneOffset.UTC);
    private final ReviewRequestService service = new ReviewRequestService(requestRepository, reviewRepository, events, clock);

    @Test
    void locksTheNeedBeforeCheckingForDuplicatesAndSavesTheCriteriaSnapshot() {
        var snapshot = new ReviewCriteriaSnapshot(210_000,
                List.of(new ReviewCriterion(31L, ReviewCriterion.Type.MUST_HAVE, "물세탁 가능")));
        prepareSuccessfulRequest(snapshot);

        var response = service.requestReview(NEED_ID, USER_ID);

        assertEquals(new ReviewRequestService.AcceptedReview(NEED_ID, REVIEW_ID, Review.Status.PROCESSING), response);
        var order = inOrder(requestRepository, reviewRepository, events);
        order.verify(requestRepository).findOwnedNeedForUpdate(NEED_ID, USER_ID);
        order.verify(reviewRepository).findAllByNeedIdAndStatus(NEED_ID, Review.Status.PROCESSING);
        order.verify(requestRepository).findCriteriaSnapshot(USER_ID, CATEGORY_ID);
        order.verify(reviewRepository).save(any(Review.class));
        order.verify(events).publishEvent(new ReviewRequestService.ReviewRequested(REVIEW_ID));
    }

    @Test
    void acceptsABudgetWithoutAdditionalCriteria() {
        prepareSuccessfulRequest(new ReviewCriteriaSnapshot(210_000, List.of()));

        assertEquals(Review.Status.PROCESSING, service.requestReview(NEED_ID, USER_ID).status());
    }

    @Test
    void rejectsAnInvalidNeedId() {
        var error = assertThrows(CustomException.class, () -> service.requestReview(0L, USER_ID));

        assertEquals(GlobalErrorCode.BAD_REQUEST, error.getErrorCode());
        verifyNoInteractions(requestRepository, reviewRepository);
    }

    @Test
    void returnsNotFoundWhenTheNeedDoesNotExistOrIsOwnedByAnotherUser() {
        when(requestRepository.findOwnedNeedForUpdate(NEED_ID, USER_ID)).thenReturn(Optional.empty());

        var error = assertThrows(CustomException.class, () -> service.requestReview(NEED_ID, USER_ID));

        assertEquals(ReviewErrorCode.NEED_NOT_FOUND, error.getErrorCode());
        verifyNoInteractions(reviewRepository);
    }

    @Test
    void rejectsAClosedNeed() {
        when(requestRepository.findOwnedNeedForUpdate(NEED_ID, USER_ID))
                .thenReturn(Optional.of(new ReviewRequestRepository.LockedNeed(CATEGORY_ID, "CLOSED")));

        var error = assertThrows(CustomException.class, () -> service.requestReview(NEED_ID, USER_ID));

        assertEquals(ReviewErrorCode.NEED_CLOSED, error.getErrorCode());
        verifyNoInteractions(reviewRepository);
    }

    @Test
    void rejectsAnotherRequestWhenAReviewIsAlreadyProcessing() {
        prepareOpenNeed();
        var activeReview = new Review(NEED_ID, new ReviewCriteriaSnapshot(210_000, List.of()),
                LocalDateTime.now(clock).minusMinutes(15).plusSeconds(1));
        when(reviewRepository.findAllByNeedIdAndStatus(NEED_ID, Review.Status.PROCESSING))
                .thenReturn(List.of(activeReview));

        var error = assertThrows(CustomException.class, () -> service.requestReview(NEED_ID, USER_ID));

        assertEquals(ReviewErrorCode.REVIEW_IN_PROGRESS, error.getErrorCode());
        assertEquals(Review.Status.PROCESSING, activeReview.getStatus());
        verify(requestRepository, never()).findCriteriaSnapshot(USER_ID, CATEGORY_ID);
        verify(reviewRepository, never()).save(any(Review.class));
        verifyNoInteractions(events);
    }

    @Test
    void failsTheExpiredReviewAndAcceptsAnotherWithTheCurrentCriteria() {
        var oldSnapshot = new ReviewCriteriaSnapshot(210_000, List.of());
        var newSnapshot = new ReviewCriteriaSnapshot(190_000, List.of());
        var staleReview = new Review(NEED_ID, oldSnapshot, LocalDateTime.now(clock).minusMinutes(15));
        ReflectionTestUtils.setField(staleReview, "id", REVIEW_ID - 1);
        prepareSuccessfulRequest(newSnapshot);
        when(reviewRepository.findAllByNeedIdAndStatus(NEED_ID, Review.Status.PROCESSING))
                .thenReturn(List.of(staleReview));

        var response = service.requestReview(NEED_ID, USER_ID);

        assertEquals(new ReviewRequestService.AcceptedReview(NEED_ID, REVIEW_ID, Review.Status.PROCESSING), response);
        assertEquals(Review.Status.FAILED, staleReview.getStatus());
        assertEquals(LocalDateTime.now(clock), staleReview.getCompletedAt());
        assertEquals("처리 시간이 초과된 심사입니다.", staleReview.getErrorMessage());
        assertEquals(oldSnapshot, staleReview.getCriteriaSnapshot());
        verify(events).publishEvent(new ReviewRequestService.ReviewRequested(REVIEW_ID));
    }

    @Test
    void rejectsARequestWhenThereIsNoSavedCriteriaSet() {
        prepareOpenNeed();
        when(requestRepository.findCriteriaSnapshot(USER_ID, CATEGORY_ID)).thenReturn(Optional.empty());

        var error = assertThrows(CustomException.class, () -> service.requestReview(NEED_ID, USER_ID));

        assertEquals(ReviewErrorCode.CRITERIA_NOT_FOUND, error.getErrorCode());
        verify(reviewRepository, never()).save(any(Review.class));
    }

    private void prepareOpenNeed() {
        when(requestRepository.findOwnedNeedForUpdate(NEED_ID, USER_ID))
                .thenReturn(Optional.of(new ReviewRequestRepository.LockedNeed(CATEGORY_ID, "OPEN")));
    }

    private void prepareSuccessfulRequest(ReviewCriteriaSnapshot snapshot) {
        prepareOpenNeed();
        when(requestRepository.findCriteriaSnapshot(USER_ID, CATEGORY_ID)).thenReturn(Optional.of(snapshot));
        when(reviewRepository.save(any(Review.class))).thenAnswer(invocation -> {
            Review review = invocation.getArgument(0);
            assertEquals(NEED_ID, review.getNeedId());
            assertEquals(snapshot, review.getCriteriaSnapshot());
            assertEquals(Review.Status.PROCESSING, review.getStatus());
            assertEquals(LocalDateTime.now(clock), review.getStartedAt());
            ReflectionTestUtils.setField(review, "id", REVIEW_ID);
            return review;
        });
    }
}
