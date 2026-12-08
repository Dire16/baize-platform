package com.baize.common;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.Map;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ApiResponse<T> {
    private boolean success;
    private String code;
    private String message;
    private T data;
    private Map<String, Object> auditMeta;
    private String timestamp;

    public static <T> ApiResponse<T> ok(T data) {
        return ApiResponse.<T>builder()
                .success(true)
                .code("OK")
                .message("操作成功")
                .data(data)
                .timestamp(Instant.now().toString())
                .build();
    }

    public static <T> ApiResponse<T> fail(String code, String message, Map<String, Object> auditMeta) {
        return ApiResponse.<T>builder()
                .success(false)
                .code(code)
                .message(message)
                .auditMeta(auditMeta)
                .timestamp(Instant.now().toString())
                .build();
    }
}
