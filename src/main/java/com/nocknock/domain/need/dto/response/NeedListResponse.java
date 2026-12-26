package com.nocknock.domain.need.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

@Schema(description = "열린 의뢰 목록")
public record NeedListResponse(
        List<NeedResponse> needs
) {
    public NeedListResponse {
        needs = List.copyOf(needs);
    }
}