package com.haomei.haomei.service;

import com.haomei.haomei.dto.BusinessReportResponse;
import com.haomei.haomei.entity.Dish;
import com.haomei.haomei.entity.Order;
import com.haomei.haomei.entity.OrderItem;
import com.haomei.haomei.repository.DishRepository;
import com.haomei.haomei.repository.OrderRepository;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * 经营报表：按日或按月汇总营业额、退款、成本与毛利（成本来自菜品成本价）。
 */
@Service
public class BusinessReportService {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("yyyy-MM");

    private final OrderRepository orderRepository;
    private final DishRepository dishRepository;

    public BusinessReportService(OrderRepository orderRepository, DishRepository dishRepository) {
        this.orderRepository = orderRepository;
        this.dishRepository = dishRepository;
    }

    @Transactional(readOnly = true)
    public BusinessReportResponse report(String granularity, LocalDate from, LocalDate to) {
        boolean monthly = "month".equalsIgnoreCase(granularity == null ? "" : granularity.trim());
        LocalDate startDate = from == null ? LocalDate.now().minusDays(6) : from;
        LocalDate endDate = to == null ? LocalDate.now() : to;
        if (startDate.isAfter(endDate)) {
            throw new IllegalArgumentException("开始日期不能晚于结束日期");
        }

        ZoneId zone = ZoneId.systemDefault();
        Instant start = startDate.atStartOfDay(zone).toInstant();
        Instant end = endDate.plusDays(1).atStartOfDay(zone).toInstant();
        Specification<Order> spec = (root, query, cb) -> cb.and(
                cb.greaterThanOrEqualTo(root.get("createdAt"), start),
                cb.lessThan(root.get("createdAt"), end));
        List<Order> orders = orderRepository.findAll(spec);

        Map<Long, BigDecimal> costMap = loadDishCosts(orders);
        Map<String, Bucket> buckets = new TreeMap<>();
        for (Order order : orders) {
            LocalDate createdDate = order.getCreatedAt().atZone(zone).toLocalDate();
            String key = monthly
                    ? YearMonth.from(createdDate).format(MONTH)
                    : createdDate.format(DAY);
            Bucket bucket = buckets.computeIfAbsent(key, k -> new Bucket());
            bucket.orderCount++;
            if (order.isPaid()) {
                bucket.paidOrders++;
                bucket.revenue = bucket.revenue.add(nullSafe(order.getAmount()));
                bucket.refunded = bucket.refunded.add(nullSafe(order.getRefundedAmount()));
                bucket.cost = bucket.cost.add(orderCost(order, costMap));
            }
        }

        List<BusinessReportResponse.Row> rows = new ArrayList<>();
        long totalOrders = 0;
        long totalPaidOrders = 0;
        BigDecimal totalRevenue = BigDecimal.ZERO;
        BigDecimal totalRefunded = BigDecimal.ZERO;
        BigDecimal totalCost = BigDecimal.ZERO;
        for (Map.Entry<String, Bucket> entry : buckets.entrySet()) {
            Bucket b = entry.getValue();
            BigDecimal gross = b.revenue.subtract(b.cost);
            rows.add(new BusinessReportResponse.Row(
                    entry.getKey(), b.orderCount, b.paidOrders,
                    scale(b.revenue), scale(b.refunded), scale(b.cost), scale(gross)));
            totalOrders += b.orderCount;
            totalPaidOrders += b.paidOrders;
            totalRevenue = totalRevenue.add(b.revenue);
            totalRefunded = totalRefunded.add(b.refunded);
            totalCost = totalCost.add(b.cost);
        }
        return new BusinessReportResponse(
                monthly ? "month" : "day",
                rows,
                totalOrders,
                totalPaidOrders,
                scale(totalRevenue),
                scale(totalRefunded),
                scale(totalCost),
                scale(totalRevenue.subtract(totalCost)));
    }

    /** 导出 xlsx 日报/月报 */
    @Transactional(readOnly = true)
    public void export(String granularity, LocalDate from, LocalDate to, OutputStream out) throws IOException {
        BusinessReportResponse report = report(granularity, from, to);
        try (XSSFWorkbook workbook = new XSSFWorkbook()) {
            Sheet sheet = workbook.createSheet("经营报表");
            String[] headers = {"期间", "订单数", "已支付订单", "营业额", "退款", "成本", "毛利"};
            Row head = sheet.createRow(0);
            for (int i = 0; i < headers.length; i++) {
                head.createCell(i).setCellValue(headers[i]);
                sheet.setColumnWidth(i, 16 * 256);
            }
            int rowIndex = 1;
            for (BusinessReportResponse.Row r : report.rows()) {
                Row row = sheet.createRow(rowIndex++);
                row.createCell(0).setCellValue(r.period());
                row.createCell(1).setCellValue(r.orderCount());
                row.createCell(2).setCellValue(r.paidOrders());
                row.createCell(3).setCellValue(r.revenue().doubleValue());
                row.createCell(4).setCellValue(r.refunded().doubleValue());
                row.createCell(5).setCellValue(r.cost().doubleValue());
                row.createCell(6).setCellValue(r.grossProfit().doubleValue());
            }
            Row total = sheet.createRow(rowIndex);
            total.createCell(0).setCellValue("合计");
            total.createCell(1).setCellValue(report.totalOrders());
            total.createCell(2).setCellValue(report.totalPaidOrders());
            total.createCell(3).setCellValue(report.totalRevenue().doubleValue());
            total.createCell(4).setCellValue(report.totalRefunded().doubleValue());
            total.createCell(5).setCellValue(report.totalCost().doubleValue());
            total.createCell(6).setCellValue(report.totalGrossProfit().doubleValue());
            workbook.write(out);
        }
    }

    private Map<Long, BigDecimal> loadDishCosts(List<Order> orders) {
        List<Long> dishIds = orders.stream()
                .flatMap(o -> o.getItems().stream())
                .map(OrderItem::getDishId)
                .distinct()
                .toList();
        Map<Long, BigDecimal> map = new HashMap<>();
        if (dishIds.isEmpty()) {
            return map;
        }
        for (Dish dish : dishRepository.findAllById(dishIds)) {
            map.put(dish.getId(), dish.getCostPrice() == null ? BigDecimal.ZERO : dish.getCostPrice());
        }
        return map;
    }

    private BigDecimal orderCost(Order order, Map<Long, BigDecimal> costMap) {
        BigDecimal cost = BigDecimal.ZERO;
        for (OrderItem item : order.getItems()) {
            BigDecimal unit = costMap.getOrDefault(item.getDishId(), BigDecimal.ZERO);
            cost = cost.add(unit.multiply(BigDecimal.valueOf(item.getQuantity())));
        }
        return cost;
    }

    private BigDecimal nullSafe(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    private BigDecimal scale(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP);
    }

    private static final class Bucket {
        long orderCount;
        long paidOrders;
        BigDecimal revenue = BigDecimal.ZERO;
        BigDecimal refunded = BigDecimal.ZERO;
        BigDecimal cost = BigDecimal.ZERO;
    }
}
