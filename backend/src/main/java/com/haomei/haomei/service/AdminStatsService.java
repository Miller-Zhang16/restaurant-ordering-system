package com.haomei.haomei.service;

import com.haomei.haomei.dto.TodayStatsResponse;
import com.haomei.haomei.repository.OrderRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

@Service
public class AdminStatsService {

    private final OrderRepository orderRepository;

    public AdminStatsService(OrderRepository orderRepository) {
        this.orderRepository = orderRepository;
    }

    @Transactional(readOnly = true)
    public TodayStatsResponse today() {
        ZoneId zone = ZoneId.systemDefault();
        LocalDate today = LocalDate.now(zone);
        Instant start = today.atStartOfDay(zone).toInstant();
        Instant end = start.plus(Duration.ofDays(1));

        BigDecimal revenue = orderRepository.sumPaidAmountBetween(start, end);
        if (revenue == null) {
            revenue = BigDecimal.ZERO;
        }
        revenue = revenue.setScale(2, RoundingMode.HALF_UP);
        long paidOrders = orderRepository.countByPaidTrueAndCreatedAtGreaterThanEqualAndCreatedAtLessThan(start, end);
        long totalOrders = orderRepository.countByCreatedAtGreaterThanEqualAndCreatedAtLessThan(start, end);
        BigDecimal average = paidOrders == 0
                ? BigDecimal.ZERO
                : revenue.divide(BigDecimal.valueOf(paidOrders), 2, RoundingMode.HALF_UP);

        return new TodayStatsResponse(today, revenue, paidOrders, totalOrders, average);
    }
}
