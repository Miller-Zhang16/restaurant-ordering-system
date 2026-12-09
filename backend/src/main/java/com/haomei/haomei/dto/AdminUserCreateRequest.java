package com.haomei.haomei.dto;

import jakarta.validation.constraints.NotBlank;

public record AdminUserCreateRequest(
        @NotBlank String username,
        @NotBlank String password,
        String displayName,
        String role,
        Boolean enabled
) {
}
