package com.nocknock.domain.need.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

@Schema(description = "의뢰 종료 요청")
public record UpdateNeedRequest(
        @Schema(
                description = "변경할 의뢰 상태",
                example = "CLOSED",
                allowableValues = {"CLOSED"}
        )
        @NotBlank
        @Pattern(regexp = "CLOSED")
        String status
) {
}