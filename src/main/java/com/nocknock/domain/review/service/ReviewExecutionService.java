package com.nocknock.domain.review.service;

import com.nocknock.domain.review.exception.ReviewErrorCode;
import com.nocknock.global.exception.CustomException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.task.TaskExecutor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.RejectedExecutionException;

@Slf4j
@Service
public class ReviewExecutionService {

    private final TaskExecutor executor;
    private final ReviewInputService inputService;
    private final ProductReviewService reviewService;
    private final ReviewCompletionService completionService;

    public ReviewExecutionService(
            @Qualifier("reviewExecutor") TaskExecutor executor,
            ReviewInputService inputService,
            ProductReviewService reviewService,
            ReviewCompletionService completionService
    ) {
        this.executor = executor;
        this.inputService = inputService;
        this.reviewService = reviewService;
        this.completionService = completionService;
    }

    @TransactionalEventListener
    public void schedule(
            ReviewRequestService.ReviewRequested event
    ) {
        long reviewId = event.reviewId();

        try {
            executor.execute(
                    () -> executeReview(reviewId)
            );

        } catch (RejectedExecutionException exception) {
            log.warn(
                    "심사 실행 대기열에 등록하지 못했습니다. reviewId={}",
                    reviewId
            );

            completionService.fail(
                    reviewId,
                    "심사 요청이 많아 처리하지 못했습니다."
            );
        }
    }

    public void acceptInitialReview(long reviewId) {
        if (!TransactionSynchronizationManager
                .isActualTransactionActive()) {
            throw new IllegalStateException(
                    "최초 심사는 의뢰 저장 트랜잭션 안에서 접수해야 합니다."
            );
        }

        var committed = new CompletableFuture<Boolean>();

        TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {
                    @Override
                    public void afterCompletion(int status) {
                        committed.complete(
                                status == STATUS_COMMITTED
                        );
                    }
                }
        );

        try {
            executor.execute(() -> {
                if (committed.join()) {
                    executeReview(reviewId);
                }
            });

        } catch (RejectedExecutionException exception) {
            throw new CustomException(
                    ReviewErrorCode.REVIEW_UNAVAILABLE
            );
        }
    }

    private void executeReview(long reviewId) {
        try {
            var input = inputService.load(reviewId);
            var snapshot = input.criteriaSnapshot();

            var result = reviewService.review(
                    input.needContent(),
                    input.categoryId(),
                    snapshot.budgetMax(),
                    snapshot.criteria(),
                    input.products(),
                    input.previouslyDeliveredProductIds(),
                    input.preferences()
            );

            completionService.complete(input, result);

        } catch (RuntimeException exception) {
            if (exception instanceof CustomException customException
                    && customException.getErrorCode()
                    == ReviewErrorCode.NEED_CLOSED) {
                completionService.fail(
                        reviewId,
                        ReviewErrorCode.NEED_CLOSED.getMessage()
                );
                return;
            }

            log.warn(
                    "심사를 완료하지 못했습니다. reviewId={}, errorType={}",
                    reviewId,
                    exception.getClass().getSimpleName()
            );

            completionService.fail(
                    reviewId,
                    "상품 심사를 완료하지 못했습니다."
            );
        }
    }
}