package com.haomei.haomei.dto;

import java.math.BigDecimal;

public record DishResponse(
        Long id,
        String name,
        String description,
        BigDecimal price,
        BigDecimal largePrice,
        Boolean available,
        String category,
        String portionOption,
        String imageUrl,
        BigDecimal costPrice,
        Integer stock
) {
}

