package com.nocknock.domain.need.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

@Schema(description = "품목 판별 요청")
public record ClassifyNeedRequest(

        @NotBlank
        @Schema(
                description = "앞뒤 공백 제거 후 1~100자 의뢰 문장",
                example = "등교할 때 입을 숏패딩을 찾아요."
        )
        String content

) {
}