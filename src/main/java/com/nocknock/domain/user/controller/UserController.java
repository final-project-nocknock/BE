package com.nocknock.domain.user.controller;

import com.nocknock.domain.user.dto.response.UserResponse;
import com.nocknock.domain.user.service.UserService;
import com.nocknock.global.common.BaseResponse;
import com.nocknock.global.exception.CustomException;
import com.nocknock.global.exception.GlobalErrorCode;
import com.nocknock.security.principal.AuthenticatedUser;
import com.nocknock.global.config.SwaggerConfig;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.PatchMapping;

@Tag(name = "User", description = "사용자 API")
@RestController
@RequestMapping("/api/v1/users")
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;

    @Operation(
            summary = "내 정보 조회",
            description = "인증된 사용자의 정보와 온보딩 완료 여부를 조회합니다."
    )
    @SecurityRequirement(name = SwaggerConfig.BEARER_AUTH)
    @GetMapping("/me")
    public BaseResponse<UserResponse> getMe(
            @Parameter(hidden = true)
            @AuthenticationPrincipal AuthenticatedUser user
    ) {
        if (user == null) {
            throw new CustomException(GlobalErrorCode.UNAUTHORIZED);
        }

        return BaseResponse.success(
                userService.getUser(user.userId())
        );
    }
    @Operation(
            summary = "온보딩 완료",
            description = "인증된 사용자의 최초 온보딩 완료 시각을 기록합니다. "
                    + "반복 호출해도 기존 완료 시각을 유지합니다. 요청 본문은 필요하지 않습니다."
    )
    @SecurityRequirement(name = SwaggerConfig.BEARER_AUTH)
    @PatchMapping("/me/onboarding")
    public BaseResponse<UserResponse> updateOnboardingCompletion(
            @Parameter(hidden = true)
            @AuthenticationPrincipal AuthenticatedUser user
    ) {
        if (user == null) {
            throw new CustomException(GlobalErrorCode.UNAUTHORIZED);
        }

        return BaseResponse.success(
                userService.updateOnboardingCompletion(user.userId())
        );
    }
}