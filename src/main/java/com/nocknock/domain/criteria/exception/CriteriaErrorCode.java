package com.nocknock.domain.criteria.exception;

import com.nocknock.global.exception.model.BaseErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum CriteriaErrorCode implements BaseErrorCode {

    REQUIRED_FOR_NEED(
            "CRITERIA409",
            "먼저 출입 조건을 설정해 주세요.",
            HttpStatus.CONFLICT
    ),
    INVALID_CRITERIA(
            "CRITERIA400",
            "출입 조건을 확인해 주세요.",
            HttpStatus.BAD_REQUEST
    ),
    DUPLICATE_CONTENT(
            "CRITERIA400_1",
            "같은 조건은 중복해서 저장할 수 없습니다.",
            HttpStatus.BAD_REQUEST
    ),
    INVALID_CHIP(
            "CRITERIA400_2",
            "해당 품목의 추천 조건을 확인해 주세요.",
            HttpStatus.BAD_REQUEST
    ),
    CRITERIA_NOT_FOUND(
            "CRITERIA404",
            "저장된 출입 조건이 없습니다.",
            HttpStatus.NOT_FOUND
    );

    private final String code;
    private final String message;
    private final HttpStatus httpStatus;
}