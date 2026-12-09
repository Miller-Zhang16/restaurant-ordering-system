package com.haomei.haomei.dto;

import java.math.BigDecimal;
import java.time.Instant;

public record OrderRefundResponse(
        Long id,
        Long orderId,
        BigDecimal amount,
        String reason,
        String operator,
        Instant createdAt
) {
}
