package com.nocknock.domain.user.dto.response;

import com.nocknock.domain.user.entity.User;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Getter;

import java.time.Instant;
import java.time.ZoneOffset;

@Getter
@AllArgsConstructor
@Schema(description = "사용자 정보")
public class UserResponse {

    @Schema(description = "사용자 ID")
    private final Long userId;

    @Schema(description = "이메일")
    private final String email;

    @Schema(description = "온보딩 완료 여부")
    private final boolean onboardingCompleted;

    @Schema(description = "온보딩 완료 시각(UTC)")
    private final Instant onboardingCompletedAt;

    @Schema(description = "가입 시각(UTC)")
    private final Instant createdAt;

    public static UserResponse from(User user) {
        return new UserResponse(
                user.getId(),
                user.getEmail(),
                user.getOnboardingCompletedAt() != null,
                user.getOnboardingCompletedAt() == null
                        ? null
                        : user.getOnboardingCompletedAt()
                        .toInstant(ZoneOffset.UTC),
                user.getCreatedAt().toInstant(ZoneOffset.UTC)
        );
    }
}