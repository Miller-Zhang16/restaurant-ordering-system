package com.haomei.haomei.dto;

import java.time.Instant;

public record QueueTicketResponse(
        Long id,
        String ticketNo,
        String name,
        String phone,
        Integer diners,
        String status,
        Instant createdAt,
        Instant calledAt,
        Instant seatedAt
) {
}
