package com.haomei.haomei.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.util.List;

public record OrderCreateRequest(
        @NotBlank String tableToken,
        @NotNull Integer diners,
        String customerName,
        String customerPhone,
        // 选填：发票抬头与税号
        String invoiceTitle,
        String invoiceTaxNo,
        String remark,
        // 选填：优惠券码与是否使用会员积分抵扣
        String couponCode,
        Boolean usePoints,
        @NotEmpty List<OrderItemCreateRequest> items
) {
}
