package com.haomei.haomei.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * 优惠券新建/编辑请求：AMOUNT 的 value 为减免金额，DISCOUNT 的 value 为折扣率（0.9=九折）。
 */
public record CouponSaveRequest(
        @NotBlank String code,
        @NotBlank String name,
        @NotBlank String type,
        @NotNull BigDecimal value,
        BigDecimal minAmount,
        Instant startAt,
        Instant endAt,
        Integer totalQuantity,
        Boolean enabled
) {
}
