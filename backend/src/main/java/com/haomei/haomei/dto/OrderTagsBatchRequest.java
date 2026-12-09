package com.haomei.haomei.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

import java.util.List;

public record OrderTagsBatchRequest(
        @NotEmpty @Size(max = 500) List<Long> ids,
        @Size(max = 20) String addTag,
        Boolean urgent
) {
}
