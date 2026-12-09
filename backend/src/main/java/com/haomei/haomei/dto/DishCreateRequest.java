package com.haomei.haomei.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.math.BigDecimal;

public record DishCreateRequest(
        @NotBlank String name,
        String description,
        @NotNull @Positive BigDecimal price,
        @Positive BigDecimal largePrice,
        @NotNull Boolean available,
        @NotBlank String category,
        String portionOption,
        BigDecimal costPrice,
        Integer stock
) {
}

