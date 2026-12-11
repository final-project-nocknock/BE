package com.nocknock.global.exception;

import com.nocknock.global.exception.model.BaseErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum GlobalErrorCode implements BaseErrorCode {

    BAD_REQUEST(
            "COMMON400",
            "잘못된 요청입니다.",
            HttpStatus.BAD_REQUEST
    ),

    UNAUTHORIZED(
            "COMMON401",
            "인증이 필요합니다.",
            HttpStatus.UNAUTHORIZED
    ),

    FORBIDDEN(
            "COMMON403",
            "접근 권한이 없습니다.",
            HttpStatus.FORBIDDEN
    ),

    NOT_FOUND(
            "COMMON404",
            "요청한 리소스를 찾을 수 없습니다.",
            HttpStatus.NOT_FOUND
    ),

    METHOD_NOT_ALLOWED(
            "COMMON405",
            "지원하지 않는 HTTP 메서드입니다.",
            HttpStatus.METHOD_NOT_ALLOWED
    ),

    INTERNAL_SERVER_ERROR(
            "COMMON500",
            "서버 내부 오류가 발생했습니다.",
            HttpStatus.INTERNAL_SERVER_ERROR
    );

    private final String code;
    private final String message;
    private final HttpStatus httpStatus;
}