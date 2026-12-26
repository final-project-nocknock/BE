package com.nocknock.domain.need.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

@Schema(description = "의뢰 등록 요청")
public record CreateNeedRequest(

        @NotNull
        @Positive
        @Schema(
                description = "사용자가 최종 확인한 품목 ID",
                example = "1"
        )
        Long categoryId,

        @NotBlank
        @Schema(description = "앞뒤 공백 제거 후 1~100자 의뢰 문장")
        String content

) {
}