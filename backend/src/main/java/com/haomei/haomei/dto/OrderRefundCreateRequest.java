package com.haomei.haomei.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record OrderRefundCreateRequest(
        @NotNull @DecimalMin(value = "0.01", message = "退款金额必须大于0") BigDecimal amount,
        @Size(max = 255) String reason
) {
}
