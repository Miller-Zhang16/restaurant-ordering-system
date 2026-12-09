package com.haomei.haomei.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record StoreSettingsUpdateRequest(
        @NotBlank @Size(max = 80) String storeName,
        @Size(max = 255) String address,
        @Size(max = 40) String phone,
        @Size(max = 255) String footerText,
        Boolean showItems
) {
}
