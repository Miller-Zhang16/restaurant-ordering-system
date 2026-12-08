package com.haomei.haomei.dto;

import java.math.BigDecimal;

public record OrderSummaryResponse(
        BigDecimal revenue,
        long paidOrders,
        long totalOrders,
        BigDecimal averageOrderValue
) {
}
