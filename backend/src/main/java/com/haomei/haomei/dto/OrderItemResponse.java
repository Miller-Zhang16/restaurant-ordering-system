package com.haomei.haomei.dto;

import java.math.BigDecimal;

public record OrderItemResponse(
        Long id,
        Long dishId,
        String dishName,
        String portion,
        Integer quantity,
        BigDecimal unitPrice,
        BigDecimal totalPrice
) {
}
