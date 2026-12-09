package com.haomei.haomei.dto;

import jakarta.validation.constraints.NotNull;

/**
 * 转台：把源桌台的进行中订单迁移到目标桌台。
 */
public record TableTransferRequest(
        @NotNull Integer fromTableNo,
        @NotNull Integer toTableNo
) {
}
