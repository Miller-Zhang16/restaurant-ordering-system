package com.haomei.haomei.dto;

import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDate;
import java.util.List;

/**
 * 归档/恢复请求：传 ids 时按订单号批量处理；否则按筛选条件批量处理。
 */
public record OrderArchiveRequest(
        List<Long> ids,
        String status,
        String paymentStatus,
        String keyword,
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
        Boolean archived
) {
}
