package com.haomei.haomei.dto;

import jakarta.validation.constraints.Size;

import java.util.List;

public record OrderTagsUpdateRequest(
        @Size(max = 10) List<@Size(max = 20) String> tags,
        Boolean urgent
) {
}
