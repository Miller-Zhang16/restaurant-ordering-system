package com.haomei.haomei.dto;

import java.time.Instant;
import java.math.BigDecimal;
import java.util.List;

public record OrderResponse(
        Long id,
        Integer tableNo,
        Integer diners,
        String customerName,
        String customerPhone,
        String invoiceTitle,
        String invoiceTaxNo,
        String remark,
        String status,
        Instant createdAt,
        BigDecimal amount,
        BigDecimal originalAmount,
        BigDecimal discountAmount,
        String couponCode,
        Integer pointsUsed,
        String paymentMethod,
        Boolean paid,
        String paymentStatus,
        Instant paymentExpiresAt,
        String paymentAttemptId,
        Instant paymentStartedAt,
        Instant paidAt,
        Instant completedAt,
        String cancelReason,
        String handledBy,
        BigDecimal refundedAmount,
        Boolean archived,
        Instant archivedAt,
        List<String> tags,
        Boolean urgent,
        List<OrderItemResponse> items
) {
}

