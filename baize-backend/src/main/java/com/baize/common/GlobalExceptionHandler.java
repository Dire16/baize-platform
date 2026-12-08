package com.baize.common;

import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(BizException.class)
    public ResponseEntity<ApiResponse<Void>> handleBizException(BizException ex) {
        ErrorCode ec = ex.getErrorCode();
        log.warn("[BaizeGuard] code={}, msg={}", ec.getCode(), ex.getMessage());
        return ResponseEntity
                .status(ec.getHttpStatus())
                .body(ApiResponse.fail(ec.getCode(), ex.getMessage(), ex.getAuditMeta()));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<Void>> handleUnexpected(Exception ex) {
        log.error("[BaizeError] Unexpected exception", ex);
        return ResponseEntity
                .status(ErrorCode.INTERNAL_ERROR.getHttpStatus())
                .body(ApiResponse.fail(ErrorCode.INTERNAL_ERROR.getCode(), ex.getMessage(), null));
    }
}
