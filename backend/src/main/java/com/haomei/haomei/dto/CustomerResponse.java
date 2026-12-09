package com.haomei.haomei.dto;

import java.math.BigDecimal;
import java.time.Instant;

public record CustomerResponse(
        Long id,
        String name,
        String phone,
        Integer points,
        BigDecimal totalSpent,
        Integer orderCount,
        Instant firstOrderAt,
        Instant lastOrderAt
) {
}
