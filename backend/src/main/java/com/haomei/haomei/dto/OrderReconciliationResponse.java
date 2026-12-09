package com.haomei.haomei.dto;

import java.math.BigDecimal;
import java.util.List;

public record OrderReconciliationResponse(
        List<Row> rows,
        BigDecimal totalPaid,
        BigDecimal totalRefunded,
        BigDecimal totalNet
) {
    public record Row(
            String paymentMethod,
            long paidOrders,
            BigDecimal paidAmount,
            BigDecimal refundedAmount,
            BigDecimal netAmount
    ) {
    }
}
