package com.nocknock.domain.need.controller;

import com.nocknock.domain.need.dto.request.ClassifyNeedRequest;
import com.nocknock.domain.need.dto.request.CreateNeedRequest;
import com.nocknock.domain.need.dto.request.UpdateNeedRequest;
import com.nocknock.domain.need.dto.response.NeedClassificationResponse;
import com.nocknock.domain.need.dto.response.NeedCloseResponse;
import com.nocknock.domain.need.dto.response.NeedListResponse;
import com.nocknock.domain.need.dto.response.NeedResponse;
import com.nocknock.domain.need.service.NeedClassificationService;
import com.nocknock.domain.need.service.NeedCloseService;
import com.nocknock.domain.need.service.NeedQueryService;
import com.nocknock.domain.need.service.NeedService;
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
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Need", description = "품목 판별 및 의뢰 관리 API")
@SecurityRequirement(name = SwaggerConfig.BEARER_AUTH)
@RestController
@RequestMapping("/api/v1/needs")
@RequiredArgsConstructor
public class NeedController {

    private final NeedClassificationService classificationService;
    private final NeedService needService;
    private final NeedQueryService needQueryService;
    private final NeedCloseService needCloseService;

    @Operation(
            summary = "품목 판별",
            description = "품목을 판별하며 의뢰와 기준은 저장하지 않습니다."
    )
    @PostMapping("/classify")
    public BaseResponse<NeedClassificationResponse> classifyNeed(
            @Parameter(hidden = true)
            @AuthenticationPrincipal AuthenticatedUser user,
            @Valid @RequestBody ClassifyNeedRequest request
    ) {
        return BaseResponse.success(
                classificationService.classifyNeed(
                        userId(user),
                        request.content()
                )
        );
    }

    @Operation(
            summary = "의뢰 등록 및 최초 심사 접수",
            description = "의뢰와 심사 사본을 저장하고 비동기 심사를 접수합니다."
    )
    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    public BaseResponse<NeedResponse> createNeed(
            @Parameter(hidden = true)
            @AuthenticationPrincipal AuthenticatedUser user,
            @Valid @RequestBody CreateNeedRequest request
    ) {
        return BaseResponse.accepted(
                needService.createNeed(userId(user), request),
                "요청이 성공적으로 처리되었습니다."
        );
    }

    @Operation(
            summary = "열린 의뢰 목록 조회",
            description = "status는 OPEN만 허용하며 최신 생성 순서로 조회합니다."
    )
    @GetMapping
    public BaseResponse<NeedListResponse> getOpenNeeds(
            @Parameter(hidden = true)
            @AuthenticationPrincipal AuthenticatedUser user,
            @RequestParam String status
    ) {
        return BaseResponse.success(
                needQueryService.getOpenNeeds(userId(user), status)
        );
    }

    @Operation(
            summary = "의뢰 및 최신 심사 상태 조회",
            description = "본인 의뢰의 최신 심사와 미결정 지원서 수를 조회합니다."
    )
    @GetMapping("/{needId}")
    public BaseResponse<NeedResponse> getNeed(
            @Parameter(hidden = true)
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable long needId
    ) {
        return BaseResponse.success(
                needQueryService.getNeed(userId(user), needId)
        );
    }

    @Operation(
            summary = "의뢰 마치기",
            description = "의뢰를 종료하고 WAITING·OPENED 지원서만 만료합니다."
    )
    @PatchMapping("/{needId}")
    public BaseResponse<NeedCloseResponse> updateNeed(
            @Parameter(hidden = true)
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable long needId,
            @Valid @RequestBody UpdateNeedRequest request
    ) {
        return BaseResponse.success(
                needCloseService.updateNeedClosed(userId(user), needId)
        );
    }

    private long userId(AuthenticatedUser user) {
        if (user == null) {
            throw new CustomException(GlobalErrorCode.UNAUTHORIZED);
        }

        return user.userId();
    }
}