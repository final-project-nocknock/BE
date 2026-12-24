package com.nocknock.global.exception;

import com.nocknock.domain.need.exception.NeedConflictException;
import com.nocknock.global.common.BaseResponse;
import com.nocknock.global.exception.model.BaseErrorCode;
import jakarta.validation.ConstraintViolationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import java.util.Map;

@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler
        extends ResponseEntityExceptionHandler {

    @ExceptionHandler(NeedConflictException.class)
    public ResponseEntity<BaseResponse<Map<String, Long>>> handleNeedConflict(
            NeedConflictException exception
    ) {
        var error = exception.getErrorCode();

        return ResponseEntity.status(
                error.getHttpStatus()
        ).body(
                new BaseResponse<>(
                        false,
                        error.getCode(),
                        error.getMessage(),
                        Map.of(
                                "existingNeedId",
                                exception.getExistingNeedId()
                        )
                )
        );
    }

    @ExceptionHandler(CustomException.class)
    public ResponseEntity<BaseResponse<Void>> handleCustomException(
            CustomException exception
    ) {
        return buildErrorResponse(
                exception.getErrorCode()
        );
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<BaseResponse<Void>> handleConstraintViolationException(
            ConstraintViolationException exception
    ) {
        return buildErrorResponse(
                GlobalErrorCode.BAD_REQUEST
        );
    }

    @Override
    protected ResponseEntity<Object> handleExceptionInternal(
            Exception exception,
            Object body,
            HttpHeaders headers,
            HttpStatusCode statusCode,
            WebRequest request
    ) {
        if (statusCode.is5xxServerError()) {
            log.error(
                    "[GlobalExceptionHandler] 서버 오류",
                    exception
            );
        }

        GlobalErrorCode errorCode = findErrorCode(
                statusCode
        );

        BaseResponse<Void> response = BaseResponse.error(
                errorCode != null
                        ? errorCode.getCode()
                        : "COMMON" + statusCode.value(),
                errorCode != null
                        ? errorCode.getMessage()
                        : "요청을 처리할 수 없습니다."
        );

        return super.handleExceptionInternal(
                exception,
                response,
                headers,
                statusCode,
                request
        );
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<BaseResponse<Void>> handleUnexpectedException(
            Exception exception
    ) {
        log.error(
                "[GlobalExceptionHandler] 예상하지 못한 서버 오류",
                exception
        );

        return buildErrorResponse(
                GlobalErrorCode.INTERNAL_SERVER_ERROR
        );
    }

    private GlobalErrorCode findErrorCode(
            HttpStatusCode statusCode
    ) {
        for (GlobalErrorCode errorCode : GlobalErrorCode.values()) {
            if (errorCode.getHttpStatus().value()
                    == statusCode.value()) {
                return errorCode;
            }
        }

        return null;
    }

    private ResponseEntity<BaseResponse<Void>> buildErrorResponse(
            BaseErrorCode errorCode
    ) {
        HttpHeaders headers = new HttpHeaders();

        if (errorCode == GlobalErrorCode.UNAUTHORIZED) {
            headers.set(
                    HttpHeaders.WWW_AUTHENTICATE,
                    "Bearer"
            );
        }

        return ResponseEntity
                .status(errorCode.getHttpStatus())
                .headers(headers)
                .body(
                        BaseResponse.error(
                                errorCode.getCode(),
                                errorCode.getMessage()
                        )
                );
    }
}