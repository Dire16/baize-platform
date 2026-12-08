package com.baize.common;

import lombok.Getter;

import java.util.Map;

@Getter
public class BizException extends RuntimeException {
    private final ErrorCode errorCode;
    private final Map<String, Object> auditMeta;

    public BizException(ErrorCode errorCode, String message) {
        this(errorCode, message, null);
    }

    public BizException(ErrorCode errorCode, String message, Map<String, Object> auditMeta) {
        super(message != null ? message : errorCode.getDefaultMessage());
        this.errorCode = errorCode;
        this.auditMeta = auditMeta;
    }
}
