package com.haomei.haomei.dto;

import java.time.Instant;

public record BackupFileResponse(String name, long size, Instant createdAt) {
}
