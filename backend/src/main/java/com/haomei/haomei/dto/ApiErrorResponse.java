package com.haomei.haomei.dto;

import java.time.Instant;
import java.util.Map;

/**
 * 统一错误响应：code 便于前端分类，message 保持兼容。
 */
public record ApiErrorResponse(
        String code,
        String message,
        Instant timestamp,
        Map<String, String> errors
) {
    public static ApiErrorResponse of(String code, String message) {
        return new ApiErrorResponse(code, message, Instant.now(), null);
    }
}
