package com.nocknock.domain.category.controller;

import com.nocknock.domain.category.dto.response.CategoryListResponse;
import com.nocknock.domain.category.service.CategoryService;
import com.nocknock.global.common.BaseResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.nocknock.global.config.SwaggerConfig;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;

@RestController
@RequestMapping("/api/v1/categories")
@RequiredArgsConstructor
@Tag(name = "Category", description = "품목 관련 API")
public class CategoryController {

    private final CategoryService categoryService;

    @SecurityRequirement(name = SwaggerConfig.BEARER_AUTH)
    @GetMapping
    @Operation(
            summary = "품목 목록 조회",
            description = "지원 품목과 품목별 추천 조건 칩을 조회합니다."
    )
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "401", description = "인증 필요")
    @ApiResponse(responseCode = "500", description = "서버 내부 오류")
    public BaseResponse<CategoryListResponse> getCategories() {
        return BaseResponse.success(categoryService.getCategories());
    }
}