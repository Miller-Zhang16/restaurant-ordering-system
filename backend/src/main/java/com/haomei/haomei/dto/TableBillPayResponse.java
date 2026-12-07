package com.haomei.haomei.dto;

import java.math.BigDecimal;
import java.util.List;

public record TableBillPayResponse(
        Integer tableNo,
        BigDecimal totalAmount,
        int settledCount,
        int failedCount,
        List<OrderResponse> settled,
        List<TableBillPayFailure> failed
) {
}
