package com.nocknock.domain.category.dto.response;

import com.nocknock.domain.category.entity.Category.ChipType;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

@Schema(description = "품목 정보")
public record CategoryResponse(

        @Schema(description = "품목 ID", example = "1")
        Long categoryId,

        @Schema(description = "품목명", example = "숏패딩")
        String name,

        @Schema(description = "품목별 추천 조건 칩")
        List<RecommendedChipResponse> recommendedChips

) {

    @Schema(description = "추천 조건 칩")
    public record RecommendedChipResponse(

            @Schema(
                    description = "조건 종류",
                    example = "MUST_HAVE",
                    allowableValues = {"MUST_HAVE", "AVOID"}
            )
            ChipType type,

            @Schema(description = "같은 종류 내 표시 순서", example = "1")
            int order,

            @Schema(description = "추천 조건 문구", example = "거위털 충전재")
            String content

    ) {
    }
}