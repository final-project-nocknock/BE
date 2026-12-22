package com.nocknock.domain.category.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

@Schema(description = "품목 목록 조회 응답")
public record CategoryListResponse(

        @Schema(description = "지원 품목 목록. 없으면 빈 배열")
        List<CategoryResponse> categories

) {
}