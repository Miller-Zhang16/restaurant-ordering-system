package com.haomei.haomei.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record OrderStatusUpdateRequest(
        @NotNull String status,
        @Size(max = 255) String cancelReason
) {
}

