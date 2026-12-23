package com.nocknock.domain.knock.controller;

import com.nocknock.domain.knock.dto.request.KnockReturnRequest;
import com.nocknock.domain.knock.dto.response.KnockAdmitResponse;
import com.nocknock.domain.knock.dto.response.KnockDetailResponse;
import com.nocknock.domain.knock.dto.response.KnockListResponse;
import com.nocknock.domain.knock.dto.response.KnockReturnResponse;
import com.nocknock.domain.knock.service.KnockAdmitService;
import com.nocknock.domain.knock.service.KnockDetailService;
import com.nocknock.domain.knock.service.KnockQueryService;
import com.nocknock.domain.knock.service.KnockReturnService;
import com.nocknock.global.common.BaseResponse;
import com.nocknock.global.config.SwaggerConfig;
import com.nocknock.global.exception.CustomException;
import com.nocknock.global.exception.GlobalErrorCode;
import com.nocknock.security.principal.AuthenticatedUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@Tag(name = "Knock", description = "지원서 API")
@SecurityRequirement(name = SwaggerConfig.BEARER_AUTH)
@RestController
@RequestMapping(value = "/api/v1/knocks", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiredArgsConstructor
public class KnockController {

    private final KnockQueryService knockQueryService;
    private final KnockDetailService knockDetailService;
    private final KnockAdmitService knockAdmitService;
    private final KnockReturnService knockReturnService;

    @Operation(summary = "지원서 목록 조회", description = "대기 중이거나 열어 본 미결정 지원서를 조회합니다.")
    @ApiResponse(responseCode = "200", description = "조회 성공", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "COMMON400 · 잘못된 심사 ID",
            content = @Content(schema = @Schema(implementation = BaseResponse.class)))
    @ApiResponse(responseCode = "401", description = "COMMON401 · 인증 필요",
            content = @Content(schema = @Schema(implementation = BaseResponse.class)))
    @ApiResponse(responseCode = "500", description = "COMMON500 · 서버 오류",
            content = @Content(schema = @Schema(implementation = BaseResponse.class)))
    @GetMapping
    public BaseResponse<KnockListResponse> getKnocks(
            @Parameter(description = "조회할 심사 ID", example = "1",
                    schema = @Schema(type = "integer", format = "int64", minimum = "1"))
            @RequestParam(name = "reviewId", required = false) String reviewId,
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser user
    ) {
        return BaseResponse.success(knockQueryService.getUndecidedKnocks(getUserId(user), parseReviewId(reviewId)));
    }

    @Operation(summary = "지원서 상세 조회", description = "상품과 심사 당시 점검 결과를 조회하고 최초 열람을 기록합니다.")
    @ApiResponse(responseCode = "200", description = "조회 성공", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "COMMON400 · 잘못된 지원서 ID",
            content = @Content(schema = @Schema(implementation = BaseResponse.class)))
    @ApiResponse(responseCode = "401", description = "COMMON401 · 인증 필요",
            content = @Content(schema = @Schema(implementation = BaseResponse.class)))
    @ApiResponse(responseCode = "404", description = "KNOCK404 · 지원서 없음",
            content = @Content(schema = @Schema(implementation = BaseResponse.class)))
    @ApiResponse(responseCode = "500", description = "COMMON500 · 서버 오류",
            content = @Content(schema = @Schema(implementation = BaseResponse.class)))
    @GetMapping("/{knockId}")
    public BaseResponse<KnockDetailResponse> getKnock(
            @Parameter(description = "조회할 지원서 ID", example = "1")
            @PathVariable("knockId") @Positive long knockId,
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser user
    ) {
        return BaseResponse.success(knockDetailService.getKnock(getUserId(user), knockId));
    }

    @Operation(summary = "지원서 들여보내기", description = "열어 본 지원서를 들여보내고 결정 시각을 기록합니다.")
    @ApiResponse(responseCode = "200", description = "들여보내기 성공", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "COMMON400 · 잘못된 지원서 ID",
            content = @Content(schema = @Schema(implementation = BaseResponse.class)))
    @ApiResponse(responseCode = "401", description = "COMMON401 · 인증 필요",
            content = @Content(schema = @Schema(implementation = BaseResponse.class)))
    @ApiResponse(responseCode = "404", description = "KNOCK404 · 지원서 없음",
            content = @Content(schema = @Schema(implementation = BaseResponse.class)))
    @ApiResponse(responseCode = "409", description = "KNOCK409 · 처리할 수 없는 상태",
            content = @Content(schema = @Schema(implementation = BaseResponse.class)))
    @ApiResponse(responseCode = "500", description = "COMMON500 · 서버 오류",
            content = @Content(schema = @Schema(implementation = BaseResponse.class)))
    @PostMapping("/{knockId}/admit")
    public BaseResponse<KnockAdmitResponse> admitKnock(
            @Parameter(description = "들여보낼 지원서 ID", example = "1")
            @PathVariable("knockId") @Positive long knockId,
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser user
    ) {
        return BaseResponse.success(knockAdmitService.admit(getUserId(user), knockId));
    }

    @Operation(summary = "지원서 돌려보내기", description = "열어 본 지원서를 돌려보내고 선택한 이유를 저장합니다. "
            + "가격이 부담스러운 경우 예산을 제안하고, 같은 의뢰에 남은 미결정 지원서 ID를 반환합니다.")
    @ApiResponse(responseCode = "200", description = "돌려보내기 성공", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "COMMON400 · 잘못된 지원서 ID 또는 요청 형식 / FEEDBACK400 · 잘못된 이유 또는 메모",
            content = @Content(schema = @Schema(implementation = BaseResponse.class)))
    @ApiResponse(responseCode = "401", description = "COMMON401 · 인증 필요",
            content = @Content(schema = @Schema(implementation = BaseResponse.class)))
    @ApiResponse(responseCode = "404", description = "KNOCK404 · 지원서 없음",
            content = @Content(schema = @Schema(implementation = BaseResponse.class)))
    @ApiResponse(responseCode = "409", description = "KNOCK409 · 처리할 수 없는 상태",
            content = @Content(schema = @Schema(implementation = BaseResponse.class)))
    @ApiResponse(responseCode = "500", description = "COMMON500 · 서버 오류",
            content = @Content(schema = @Schema(implementation = BaseResponse.class)))
    @PostMapping(value = "/{knockId}/return", consumes = MediaType.APPLICATION_JSON_VALUE)
    public BaseResponse<KnockReturnResponse> returnKnock(
            @Parameter(description = "돌려보낼 지원서 ID", example = "1")
            @PathVariable("knockId") @Positive long knockId,
            @Valid @RequestBody KnockReturnRequest request,
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser user
    ) {
        long userId = getUserId(user);
        request.validateFeedback();
        return BaseResponse.success(knockReturnService.returnKnock(userId, knockId, request.reasons(), List.of(), request.memo()));
    }

    private Long parseReviewId(String reviewId) {
        if (reviewId == null) {
            return null;
        }
        long id;
        try {
            id = Long.parseLong(reviewId);
        } catch (NumberFormatException exception) {
            throw new CustomException(GlobalErrorCode.BAD_REQUEST);
        }
        if (id <= 0) {
            throw new CustomException(GlobalErrorCode.BAD_REQUEST);
        }
        return id;
    }

    private long getUserId(AuthenticatedUser user) {
        if (user == null) {
            throw new CustomException(GlobalErrorCode.UNAUTHORIZED);
        }
        return user.userId();
    }
}
