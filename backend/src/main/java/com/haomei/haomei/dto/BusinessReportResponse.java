package com.haomei.haomei.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * 经营报表：按日/月汇总订单、营业额、退款、成本与毛利。
 */
public record BusinessReportResponse(
        String granularity,
        List<Row> rows,
        long totalOrders,
        long totalPaidOrders,
        BigDecimal totalRevenue,
        BigDecimal totalRefunded,
        BigDecimal totalCost,
        BigDecimal totalGrossProfit
) {
    public record Row(
            String period,
            long orderCount,
            long paidOrders,
            BigDecimal revenue,
            BigDecimal refunded,
            BigDecimal cost,
            BigDecimal grossProfit
    ) {
    }
}
