package com.nocknock.global.health;

import com.nocknock.global.exception.model.BaseErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum HealthErrorCode implements BaseErrorCode {

    NOT_READY(
            "INFRA503",
            "현재 요청을 처리할 준비가 되지 않았습니다.",
            HttpStatus.SERVICE_UNAVAILABLE
    );

    private final String code;
    private final String message;
    private final HttpStatus httpStatus;
}