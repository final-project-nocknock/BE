package com.nocknock.domain.need.service;

import com.nocknock.global.exception.CustomException;
import com.nocknock.global.exception.GlobalErrorCode;

final class NeedText {

    private static final int MAX_CONTENT_LENGTH = 100;

    private NeedText() {
    }

    static String normalize(String content) {
        if (content == null) {
            throw new CustomException(
                    GlobalErrorCode.BAD_REQUEST
            );
        }

        String normalized = content.strip();

        if (normalized.isBlank()
                || normalized.codePointCount(
                0,
                normalized.length()
        ) > MAX_CONTENT_LENGTH) {
            throw new CustomException(
                    GlobalErrorCode.BAD_REQUEST
            );
        }

        return normalized;
    }
}