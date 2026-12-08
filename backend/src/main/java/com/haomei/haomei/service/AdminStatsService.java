package com.haomei.haomei.service;

import com.haomei.haomei.dto.DailyRevenuePoint;
import com.haomei.haomei.dto.RangeStatsResponse;
import com.haomei.haomei.dto.TodayStatsResponse;
import com.haomei.haomei.entity.Order;
import com.haomei.haomei.repository.OrderRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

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

    @Transactional(readOnly = true)
    public RangeStatsResponse range(LocalDate from, LocalDate to) {
        if (to.isBefore(from)) {
            throw new IllegalArgumentException("结束日期不能早于开始日期");
        }
        if (ChronoUnit.DAYS.between(from, to) > 30) {
            throw new IllegalArgumentException("查询区间不能超过31天");
        }

        ZoneId zone = ZoneId.systemDefault();
        Instant start = from.atStartOfDay(zone).toInstant();
        Instant end = to.plusDays(1).atStartOfDay(zone).toInstant();
        List<Order> orders = orderRepository.findByCreatedAtGreaterThanEqualAndCreatedAtLessThan(start, end);

        Map<LocalDate, BigDecimal> revenueByDay = new HashMap<>();
        Map<LocalDate, Long> paidByDay = new HashMap<>();
        Map<LocalDate, Long> totalByDay = new HashMap<>();
        BigDecimal revenue = BigDecimal.ZERO;
        long paidOrders = 0;
        long totalOrders = 0;

        for (Order order : orders) {
            LocalDate day = order.getCreatedAt().atZone(zone).toLocalDate();
            totalByDay.merge(day, 1L, Long::sum);
            totalOrders++;
            if (order.isPaid()) {
                revenue = revenue.add(order.getAmount());
                paidOrders++;
                revenueByDay.merge(day, order.getAmount(), BigDecimal::add);
                paidByDay.merge(day, 1L, Long::sum);
            }
        }

        List<DailyRevenuePoint> daily = new ArrayList<>();
        for (LocalDate day = from; !day.isAfter(to); day = day.plusDays(1)) {
            BigDecimal dayRevenue = revenueByDay.getOrDefault(day, BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
            daily.add(new DailyRevenuePoint(
                    day,
                    dayRevenue,
                    paidByDay.getOrDefault(day, 0L),
                    totalByDay.getOrDefault(day, 0L)));
        }

        revenue = revenue.setScale(2, RoundingMode.HALF_UP);
        BigDecimal average = paidOrders == 0
                ? BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP)
                : revenue.divide(BigDecimal.valueOf(paidOrders), 2, RoundingMode.HALF_UP);

        return new RangeStatsResponse(from, to, revenue, paidOrders, totalOrders, average, daily);
    }
}
