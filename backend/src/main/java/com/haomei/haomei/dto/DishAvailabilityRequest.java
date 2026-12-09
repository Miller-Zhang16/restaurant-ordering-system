package com.haomei.haomei.dto;

import jakarta.validation.constraints.NotNull;

public record DishAvailabilityRequest(
        @NotNull Boolean available
) {
}
