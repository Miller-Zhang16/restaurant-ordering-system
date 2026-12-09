package com.haomei.haomei.dto;

import java.math.BigDecimal;
import java.time.Instant;

public record CouponResponse(
        Long id,
        String code,
        String name,
        String type,
        BigDecimal value,
        BigDecimal minAmount,
        Instant startAt,
        Instant endAt,
        int totalQuantity,
        int usedQuantity,
        boolean enabled,
        Instant createdAt
) {
}
