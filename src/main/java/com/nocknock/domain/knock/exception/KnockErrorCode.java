package com.nocknock.domain.knock.exception;

import com.nocknock.global.exception.model.BaseErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum KnockErrorCode implements BaseErrorCode {

    KNOCK_NOT_FOUND("KNOCK404", "해당 지원서를 찾을 수 없습니다.", HttpStatus.NOT_FOUND);

    private final String code;
    private final String message;
    private final HttpStatus httpStatus;
}
