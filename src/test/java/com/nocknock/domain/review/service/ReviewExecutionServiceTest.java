package com.nocknock.domain.review.service;

import com.nocknock.domain.review.dto.ReviewCriteriaSnapshot;
import com.nocknock.domain.review.exception.ReviewErrorCode;
import com.nocknock.global.exception.CustomException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.core.task.TaskExecutor;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.event.TransactionalEventListenerFactory;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.Set;
import java.util.concurrent.RejectedExecutionException;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@SpringJUnitConfig(ReviewExecutionServiceTest.Config.class)
class ReviewExecutionServiceTest {

    private static final long REVIEW_ID = 22L;

    @Autowired
    private ApplicationEventPublisher events;

    @Autowired
    private TransactionTemplate transaction;

    @Autowired
    private TaskExecutor executor;

    @Autowired
    private ReviewInputService inputService;

    @Autowired
    private ProductReviewService reviewService;

    @Autowired
    private ReviewCompletionService completionService;

    @BeforeEach
    void setUp() {
        reset(executor, inputService, reviewService, completionService);
    }

    @Test
    void schedulesAfterCommitAndPassesTheSameInputToCompletion() {
        var snapshot = new ReviewCriteriaSnapshot(210_000, List.of());
        var input = new ReviewInputService.ReviewInput(REVIEW_ID, 11L, 7L, 3L, "숏패딩을 찾아요.",
                snapshot, List.of(), Set.of(1L));
        var result = new ProductReviewService.Result(0, List.of(), List.of());
        when(inputService.load(REVIEW_ID)).thenReturn(input);
        when(reviewService.review(input.needContent(), input.categoryId(), snapshot.budgetMax(),
                snapshot.criteria(), input.products(), input.previouslyDeliveredProductIds(), input.preferences())).thenReturn(result);

        transaction.executeWithoutResult(status -> {
            publishReview();
            verifyNoInteractions(executor);
        });

        verifyNoInteractions(inputService, reviewService, completionService);
        runQueuedReview();
        verify(completionService).complete(input, result);
    }

    @Test
    void doesNotScheduleWhenAcceptanceRollsBack() {
        transaction.executeWithoutResult(status -> {
            publishReview();
            status.setRollbackOnly();
        });

        verifyNoInteractions(executor, inputService, reviewService, completionService);
    }

    @Test
    void recordsFailureWithoutCallingGeminiWhenNeedIsAlreadyClosed() {
        when(inputService.load(REVIEW_ID)).thenThrow(new CustomException(ReviewErrorCode.NEED_CLOSED));

        transaction.executeWithoutResult(status -> publishReview());
        runQueuedReview();

        verifyNoInteractions(reviewService);
        verify(completionService).fail(REVIEW_ID, ReviewErrorCode.NEED_CLOSED.getMessage());
    }

    @Test
    void recordsFailureWhenExecutorRejectsTheJob() {
        doThrow(new RejectedExecutionException()).when(executor).execute(any());

        transaction.executeWithoutResult(status -> publishReview());

        verifyNoInteractions(inputService, reviewService);
        verify(completionService).fail(REVIEW_ID, "심사 요청이 많아 처리하지 못했습니다.");
    }

    @Test
    void recordsFailureWhenReviewCannotRun() {
        when(inputService.load(REVIEW_ID)).thenThrow(new IllegalStateException("조회 실패"));

        transaction.executeWithoutResult(status -> publishReview());
        runQueuedReview();

        verifyNoInteractions(reviewService);
        verify(completionService).fail(REVIEW_ID, "상품 심사를 완료하지 못했습니다.");
    }

    private void publishReview() {
        events.publishEvent(new ReviewRequestService.ReviewRequested(REVIEW_ID));
    }

    private void runQueuedReview() {
        var task = ArgumentCaptor.forClass(Runnable.class);
        verify(executor).execute(task.capture());
        task.getValue().run();
    }

    @TestConfiguration(proxyBeanMethods = false)
    @Import(ReviewExecutionService.class)
    static class Config {

        @Bean
        TransactionalEventListenerFactory transactionalEventListenerFactory() {
            return new TransactionalEventListenerFactory();
        }

        @Bean
        TaskExecutor reviewExecutor() {
            return mock(TaskExecutor.class);
        }

        @Bean
        ReviewInputService inputService() {
            return mock(ReviewInputService.class);
        }

        @Bean
        ProductReviewService reviewService() {
            return mock(ProductReviewService.class);
        }

        @Bean
        ReviewCompletionService completionService() {
            return mock(ReviewCompletionService.class);
        }

        @Bean
        TransactionTemplate transactionTemplate() {
            return new TransactionTemplate(new AbstractPlatformTransactionManager() {
                @Override
                protected Object doGetTransaction() {
                    return new Object();
                }

                @Override
                protected void doBegin(Object transaction, TransactionDefinition definition) {
                }

                @Override
                protected void doCommit(DefaultTransactionStatus status) {
                }

                @Override
                protected void doRollback(DefaultTransactionStatus status) {
                }
            });
        }
    }
}
