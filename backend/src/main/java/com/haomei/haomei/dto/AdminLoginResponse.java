package com.haomei.haomei.dto;

public record AdminLoginResponse(
        String token,
        String username,
        String displayName,
        String role
) {
}

