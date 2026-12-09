package com.haomei.haomei.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * 顾客消费档案：按顾客姓名聚合的消费统计与常点菜品。
 */
public record CustomerProfileResponse(
        String customerName,
        long orderCount,
        long paidOrderCount,
        BigDecimal totalAmount,
        BigDecimal refundedAmount,
        BigDecimal averageOrderValue,
        Instant firstOrderAt,
        Instant lastOrderAt,
        List<DishPreference> topDishes
) {
    public record DishPreference(String dishName, long quantity, BigDecimal amount) {
    }
}
