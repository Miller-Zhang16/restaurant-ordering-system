package com.haomei.haomei.dto;

import java.time.Instant;

public record AdminLoginLogResponse(
        Long id,
        String username,
        Boolean success,
        String ip,
        String message,
        Instant createdAt
) {
}
