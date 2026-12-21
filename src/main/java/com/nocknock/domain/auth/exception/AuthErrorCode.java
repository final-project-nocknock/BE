package com.nocknock.domain.auth.exception;

import com.nocknock.global.exception.model.BaseErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum AuthErrorCode implements BaseErrorCode {

    INVALID_CREDENTIALS(
            "AUTH401",
            "이메일이나 비밀번호가 맞지 않습니다.",
            HttpStatus.UNAUTHORIZED
    ),

    EMAIL_ALREADY_EXISTS(
            "AUTH409",
            "이미 가입된 이메일입니다.",
            HttpStatus.CONFLICT
    );

    private final String code;
    private final String message;
    private final HttpStatus httpStatus;
}