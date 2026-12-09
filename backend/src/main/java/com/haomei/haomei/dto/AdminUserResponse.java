package com.haomei.haomei.dto;

import java.time.Instant;

public record AdminUserResponse(
        Long id,
        String username,
        String displayName,
        String role,
        Boolean enabled,
        Instant lastLoginAt,
        Instant createdAt
) {
}
