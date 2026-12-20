package com.nocknock.domain.review.controller;

import com.nocknock.domain.review.service.ReviewRequestService;
import com.nocknock.domain.review.service.ReviewRequestService.AcceptedReview;
import com.nocknock.global.common.BaseResponse;
import com.nocknock.global.exception.CustomException;
import com.nocknock.global.exception.GlobalErrorCode;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Review", description = "심사 API")
@RestController
@RequiredArgsConstructor
public class ReviewController {

    private final ReviewRequestService reviewRequestService;

    @Operation(summary = "재심사 요청")
    @SecurityRequirement(name = "bearerAuth")
    @PostMapping("/api/v1/needs/{needId}/reviews")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public BaseResponse<AcceptedReview> requestReview(
            @PathVariable("needId") @Positive long needId,
            @Parameter(hidden = true) Authentication authentication
    ) {
        long userId = getUserId(authentication);
        var accepted = reviewRequestService.requestReview(needId, userId);
        return BaseResponse.accepted(accepted, "심사 요청이 접수되었습니다.");
    }

    private long getUserId(Authentication authentication) {
        if (authentication != null && authentication.isAuthenticated()) {
            try {
                long userId = Long.parseLong(authentication.getName());
                if (userId > 0) {
                    return userId;
                }
            } catch (NumberFormatException exception) {
                throw new CustomException(GlobalErrorCode.UNAUTHORIZED);
            }
        }
        throw new CustomException(GlobalErrorCode.UNAUTHORIZED);
    }
}
