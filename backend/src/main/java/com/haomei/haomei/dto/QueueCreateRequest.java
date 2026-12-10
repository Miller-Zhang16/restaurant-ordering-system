package com.haomei.haomei.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record QueueCreateRequest(
        String name,
        String phone,
        @NotNull @Positive Integer diners
) {
}
