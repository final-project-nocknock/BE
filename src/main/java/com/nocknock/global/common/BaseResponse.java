package com.nocknock.global.common;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public class BaseResponse<T> {

    private final boolean success;
    private final String code;
    private final String message;
    private final T data;

    public static <T> BaseResponse<T> success(T data) {
        return new BaseResponse<>(
                true,
                "COMMON200",
                "요청이 성공적으로 처리되었습니다.",
                data
        );
    }

    public static <T> BaseResponse<T> created(T data) {
        return new BaseResponse<>(
                true,
                "COMMON201",
                "리소스가 성공적으로 생성되었습니다.",
                data
        );
    }

    public static <T> BaseResponse<T> accepted(T data, String message) {
        return new BaseResponse<>(true, "COMMON202", message, data);
    }

    public static <T> BaseResponse<T> error(
            String code, String message
    ) {
        return new BaseResponse<>(
                false,
                code,
                message,
                null
        );
    }
}
