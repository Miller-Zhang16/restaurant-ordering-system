package com.haomei.haomei.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 后台订单查询筛选条件，供列表、汇总、导出、报表等接口复用。
 */
public record AdminOrderFilters(
        String status,
        String paymentStatus,
        String keyword,
        LocalDate from,
        LocalDate to,
        String archived,
        String paymentMethod,
        BigDecimal minAmount,
        BigDecimal maxAmount,
        Integer minDiners,
        Integer maxDiners,
        String tag,
        Boolean urgent
) {
}
