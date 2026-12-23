package com.nocknock.domain.criteria.controller;

import com.nocknock.domain.criteria.dto.request.UpdateCriteriaRequest;
import com.nocknock.domain.criteria.dto.response.CriteriaListResponse;
import com.nocknock.domain.criteria.dto.response.CriteriaResponse;
import com.nocknock.domain.criteria.service.CriteriaService;
import com.nocknock.global.common.BaseResponse;
import com.nocknock.global.config.SwaggerConfig;
import com.nocknock.global.exception.CustomException;
import com.nocknock.global.exception.GlobalErrorCode;
import com.nocknock.security.principal.AuthenticatedUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Criteria", description = "사용자 기준 관리 API")
@SecurityRequirement(name = SwaggerConfig.BEARER_AUTH)
@RestController
@RequestMapping("/api/v1/criteria")
@RequiredArgsConstructor
public class CriteriaController {

    private final CriteriaService criteriaService;

    @Operation(
            summary = "내 기준 전체 조회",
            description = "인증 사용자가 저장한 품목별 기준과 조건 개수를 조회합니다."
    )
    @GetMapping
    public BaseResponse<CriteriaListResponse> getCriteria(
            @Parameter(hidden = true)
            @AuthenticationPrincipal AuthenticatedUser user
    ) {
        return BaseResponse.success(
                criteriaService.getCriteria(getUserId(user))
        );
    }

    @Operation(
            summary = "품목 기준 조회",
            description = "해당 품목의 사용자 기준을 조회합니다. 미저장 시 404입니다."
    )
    @GetMapping("/{categoryId}")
    public BaseResponse<CriteriaResponse> getCriteria(
            @Parameter(hidden = true)
            @AuthenticationPrincipal AuthenticatedUser user,
            @Parameter(description = "품목 ID. 양의 정수")
            @PathVariable("categoryId") Long categoryId
    ) {
        return BaseResponse.success(
                criteriaService.getCriteria(
                        getUserId(user), categoryId
                )
        );
    }

    @Operation(
            summary = "기준 저장",
            description = "없으면 생성하고 있으면 예산과 조건 전체를 교체합니다. "
                    + "저장만으로 심사를 실행하지 않습니다."
    )
    @PutMapping("/{categoryId}")
    public BaseResponse<CriteriaResponse> updateCriteria(
            @Parameter(hidden = true)
            @AuthenticationPrincipal AuthenticatedUser user,
            @Parameter(description = "품목 ID. 양의 정수")
            @PathVariable("categoryId") Long categoryId,
            @Valid @RequestBody UpdateCriteriaRequest request
    ) {
        return BaseResponse.success(
                criteriaService.updateCriteria(
                        getUserId(user), categoryId, request
                )
        );
    }

    private long getUserId(AuthenticatedUser user) {
        if (user == null) {
            throw new CustomException(
                    GlobalErrorCode.UNAUTHORIZED
            );
        }

        return user.userId();
    }
}