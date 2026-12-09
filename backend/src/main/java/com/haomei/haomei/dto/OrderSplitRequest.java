package com.haomei.haomei.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.util.List;

/**
 * 拆单请求：按订单明细拆出指定数量到新订单。
 */
public record OrderSplitRequest(
        @NotEmpty List<Item> items
) {
    public record Item(@NotNull Long itemId, @NotNull Integer quantity) {
    }
}
