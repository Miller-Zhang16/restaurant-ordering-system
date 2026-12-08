package com.haomei.haomei.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

public record TodayStatsResponse(
        LocalDate date,
        BigDecimal revenue,
        long paidOrders,
        long totalOrders,
        BigDecimal averageOrderValue
) {
}
