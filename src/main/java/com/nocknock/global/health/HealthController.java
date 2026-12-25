package com.nocknock.global.health;

import com.nocknock.global.common.BaseResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Health", description = "운영 상태 확인 API")
@RestController
@RequestMapping("/api/v1/health")
@RequiredArgsConstructor
public class HealthController {

    private final HealthService healthService;

    @Operation(
            summary = "서버 생존 확인",
            description = "DB와 외부 API를 호출하지 않습니다."
    )
    @GetMapping("/live")
    public BaseResponse<HealthResponse> getLiveness() {
        return BaseResponse.success(new HealthResponse("UP"));
    }

    @Operation(
            summary = "서비스 준비 확인",
            description = "필수 DB 접근과 심사 실행기 상태를 확인합니다."
    )
    @GetMapping("/ready")
    public BaseResponse<HealthResponse> getReadiness() {
        return BaseResponse.success(healthService.getReadiness());
    }
}