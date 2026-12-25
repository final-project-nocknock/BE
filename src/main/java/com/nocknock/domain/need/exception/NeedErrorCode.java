package com.nocknock.domain.need.exception;

import com.nocknock.global.exception.model.BaseErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum NeedErrorCode implements BaseErrorCode {

    OPEN_NEED_EXISTS(
            "NEED409",
            "해당 품목에 진행 중인 의뢰가 있습니다.",
            HttpStatus.CONFLICT
    ),

    NEED_NOT_FOUND(
            "NEED404",
            "해당 의뢰를 찾을 수 없습니다.",
            HttpStatus.NOT_FOUND
    );

    private final String code;
    private final String message;
    private final HttpStatus httpStatus;
}