package com.haomei.haomei.dto;

import java.time.Instant;

public record StoreSettingsResponse(
        String storeName,
        String address,
        String phone,
        String footerText,
        Boolean showItems,
        Instant updatedAt
) {
}
