package com.haomei.haomei.dto;

public record AdminUserUpdateRequest(
        String displayName,
        String role,
        Boolean enabled,
        String password
) {
}
