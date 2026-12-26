package com.nocknock.domain.need.exception;

import com.nocknock.global.exception.CustomException;
import lombok.Getter;

@Getter
public class NeedConflictException extends CustomException {

    private final long existingNeedId;

    public NeedConflictException(long existingNeedId) {
        super(NeedErrorCode.OPEN_NEED_EXISTS);
        this.existingNeedId = existingNeedId;
    }
}