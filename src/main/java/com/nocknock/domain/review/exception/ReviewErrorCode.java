package com.nocknock.domain.review.exception;

import com.nocknock.global.exception.model.BaseErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum ReviewErrorCode implements BaseErrorCode {

    NEED_NOT_FOUND("NEED404", "해당 의뢰를 찾을 수 없습니다.", HttpStatus.NOT_FOUND),
    CRITERIA_NOT_FOUND("CRITERIA404", "설정된 기준을 찾을 수 없습니다.", HttpStatus.NOT_FOUND),
    NEED_CLOSED("NEED409", "종료된 의뢰는 심사할 수 없습니다.", HttpStatus.CONFLICT),
    REVIEW_IN_PROGRESS("REVIEW409", "이미 진행 중인 심사가 있습니다.", HttpStatus.CONFLICT);

    private final String code;
    private final String message;
    private final HttpStatus httpStatus;
}
