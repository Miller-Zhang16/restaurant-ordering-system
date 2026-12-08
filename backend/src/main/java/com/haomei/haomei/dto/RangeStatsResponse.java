package com.haomei.haomei.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record RangeStatsResponse(
        LocalDate from,
        LocalDate to,
        BigDecimal revenue,
        long paidOrders,
        long totalOrders,
        BigDecimal averageOrderValue,
        List<DailyRevenuePoint> daily
) {
}
