package com.nocknock.domain.auth.dto.request;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;

import java.util.Locale;

@Getter
@Schema(description = "회원가입 요청")
public class CreateUserRequest {

    @NotBlank(message = "이메일을 입력해 주세요.")
    @Email(message = "올바른 이메일 형식으로 입력해 주세요.")
    @Size(max = 255, message = "이메일은 255자 이하여야 합니다.")
    @Schema(
            description = "이메일. 앞뒤 공백 제거 후 소문자로 정규화합니다.",
            example = "user@example.com"
    )
    private final String email;

    @NotBlank(message = "비밀번호를 입력해 주세요.")
    @Size(
            min = 8,
            max = 64,
            message = "비밀번호는 8자 이상 64자 이하여야 합니다."
    )
    @Schema(
            description = "비밀번호. 공백 제거 및 대소문자 변환 없이 사용합니다.",
            accessMode = Schema.AccessMode.WRITE_ONLY
    )
    private final String password;

    @JsonCreator
    public CreateUserRequest(
            @JsonProperty("email") String email,
            @JsonProperty("password") String password
    ) {
        this.email = email == null
                ? null
                : email.strip().toLowerCase(Locale.ROOT);
        this.password = password;
    }
}