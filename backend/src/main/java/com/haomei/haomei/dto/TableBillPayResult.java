package com.haomei.haomei.dto;

import java.util.List;

public record TableBillPayResult(
        List<OrderResponse> settled,
        List<TableBillPayFailure> failed
) {
}
