package com.haomei.haomei.dto;

import java.time.Instant;

/**
 * 订单操作审计日志响应。
 */
public record OrderAuditLogResponse(
        Long id,
        Long orderId,
        String action,
        String actionLabel,
        String detail,
        String operator,
        Instant createdAt
) {
}
