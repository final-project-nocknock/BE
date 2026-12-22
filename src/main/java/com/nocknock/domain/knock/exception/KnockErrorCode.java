package com.nocknock.domain.knock.exception;

import com.nocknock.global.exception.model.BaseErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum KnockErrorCode implements BaseErrorCode {

    KNOCK_NOT_FOUND("KNOCK404", "해당 지원서를 찾을 수 없습니다.", HttpStatus.NOT_FOUND),
    KNOCK_CONFLICT("KNOCK409", "현재 상태에서는 지원서를 처리할 수 없습니다.", HttpStatus.CONFLICT),
    INVALID_FEEDBACK("FEEDBACK400", "돌려보내기 이유가 올바르지 않습니다.", HttpStatus.BAD_REQUEST);

    private final String code;
    private final String message;
    private final HttpStatus httpStatus;
}
