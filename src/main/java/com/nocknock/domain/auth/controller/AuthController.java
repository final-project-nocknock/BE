package com.nocknock.domain.auth.controller;

import com.nocknock.domain.auth.dto.request.CreateUserRequest;
import com.nocknock.domain.auth.dto.response.AuthResponse;
import com.nocknock.domain.auth.service.AuthService;
import com.nocknock.domain.auth.dto.request.LoginUserRequest;
import com.nocknock.global.common.BaseResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Auth", description = "인증 API")
@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;

    @Operation(
            summary = "회원가입",
            description = "사용자를 생성하고 30일 유효 토큰을 발급합니다."
    )
    @PostMapping("/signup")
    public BaseResponse<AuthResponse> createUser(
            @Valid @RequestBody CreateUserRequest request
    ) {
        return BaseResponse.success(authService.createUser(request));
    }

    @Operation(
            summary = "로그인",
            description = "이메일과 비밀번호를 검증하고 30일 유효 토큰을 발급합니다. "
                    + "이메일이나 비밀번호가 일치하지 않으면 AUTH401을 반환합니다."
    )
    @PostMapping("/login")
    public BaseResponse<AuthResponse> createLogin(
            @Valid @RequestBody LoginUserRequest request
    ) {
        return BaseResponse.success(authService.createLogin(request));
    }
}