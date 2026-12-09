package com.haomei.haomei.dto;

import java.math.BigDecimal;
import java.util.List;

public record OrderReportResponse(
        List<DishSalesRow> dishRanking,
        List<HourlySalesRow> hourly,
        long totalOrders,
        BigDecimal totalAmount
) {
    public record DishSalesRow(String dishName, long quantity, BigDecimal amount) {
    }

    public record HourlySalesRow(int hour, long orders, BigDecimal amount) {
    }
}
