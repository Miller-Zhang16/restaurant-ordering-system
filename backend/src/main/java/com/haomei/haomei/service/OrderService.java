package com.haomei.haomei.service;

import com.haomei.haomei.dto.AdminOrderFilters;
import com.haomei.haomei.dto.CustomerProfileResponse;
import com.haomei.haomei.dto.OrderArchiveRequest;
import com.haomei.haomei.dto.OrderAuditLogResponse;
import com.haomei.haomei.dto.OrderCreateRequest;
import com.haomei.haomei.dto.OrderItemCreateRequest;
import com.haomei.haomei.dto.OrderItemResponse;
import com.haomei.haomei.dto.OrderReconciliationResponse;
import com.haomei.haomei.dto.OrderRefundCreateRequest;
import com.haomei.haomei.dto.OrderRefundResponse;
import com.haomei.haomei.dto.OrderReportResponse;
import com.haomei.haomei.dto.OrderResponse;
import com.haomei.haomei.dto.OrderSplitRequest;
import com.haomei.haomei.dto.OrderSummaryResponse;
import com.haomei.haomei.dto.OrderTagsBatchRequest;
import com.haomei.haomei.dto.OrderTagsUpdateRequest;
import com.haomei.haomei.dto.PageResponse;
import com.haomei.haomei.dto.TableBillPayFailure;
import com.haomei.haomei.dto.TableBillPayResult;
import com.haomei.haomei.dto.TableTransferRequest;
import com.haomei.haomei.repository.DishRepository;
import com.haomei.haomei.repository.OrderAuditLogRepository;
import com.haomei.haomei.repository.OrderRefundRepository;
import com.haomei.haomei.repository.OrderRepository;
import com.haomei.haomei.repository.TableSessionRepository;
import com.haomei.haomei.entity.Dish;
import com.haomei.haomei.entity.DishPortionOption;
import com.haomei.haomei.entity.Order;
import com.haomei.haomei.entity.OrderAuditLog;
import com.haomei.haomei.entity.OrderItem;
import com.haomei.haomei.entity.OrderRefund;
import com.haomei.haomei.entity.OrderStatus;
import com.haomei.haomei.entity.PaymentStatus;
import com.haomei.haomei.entity.Portion;
import com.haomei.haomei.service.websocket.OrderUpdateMessage;
import com.haomei.haomei.service.websocket.RealtimeNotificationService;
import jakarta.persistence.EntityManager;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.CriteriaUpdate;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class OrderService {
    private static final int MAX_PAGE_SIZE = 100;
    private static final Set<OrderStatus> ACTIVE_STATUSES = Set.of(
            OrderStatus.WAIT_PAY, OrderStatus.PENDING, OrderStatus.COOKING);

    // 后台可执行的状态迁移；已完成/已取消为终态
    private static final Map<OrderStatus, Set<OrderStatus>> ADMIN_TRANSITIONS = Map.of(
            OrderStatus.WAIT_PAY, Set.of(OrderStatus.COMPLETED, OrderStatus.CANCELLED),
            OrderStatus.PENDING, Set.of(OrderStatus.COOKING, OrderStatus.COMPLETED, OrderStatus.CANCELLED),
            OrderStatus.COOKING, Set.of(OrderStatus.COMPLETED, OrderStatus.CANCELLED),
            OrderStatus.COMPLETED, Set.of(),
            OrderStatus.CANCELLED, Set.of()
    );

    // 给控制器/其它服务复用（避免把私有方法暴露成public字段访问）
    public OrderResponse toResponseForController(Order order) {
        return toResponse(order);
    }

    private final OrderRepository orderRepository;
    private final OrderRefundRepository orderRefundRepository;
    private final OrderAuditLogRepository orderAuditLogRepository;
    private final DishRepository dishRepository;
    private final TableSessionRepository tableSessionRepository;
    private final RealtimeNotificationService realtimeNotificationService;
    private final OrderSettlementService orderSettlementService;
    private final CustomerService customerService;
    private final CouponService couponService;
    private final EntityManager entityManager;

    public OrderService(
            OrderRepository orderRepository,
            OrderRefundRepository orderRefundRepository,
            OrderAuditLogRepository orderAuditLogRepository,
            DishRepository dishRepository,
            TableSessionRepository tableSessionRepository,
            RealtimeNotificationService realtimeNotificationService,
            OrderSettlementService orderSettlementService,
            CustomerService customerService,
            CouponService couponService,
            EntityManager entityManager
    ) {
        this.orderRepository = orderRepository;
        this.orderRefundRepository = orderRefundRepository;
        this.orderAuditLogRepository = orderAuditLogRepository;
        this.dishRepository = dishRepository;
        this.tableSessionRepository = tableSessionRepository;
        this.realtimeNotificationService = realtimeNotificationService;
        this.orderSettlementService = orderSettlementService;
        this.customerService = customerService;
        this.couponService = couponService;
        this.entityManager = entityManager;
    }

    @Transactional
    public OrderResponse createOrder(OrderCreateRequest req, String idempotencyKey) {
        String key = (idempotencyKey == null || idempotencyKey.isBlank()) ? null : idempotencyKey.trim();
        if (key != null) {
            Optional<Order> existing = orderRepository.findByIdempotencyKey(key);
            if (existing.isPresent()) {
                return toResponse(existing.get());
            }
        }

        if (req.items() == null || req.items().isEmpty()) {
            throw new IllegalArgumentException("Order items cannot be empty");
        }
        if (req.diners() == null || req.diners() <= 0) {
            throw new IllegalArgumentException("用餐人数必须大于0");
        }

        Integer tableNo = tableSessionRepository.findByToken(req.tableToken())
                .orElseThrow(() -> new IllegalArgumentException("无效二维码/桌台token"))
                .getTableNo();

        List<Long> dishIds = req.items().stream().map(OrderItemCreateRequest::dishId).toList();
        List<Dish> dishes = dishRepository.findAllById(dishIds);
        Map<Long, Dish> dishMap = dishes.stream().collect(Collectors.toMap(Dish::getId, d -> d));

        // Ensure all requested dishes exist and are available.
        for (OrderItemCreateRequest itemReq : req.items()) {
            Dish dish = dishMap.get(itemReq.dishId());
            if (dish == null) {
                throw new IllegalArgumentException("Dish not found: " + itemReq.dishId());
            }
            if (!dish.isAvailable()) {
                throw new IllegalArgumentException("Dish unavailable: " + dish.getName());
            }
        }

        Order order = new Order();
        order.setTableNo(tableNo);
        order.setDiners(req.diners());
        order.setCustomerName(req.customerName());
        order.setCustomerPhone(req.customerPhone());
        order.setRemark(req.remark());
        order.setStatus(OrderStatus.WAIT_PAY);
        order.setCreatedAt(Instant.now());
        order.setIdempotencyKey(key);
        order.setPaymentMethod("UNPAID");
        order.setPaid(false);
        order.setPaymentStatus(PaymentStatus.UNPAID);
        order.setPaymentExpiresAt(order.getCreatedAt().plus(5, ChronoUnit.MINUTES));

        BigDecimal amount = BigDecimal.ZERO;

        for (OrderItemCreateRequest itemReq : req.items()) {
            Dish dish = dishMap.get(itemReq.dishId());
            int qty = itemReq.quantity();
            Portion portion = parsePortion(itemReq.portion());
            validatePortion(dish, portion);
            BigDecimal unitPrice = computeUnitPrice(dish, portion);
            BigDecimal totalPrice = unitPrice.multiply(BigDecimal.valueOf(qty));
            amount = amount.add(totalPrice);

            OrderItem item = new OrderItem();
            item.setOrder(order);
            item.setDishId(dish.getId());
            item.setDishName(dish.getName());
            item.setQuantity(qty);
            item.setPortion(portion);
            item.setUnitPrice(unitPrice);
            item.setTotalPrice(totalPrice);
            order.getItems().add(item);
        }

        BigDecimal originalAmount = amount;
        BigDecimal discount = BigDecimal.ZERO;

        // 优惠券：校验并计算减免
        if (req.couponCode() != null && !req.couponCode().isBlank()) {
            CouponService.AppliedCoupon applied = couponService.validate(req.couponCode(), originalAmount);
            discount = discount.add(applied.discount());
            order.setCouponCode(applied.coupon().getCode());
        }

        // 积分抵扣：100 积分 = 1 元，最多抵扣订单金额的 50%
        BigDecimal afterCoupon = originalAmount.subtract(discount).max(BigDecimal.ZERO);
        int pointsUsed = 0;
        if (Boolean.TRUE.equals(req.usePoints())
                && req.customerPhone() != null && !req.customerPhone().isBlank()) {
            int balance = customerService.findPoints(req.customerPhone());
            int maxByAmount = afterCoupon.multiply(new BigDecimal("0.5"))
                    .multiply(BigDecimal.valueOf(100))
                    .setScale(0, RoundingMode.DOWN)
                    .intValue();
            pointsUsed = Math.min(balance, maxByAmount);
        }
        if (pointsUsed > 0) {
            BigDecimal pointsDiscount = BigDecimal.valueOf(pointsUsed)
                    .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
            discount = discount.add(pointsDiscount).min(originalAmount);
        }
        discount = discount.setScale(2, RoundingMode.HALF_UP);
        order.setPointsUsed(pointsUsed);
        order.setOriginalAmount(originalAmount.setScale(2, RoundingMode.HALF_UP));
        order.setDiscountAmount(discount);
        order.setAmount(originalAmount.subtract(discount).setScale(2, RoundingMode.HALF_UP));
        Order saved = orderRepository.save(order);
        OrderResponse resp = toResponse(saved);
        realtimeNotificationService.broadcastOrderUpdate(toWs(saved, resp));
        return resp;
    }

    @Transactional(readOnly = true)
    public Integer resolveTableNo(String tableToken) {
        return tableSessionRepository.findByToken(tableToken)
                .orElseThrow(() -> new IllegalArgumentException("无效二维码/桌台token"))
                .getTableNo();
    }

    @Transactional
    public OrderResponse startPay(Long id, String paymentMethod, Integer expectedTableNo) {
        Order order = requireOrderForTable(id, expectedTableNo);
        if (order.isPaid()) {
            return toResponse(order);
        }
        if (order.getStatus() != OrderStatus.WAIT_PAY) throw new IllegalArgumentException("当前订单状态不可支付：" + order.getStatus());
        if (order.getPaymentExpiresAt() != null && Instant.now().isAfter(order.getPaymentExpiresAt())) {
            order.setPaymentStatus(PaymentStatus.EXPIRED);
            order.setPaymentMethod("UNPAID");
            order.setPaid(false);
            Order savedExpired = orderRepository.save(order);
            OrderResponse respExpired = toResponse(savedExpired);
            realtimeNotificationService.broadcastOrderUpdate(toWs(savedExpired, respExpired));
            throw new IllegalArgumentException("订单已超时，请重新下单");
        }

        order.setPaymentMethod(paymentMethod);
        order.setPaymentStatus(PaymentStatus.PAYING);
        order.setPaymentAttemptId(UUID.randomUUID().toString().replace("-", ""));
        order.setPaymentStartedAt(Instant.now());

        Order saved = orderRepository.save(order);
        OrderResponse resp = toResponse(saved);
        realtimeNotificationService.broadcastOrderUpdate(toWs(saved, resp));
        return resp;
    }

    @Transactional
    public OrderResponse confirmPay(Long id, String paymentAttemptId, boolean success, Integer expectedTableNo) {
        Order order = requireOrderForTable(id, expectedTableNo);
        if (order.isPaid()) return toResponse(order);
        if (order.getStatus() != OrderStatus.WAIT_PAY) throw new IllegalArgumentException("当前订单状态不可支付：" + order.getStatus());
        if (order.getPaymentStatus() != PaymentStatus.PAYING) {
            throw new IllegalArgumentException("当前订单未处于支付中，不能确认支付");
        }
        if (order.getPaymentAttemptId() == null || !order.getPaymentAttemptId().equals(paymentAttemptId)) {
            throw new IllegalArgumentException("支付单号不匹配（可能是重复回调/过期回调）");
        }

        if (order.getPaymentExpiresAt() != null && Instant.now().isAfter(order.getPaymentExpiresAt())) {
            order.setPaymentStatus(PaymentStatus.EXPIRED);
            order.setPaymentMethod("UNPAID");
            order.setPaid(false);
            order.setPaymentAttemptId(null);
            order.setPaymentStartedAt(null);
            Order saved = orderRepository.save(order);
            OrderResponse resp = toResponse(saved);
            realtimeNotificationService.broadcastOrderUpdate(toWs(saved, resp));
            throw new IllegalArgumentException("订单已超时，请重新下单");
        }

        if (!success) {
            order.setPaymentStatus(PaymentStatus.FAILED);
            order.setPaid(false);
            // allow retry: keep WAIT_PAY but clear attempt info
            order.setPaymentAttemptId(null);
            order.setPaymentStartedAt(null);
            Order saved = orderRepository.save(order);
            OrderResponse resp = toResponse(saved);
            realtimeNotificationService.broadcastOrderUpdate(toWs(saved, resp));
            return resp;
        }

        order.setPaymentStatus(PaymentStatus.PAID);
        order.setPaid(true);
        order.setPaidAt(Instant.now());
        order.setStatus(OrderStatus.PENDING);
        Order saved = orderRepository.save(order);
        customerService.deductPoints(saved.getCustomerPhone(), saved.getPointsUsed());
        couponService.consume(saved.getCouponCode());
        customerService.accumulateOnPaid(saved);
        OrderResponse resp = toResponse(saved);
        realtimeNotificationService.broadcastOrderUpdate(toWs(saved, resp));
        return resp;
    }

    @Transactional
    public OrderResponse cancelPay(Long id) {
        return cancelPay(id, null);
    }

    @Transactional
    public OrderResponse cancelPay(Long id, Integer expectedTableNo) {
        Order order = requireOrderForTable(id, expectedTableNo);
        if (order.isPaid()) return toResponse(order);
        if (order.getStatus() != OrderStatus.WAIT_PAY) throw new IllegalArgumentException("当前订单状态不可取消支付：" + order.getStatus());
        if (order.getPaymentExpiresAt() != null && Instant.now().isAfter(order.getPaymentExpiresAt())) {
            order.setPaymentStatus(PaymentStatus.EXPIRED);
        } else {
            order.setPaymentStatus(PaymentStatus.UNPAID);
        }
        order.setPaymentMethod("UNPAID");
        order.setPaid(false);
        order.setPaymentAttemptId(null);
        order.setPaymentStartedAt(null);
        Order saved = orderRepository.save(order);
        OrderResponse resp = toResponse(saved);
        realtimeNotificationService.broadcastOrderUpdate(toWs(saved, resp));
        return resp;
    }

    @Transactional(readOnly = true)
    public OrderResponse getReceipt(Long orderId, Integer tableNo) {
        Order order = orderRepository.findById(orderId).orElseThrow(() -> new IllegalArgumentException("Order not found: " + orderId));
        if (!Objects.equals(order.getTableNo(), tableNo)) {
            throw new IllegalArgumentException("无权限查看该订单小票");
        }
        return toResponse(order);
    }

    @Transactional(readOnly = true)
    public OrderResponse getReceiptForAdmin(Long orderId) {
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new IllegalArgumentException("Order not found: " + orderId));
        return toResponse(order);
    }

    @Transactional(readOnly = true)
    public List<OrderResponse> listOrdersForTable(Integer tableNo, String statusOpt, boolean activeOnly) {
        List<Order> orders;
        if (activeOnly) {
            orders = orderRepository.findByTableNoAndStatusInOrderByCreatedAtDesc(tableNo, ACTIVE_STATUSES);
        } else if (statusOpt == null || statusOpt.isBlank()) {
            orders = orderRepository.findByTableNoOrderByCreatedAtDesc(tableNo);
        } else {
            orders = orderRepository.findByTableNoAndStatusOrderByCreatedAtDesc(tableNo, parseStatus(statusOpt));
        }
        return orders.stream().map(this::toResponse).toList();
    }

    @Transactional(readOnly = true)
    public List<Order> listUnpaidWaitPayOrdersForTable(Integer tableNo) {
        // 只取未支付/支付失败的单，进行中的 PAYING 不会被批量结账
        return orderRepository.findByTableNoAndStatusAndPaidFalseAndPaymentStatusInOrderByCreatedAtDesc(
                tableNo,
                OrderStatus.WAIT_PAY,
                List.of(PaymentStatus.UNPAID, PaymentStatus.FAILED)
        );
    }

    public TableBillPayResult settleTable(Integer tableNo, String paymentMethod, boolean success) {
        List<Order> targets = listUnpaidWaitPayOrdersForTable(tableNo);
        List<OrderResponse> settled = new ArrayList<>();
        List<TableBillPayFailure> failed = new ArrayList<>();

        // 每笔订单独立事务；单笔并发冲突或状态变化只记录为失败，不影响其它订单
        for (Order target : targets) {
            try {
                Order saved = orderSettlementService.settleOne(target.getId(), paymentMethod, success);
                OrderResponse resp = toResponse(saved);
                realtimeNotificationService.broadcastOrderUpdate(toWs(saved, resp));
                settled.add(resp);
            } catch (RuntimeException ex) {
                failed.add(new TableBillPayFailure(target.getId(),
                        ex.getMessage() == null ? "结算失败" : ex.getMessage()));
            }
        }
        return new TableBillPayResult(settled, failed);
    }

    @Transactional(readOnly = true)
    public PageResponse<OrderResponse> listOrdersByTableNo(
            Integer tableNo, String statusOpt, boolean activeOnly, int page, int size) {
        Pageable pageable = pageRequest(page, size);
        Page<Order> result;
        if (activeOnly) {
            result = orderRepository.findByTableNoAndStatusInOrderByCreatedAtDesc(
                    tableNo, ACTIVE_STATUSES, pageable);
        } else if (statusOpt == null || statusOpt.isBlank()) {
            result = orderRepository.findByTableNoOrderByCreatedAtDesc(tableNo, pageable);
        } else {
            result = orderRepository.findByTableNoAndStatusOrderByCreatedAtDesc(
                    tableNo, parseStatus(statusOpt), pageable);
        }
        return toPageResponse(result);
    }

    @Transactional(readOnly = true)
    public PageResponse<OrderResponse> listOrdersForAdmin(
            AdminOrderFilters filters, String sortOpt, int page, int size) {
        Pageable pageable = PageRequest.of(
                Math.max(page, 0),
                Math.min(Math.max(size, 1), MAX_PAGE_SIZE),
                buildOrderSort(sortOpt));
        return toPageResponse(orderRepository.findAll(buildAdminOrderSpec(filters), pageable));
    }

    @Transactional(readOnly = true)
    public List<Long> listActionableOrderIdsForAdmin(AdminOrderFilters filters) {
        Specification<Order> spec = buildAdminOrderSpec(filters)
                .and((root, query, cb) -> cb.not(root.get("status").in(
                        OrderStatus.COMPLETED, OrderStatus.CANCELLED)));

        // 仅投影 ID，避免加载订单及菜品明细
        CriteriaBuilder cb = entityManager.getCriteriaBuilder();
        CriteriaQuery<Long> query = cb.createQuery(Long.class);
        Root<Order> root = query.from(Order.class);
        query.select(root.get("id"));
        query.where(spec.toPredicate(root, query, cb));
        query.orderBy(cb.desc(root.get("createdAt")));
        return entityManager.createQuery(query).getResultList();
    }

    private record ExportColumn(String key, String header, java.util.function.Function<Object[], Object> value) {
    }

    @Transactional(readOnly = true)
    public void exportOrdersCsv(
            AdminOrderFilters filters, String sortOpt, List<Long> ids, List<String> fields, OutputStream output)
            throws IOException {
        // 先完成筛选、排序与字段校验，避免写出一半响应后才报错
        Specification<Order> spec = buildAdminOrderSpec(filters);
        if (ids != null && !ids.isEmpty()) {
            spec = spec.and((root, query, cb) -> root.get("id").in(ids));
        }
        Sort sort = buildOrderSort(sortOpt);
        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
                .withZone(ZoneId.systemDefault());
        List<ExportColumn> columns = resolveExportColumns(fields, formatter);

        CriteriaBuilder cb = entityManager.getCriteriaBuilder();
        CriteriaQuery<Object[]> query = cb.createQuery(Object[].class);
        Root<Order> root = query.from(Order.class);
        query.multiselect(
                root.get("id"),
                root.get("tableNo"),
                root.get("createdAt"),
                root.get("diners"),
                root.get("amount"),
                root.get("paymentStatus"),
                root.get("status"),
                root.get("paymentMethod"),
                root.get("customerName"),
                root.get("remark"),
                root.get("cancelReason"),
                root.get("handledBy"),
                root.get("refundedAmount"),
                root.get("tags"),
                root.get("urgent"),
                root.get("paidAt"),
                root.get("completedAt"));
        query.where(spec.toPredicate(root, query, cb));

        List<jakarta.persistence.criteria.Order> criteriaOrders = new ArrayList<>();
        for (Sort.Order sortOrder : sort) {
            criteriaOrders.add(sortOrder.isAscending()
                    ? cb.asc(root.get(sortOrder.getProperty()))
                    : cb.desc(root.get(sortOrder.getProperty())));
        }
        query.orderBy(criteriaOrders);

        Writer writer = new BufferedWriter(new OutputStreamWriter(output, StandardCharsets.UTF_8));
        // BOM 便于 Excel 正确识别 UTF-8 中文
        writer.write('\uFEFF');
        writer.write(columns.stream().map(ExportColumn::header).collect(Collectors.joining(",")));
        writer.write('\n');

        StringBuilder line = new StringBuilder(128);
        // 逐行读取、逐行写出，避免把全部订单（或整份 CSV）放进内存
        try (var rows = entityManager.createQuery(query).getResultStream()) {
            var iterator = rows.iterator();
            while (iterator.hasNext()) {
                Object[] row = iterator.next();
                line.setLength(0);
                for (int i = 0; i < columns.size(); i++) {
                    if (i > 0) {
                        line.append(',');
                    }
                    line.append(csv(columns.get(i).value().apply(row)));
                }
                writer.write(line.append('\n').toString());
            }
        }
        writer.flush();
    }

    private List<ExportColumn> resolveExportColumns(List<String> fields, DateTimeFormatter formatter) {
        List<ExportColumn> all = exportColumns(formatter);
        if (fields == null || fields.isEmpty()) {
            return all;
        }
        Set<String> requested = new LinkedHashSet<>();
        for (String raw : fields) {
            if (raw == null) {
                continue;
            }
            for (String part : raw.split(",")) {
                String key = part.trim().toLowerCase(Locale.ROOT);
                if (!key.isEmpty()) {
                    requested.add(key);
                }
            }
        }
        if (requested.isEmpty()) {
            return all;
        }
        Set<String> supported = all.stream()
                .map(column -> column.key().toLowerCase(Locale.ROOT))
                .collect(Collectors.toSet());
        for (String key : requested) {
            if (!supported.contains(key)) {
                throw new IllegalArgumentException("不支持的导出字段: " + key);
            }
        }
        // 按固定列顺序输出，保证导出结果稳定
        return all.stream()
                .filter(column -> requested.contains(column.key().toLowerCase(Locale.ROOT)))
                .toList();
    }

    private List<ExportColumn> exportColumns(DateTimeFormatter formatter) {
        return List.of(
                new ExportColumn("id", "订单号", row -> row[0]),
                new ExportColumn("tableNo", "桌号", row -> row[1]),
                new ExportColumn("createdAt", "下单时间", row -> formatter.format((Instant) row[2])),
                new ExportColumn("diners", "人数", row -> row[3]),
                new ExportColumn("amount", "金额(元)", row -> money(row[4])),
                new ExportColumn("paymentStatus", "支付状态", row -> paymentStatusLabel((PaymentStatus) row[5])),
                new ExportColumn("status", "订单状态", row -> orderStatusLabel((OrderStatus) row[6])),
                new ExportColumn("paymentMethod", "支付方式", row -> row[7]),
                new ExportColumn("customerName", "顾客姓名", row -> row[8]),
                new ExportColumn("remark", "备注", row -> row[9]),
                new ExportColumn("cancelReason", "取消原因", row -> row[10]),
                new ExportColumn("handledBy", "操作人", row -> row[11]),
                new ExportColumn("refundedAmount", "退款金额(元)", row -> money(row[12])),
                new ExportColumn("tags", "标签", row -> String.join("、", tagsToList((String) row[13]))),
                new ExportColumn("urgent", "加急", row -> Boolean.TRUE.equals(row[14]) ? "是" : "否"),
                new ExportColumn("paidAt", "支付时间", row -> row[15] == null ? null : formatter.format((Instant) row[15])),
                new ExportColumn("completedAt", "完成时间", row -> row[16] == null ? null : formatter.format((Instant) row[16]))
        );
    }

    private String money(Object value) {
        return value == null ? null : ((BigDecimal) value).toPlainString();
    }

    @Transactional(readOnly = true)
    public Map<String, Long> countOrdersByStatus(AdminOrderFilters filters) {
        Specification<Order> spec = buildAdminOrderSpec(filters);

        CriteriaBuilder cb = entityManager.getCriteriaBuilder();
        CriteriaQuery<Object[]> query = cb.createQuery(Object[].class);
        Root<Order> root = query.from(Order.class);
        query.multiselect(root.get("status"), cb.count(root));
        query.where(spec.toPredicate(root, query, cb));
        query.groupBy(root.get("status"));

        Map<String, Long> counts = new LinkedHashMap<>();
        counts.put("ALL", 0L);
        for (OrderStatus value : OrderStatus.values()) {
            counts.put(value.name(), 0L);
        }
        long total = 0;
        for (Object[] row : entityManager.createQuery(query).getResultList()) {
            String statusName = ((OrderStatus) row[0]).name();
            long count = ((Number) row[1]).longValue();
            counts.put(statusName, count);
            total += count;
        }
        counts.put("ALL", total);
        return counts;
    }

    @Transactional(readOnly = true)
    public OrderSummaryResponse summarizeOrders(AdminOrderFilters filters) {
        Specification<Order> spec = buildAdminOrderSpec(filters);
        Specification<Order> paidSpec = spec.and((root, query, cb) -> cb.isTrue(root.get("paid")));

        // 在数据库中聚合，避免把符合条件的订单实体全部加载到内存
        long totalOrders = orderRepository.count(spec);
        long paidOrders = orderRepository.count(paidSpec);

        CriteriaBuilder cb = entityManager.getCriteriaBuilder();
        CriteriaQuery<BigDecimal> revenueQuery = cb.createQuery(BigDecimal.class);
        Root<Order> root = revenueQuery.from(Order.class);
        revenueQuery.select(cb.coalesce(cb.sum(root.<BigDecimal>get("amount")), BigDecimal.ZERO));
        revenueQuery.where(paidSpec.toPredicate(root, revenueQuery, cb));
        BigDecimal revenue = entityManager.createQuery(revenueQuery).getSingleResult();

        revenue = revenue.setScale(2, RoundingMode.HALF_UP);
        BigDecimal average = paidOrders == 0
                ? BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP)
                : revenue.divide(BigDecimal.valueOf(paidOrders), 2, RoundingMode.HALF_UP);
        return new OrderSummaryResponse(revenue, paidOrders, totalOrders, average);
    }

    private Sort buildOrderSort(String sortOpt) {
        if (sortOpt == null || sortOpt.isBlank()) {
            return Sort.by(Sort.Direction.DESC, "urgent").and(Sort.by(Sort.Direction.DESC, "createdAt"));
        }
        String[] parts = sortOpt.trim().split(",");
        if (parts.length != 2) {
            throw new IllegalArgumentException("Invalid sort: " + sortOpt);
        }
        String field = parts[0].trim();
        if (!field.equals("createdAt") && !field.equals("amount")) {
            throw new IllegalArgumentException("Invalid sort field: " + field);
        }
        String direction = parts[1].trim().toLowerCase(Locale.ROOT);
        Sort.Direction dir;
        if (direction.equals("asc")) {
            dir = Sort.Direction.ASC;
        } else if (direction.equals("desc")) {
            dir = Sort.Direction.DESC;
        } else {
            throw new IllegalArgumentException("Invalid sort direction: " + direction);
        }
        Sort sort = Sort.by(dir, field);
        // 时间排序时加急订单优先展示，其余条件不变
        if (field.equals("createdAt")) {
            return Sort.by(Sort.Direction.DESC, "urgent").and(sort);
        }
        return sort;
    }

    private Specification<Order> buildAdminOrderSpec(AdminOrderFilters filters) {
        final OrderStatus status = isBlank(filters.status()) ? null : parseStatus(filters.status());
        final PaymentStatus paymentStatus = isBlank(filters.paymentStatus())
                ? null : parsePaymentStatus(filters.paymentStatus());
        final Boolean archived = parseArchived(filters.archived());
        final String paymentMethod = isBlank(filters.paymentMethod())
                ? null : filters.paymentMethod().trim().toUpperCase(Locale.ROOT);
        final BigDecimal minAmount = filters.minAmount();
        final BigDecimal maxAmount = filters.maxAmount();
        final Integer minDiners = filters.minDiners();
        final Integer maxDiners = filters.maxDiners();
        final String tag = isBlank(filters.tag()) ? null : filters.tag().trim().toLowerCase(Locale.ROOT);
        final Boolean urgent = filters.urgent();

        String rawKeyword = filters.keyword() == null ? "" : filters.keyword().trim();
        String digits = rawKeyword.startsWith("#") ? rawKeyword.substring(1).trim() : rawKeyword;
        Long parsedKeyword = null;
        if (!digits.isEmpty()) {
            try {
                parsedKeyword = Long.parseLong(digits);
            } catch (NumberFormatException ignored) {
                parsedKeyword = null;
            }
        }
        final boolean keywordFilter = !rawKeyword.isEmpty();
        final Long keywordId = parsedKeyword;
        final Integer keywordTableNo = parsedKeyword == null || parsedKeyword > Integer.MAX_VALUE
                ? null : parsedKeyword.intValue();

        final LocalDate from = filters.from();
        final LocalDate to = filters.to();
        final Instant start = from == null ? null : from.atStartOfDay(ZoneId.systemDefault()).toInstant();
        final Instant end = to == null ? null : to.plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant();

        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (archived != null) {
                predicates.add(cb.equal(root.get("archived"), archived));
            }
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (paymentStatus != null) {
                predicates.add(cb.equal(root.get("paymentStatus"), paymentStatus));
            }
            if (paymentMethod != null) {
                predicates.add(cb.equal(cb.upper(root.get("paymentMethod")), paymentMethod));
            }
            if (minAmount != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("amount"), minAmount));
            }
            if (maxAmount != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("amount"), maxAmount));
            }
            if (minDiners != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("diners"), minDiners));
            }
            if (maxDiners != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("diners"), maxDiners));
            }
            if (tag != null) {
                predicates.add(cb.like(cb.lower(root.get("tags")), "%," + tag + ",%"));
            }
            if (urgent != null) {
                predicates.add(cb.equal(root.get("urgent"), urgent));
            }
            if (start != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("createdAt"), start));
            }
            if (end != null) {
                predicates.add(cb.lessThan(root.get("createdAt"), end));
            }
            if (keywordFilter) {
                List<Predicate> keywordPredicates = new ArrayList<>();
                if (keywordId != null) {
                    keywordPredicates.add(cb.equal(root.get("id"), keywordId));
                    if (keywordTableNo != null) {
                        keywordPredicates.add(cb.equal(root.get("tableNo"), keywordTableNo));
                    }
                }
                String like = "%" + rawKeyword.toLowerCase(Locale.ROOT) + "%";
                // 关键词同时按顾客姓名与菜品名模糊匹配（数字关键词也保留该能力）
                keywordPredicates.add(cb.like(cb.lower(root.get("customerName")), like));
                Subquery<Long> dishOrderIds = query.subquery(Long.class);
                Root<OrderItem> itemRoot = dishOrderIds.from(OrderItem.class);
                dishOrderIds.select(itemRoot.<Order>get("order").<Long>get("id"))
                        .where(cb.like(cb.lower(itemRoot.get("dishName")), like));
                keywordPredicates.add(root.get("id").in(dishOrderIds));
                predicates.add(cb.or(keywordPredicates.toArray(new Predicate[0])));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private String csv(Object value) {
        if (value == null) {
            return "";
        }
        String text = String.valueOf(value);
        if (text.contains(",") || text.contains("\"") || text.contains("\n") || text.contains("\r")) {
            return '"' + text.replace("\"", "\"\"") + '"';
        }
        return text;
    }

    private String paymentStatusLabel(PaymentStatus status) {
        return switch (status) {
            case UNPAID -> "未支付";
            case PAYING -> "支付中";
            case PAID -> "已支付";
            case FAILED -> "支付失败";
            case EXPIRED -> "已超时";
        };
    }

    private String orderStatusLabel(OrderStatus status) {
        return switch (status) {
            case WAIT_PAY -> "待支付";
            case PENDING -> "待制作";
            case COOKING -> "制作中";
            case COMPLETED -> "已完成";
            case CANCELLED -> "已取消";
        };
    }

    private Pageable pageRequest(int page, int size) {
        return PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), MAX_PAGE_SIZE));
    }

    private PageResponse<OrderResponse> toPageResponse(Page<Order> page) {
        List<OrderResponse> items = page.getContent().stream().map(this::toResponse).toList();
        return new PageResponse<>(items, page.getNumber(), page.getSize(), page.getTotalElements(), page.getTotalPages());
    }

    @Transactional
    public OrderResponse updateOrderStatus(Long id, String newStatus) {
        return updateOrderStatus(id, newStatus, null, null);
    }

    @Transactional
    public OrderResponse updateOrderStatus(Long id, String newStatus, String cancelReason, String operator) {
        Order order = orderRepository.findById(id).orElseThrow(() -> new IllegalArgumentException("Order not found: " + id));
        OrderStatus status = parseStatus(newStatus);
        if (status == order.getStatus()) {
            return toResponse(order);
        }
        OrderStatus previousStatus = order.getStatus();
        Set<OrderStatus> allowed = ADMIN_TRANSITIONS.getOrDefault(previousStatus, Set.of());
        if (!allowed.contains(status)) {
            throw new IllegalArgumentException("不允许从 " + order.getStatus() + " 变更为 " + status);
        }
        if (status == OrderStatus.COMPLETED) {
            order.setCompletedAt(Instant.now());
        }
        if (status == OrderStatus.CANCELLED) {
            order.setCancelReason(cancelReason == null || cancelReason.isBlank() ? null : cancelReason.trim());
        }
        if (operator != null && !operator.isBlank()) {
            order.setHandledBy(operator.trim());
        }
        order.setStatus(status);
        Order saved = orderRepository.save(order);

        String detail = orderStatusLabel(previousStatus) + " → " + orderStatusLabel(status);
        if (status == OrderStatus.CANCELLED && saved.getCancelReason() != null) {
            detail += "，原因：" + saved.getCancelReason();
        }
        recordAudit(saved.getId(), "STATUS_CHANGE", detail, operator);

        OrderResponse resp = toResponse(saved);
        realtimeNotificationService.broadcastOrderUpdate(toWs(saved, resp));
        return resp;
    }

    @Transactional(readOnly = true)
    public List<OrderRefundResponse> listRefunds(Long orderId) {
        if (!orderRepository.existsById(orderId)) {
            throw new IllegalArgumentException("Order not found: " + orderId);
        }
        return orderRefundRepository.findByOrderIdOrderByCreatedAtDesc(orderId).stream()
                .map(this::toRefundResponse)
                .toList();
    }

    @Transactional
    public OrderRefundResponse createRefund(Long orderId, OrderRefundCreateRequest req, String operator) {
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new IllegalArgumentException("Order not found: " + orderId));
        if (!order.isPaid()) {
            throw new IllegalArgumentException("未支付订单不能退款");
        }
        BigDecimal amount = req.amount() == null
                ? BigDecimal.ZERO
                : req.amount().setScale(2, RoundingMode.HALF_UP);
        if (amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("退款金额必须大于0");
        }
        BigDecimal refundable = order.getAmount().subtract(order.getRefundedAmount()).setScale(2, RoundingMode.HALF_UP);
        if (amount.compareTo(refundable) > 0) {
            throw new IllegalArgumentException("退款金额不能超过可退金额 ¥ " + refundable.toPlainString());
        }

        OrderRefund refund = new OrderRefund();
        refund.setOrderId(order.getId());
        refund.setAmount(amount);
        refund.setReason(req.reason() == null || req.reason().isBlank() ? null : req.reason().trim());
        refund.setOperator(operator == null || operator.isBlank() ? null : operator.trim());
        refund.setCreatedAt(Instant.now());
        OrderRefund savedRefund = orderRefundRepository.save(refund);

        order.setRefundedAmount(order.getRefundedAmount().add(amount));
        Order savedOrder = orderRepository.save(order);

        String detail = "退款 ¥ " + amount.toPlainString()
                + (savedRefund.getReason() == null ? "" : "，原因：" + savedRefund.getReason());
        recordAudit(savedOrder.getId(), "REFUND", detail, operator);

        // 推送订单变更，让后台列表上的已退款金额实时更新
        OrderResponse resp = toResponse(savedOrder);
        realtimeNotificationService.broadcastOrderUpdate(toWs(savedOrder, resp));
        return toRefundResponse(savedRefund);
    }

    /**
     * 批量归档/恢复历史订单。传 ids 时按订单号处理，否则按筛选条件处理；仅处理已完成/已取消订单。
     *
     * @return 实际更新的订单数
     */
    @Transactional
    public int updateArchive(OrderArchiveRequest req) {
        return updateArchive(req, null);
    }

    @Transactional
    public int updateArchive(OrderArchiveRequest req, String operator) {
        boolean archived = req.archived() == null || req.archived();
        Specification<Order> spec = buildAdminOrderSpec(new AdminOrderFilters(
                        req.status(), req.paymentStatus(), req.keyword(), req.from(), req.to(), "all",
                        null, null, null, null, null, null, null))
                .and((root, query, cb) -> root.get("status").in(
                        OrderStatus.COMPLETED, OrderStatus.CANCELLED));
        if (req.ids() != null && !req.ids().isEmpty()) {
            spec = spec.and((root, query, cb) -> root.get("id").in(req.ids()));
        }

        // 先取出目标 ID，再用批量 UPDATE，避免逐个加载订单
        CriteriaBuilder cb = entityManager.getCriteriaBuilder();
        CriteriaQuery<Long> idQuery = cb.createQuery(Long.class);
        Root<Order> idRoot = idQuery.from(Order.class);
        idQuery.select(idRoot.get("id"));
        idQuery.where(spec.toPredicate(idRoot, idQuery, cb));
        List<Long> ids = entityManager.createQuery(idQuery).getResultList();
        if (ids.isEmpty()) {
            return 0;
        }

        CriteriaUpdate<Order> update = cb.createCriteriaUpdate(Order.class);
        Root<Order> updateRoot = update.from(Order.class);
        update.set("archived", archived);
        update.set("archivedAt", archived ? Instant.now() : null);
        update.where(updateRoot.get("id").in(ids));
        int updated = entityManager.createQuery(update).executeUpdate();
        if (updated > 0) {
            String action = archived ? "ARCHIVE" : "RESTORE";
            String detail = archived ? "订单已归档" : "订单已恢复归档";
            List<OrderAuditLog> logs = new ArrayList<>(ids.size());
            for (Long id : ids) {
                logs.add(buildAuditLog(id, action, detail, operator));
            }
            orderAuditLogRepository.saveAll(logs);
        }
        return updated;
    }

    @Transactional(readOnly = true)
    public List<String> listTags() {
        CriteriaBuilder cb = entityManager.getCriteriaBuilder();
        CriteriaQuery<String> query = cb.createQuery(String.class);
        Root<Order> root = query.from(Order.class);
        query.select(root.get("tags")).where(cb.isNotNull(root.get("tags")));
        Set<String> tags = new TreeSet<>();
        for (String raw : entityManager.createQuery(query).getResultList()) {
            tags.addAll(tagsToList(raw));
        }
        return new ArrayList<>(tags);
    }

    @Transactional
    public OrderResponse updateTags(Long id, OrderTagsUpdateRequest req) {
        return updateTags(id, req, null);
    }

    @Transactional
    public OrderResponse updateTags(Long id, OrderTagsUpdateRequest req, String operator) {
        Order order = orderRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Order not found: " + id));
        if (req.tags() != null) {
            order.setTags(toCanonicalTags(req.tags()));
        }
        if (req.urgent() != null) {
            order.setUrgent(req.urgent());
        }
        Order saved = orderRepository.save(order);
        if (req.tags() != null) {
            List<String> tags = tagsToList(saved.getTags());
            String detail = "标签：" + (tags.isEmpty() ? "无" : String.join("、", tags));
            if (req.urgent() != null) {
                detail += "；加急：" + (saved.isUrgent() ? "是" : "否");
            }
            recordAudit(saved.getId(), "TAGS", detail, operator);
        } else if (req.urgent() != null) {
            recordAudit(saved.getId(), "URGENT", saved.isUrgent() ? "标记加急" : "取消加急", operator);
        }
        OrderResponse resp = toResponse(saved);
        realtimeNotificationService.broadcastOrderUpdate(toWs(saved, resp));
        return resp;
    }

    @Transactional
    public int batchUpdateTags(OrderTagsBatchRequest req) {
        return batchUpdateTags(req, null);
    }

    @Transactional
    public int batchUpdateTags(OrderTagsBatchRequest req, String operator) {
        String addTag = normalizeTag(req.addTag());
        if (addTag == null && req.urgent() == null) {
            return 0;
        }
        int updated = 0;
        List<OrderAuditLog> logs = new ArrayList<>();
        for (Long id : req.ids()) {
            Optional<Order> found = orderRepository.findById(id);
            if (found.isEmpty()) {
                continue;
            }
            Order order = found.get();
            if (addTag != null) {
                List<String> tags = tagsToList(order.getTags());
                if (!tags.contains(addTag)) {
                    tags.add(addTag);
                    order.setTags(toCanonicalTags(tags));
                }
            }
            if (req.urgent() != null) {
                order.setUrgent(req.urgent());
            }
            orderRepository.save(order);
            if (addTag != null) {
                logs.add(buildAuditLog(id, "TAGS", "批量追加标签：" + addTag, operator));
            } else {
                logs.add(buildAuditLog(id, "URGENT", req.urgent() ? "批量标记加急" : "批量取消加急", operator));
            }
            updated++;
        }
        if (!logs.isEmpty()) {
            orderAuditLogRepository.saveAll(logs);
        }
        return updated;
    }

    /**
     * 按当前筛选条件生成销售报表：菜品销量排行 + 下单时段分布。
     */
    @Transactional(readOnly = true)
    public OrderReportResponse getReport(AdminOrderFilters filters) {
        Specification<Order> spec = buildAdminOrderSpec(filters);
        CriteriaBuilder cb = entityManager.getCriteriaBuilder();

        CriteriaQuery<Object[]> dishQuery = cb.createQuery(Object[].class);
        Root<Order> dishRoot = dishQuery.from(Order.class);
        Join<Order, OrderItem> item = dishRoot.join("items");
        dishQuery.multiselect(
                item.get("dishName"),
                cb.sum(item.get("quantity")),
                cb.sum(item.get("totalPrice")));
        dishQuery.where(spec.toPredicate(dishRoot, dishQuery, cb));
        dishQuery.groupBy(item.get("dishName"));
        dishQuery.orderBy(cb.desc(cb.sum(item.get("quantity"))), cb.asc(item.get("dishName")));

        List<OrderReportResponse.DishSalesRow> ranking = new ArrayList<>();
        for (Object[] row : entityManager.createQuery(dishQuery).setMaxResults(20).getResultList()) {
            ranking.add(new OrderReportResponse.DishSalesRow(
                    (String) row[0],
                    row[1] == null ? 0L : ((Number) row[1]).longValue(),
                    scaleAmount(row[2])));
        }

        CriteriaQuery<Object[]> hourQuery = cb.createQuery(Object[].class);
        Root<Order> hourRoot = hourQuery.from(Order.class);
        hourQuery.multiselect(hourRoot.get("createdAt"), hourRoot.get("amount"));
        hourQuery.where(spec.toPredicate(hourRoot, hourQuery, cb));

        long[] counts = new long[24];
        BigDecimal[] amounts = new BigDecimal[24];
        Arrays.fill(amounts, BigDecimal.ZERO);
        long totalOrders = 0;
        BigDecimal totalAmount = BigDecimal.ZERO;
        for (Object[] row : entityManager.createQuery(hourQuery).getResultList()) {
            Instant createdAt = (Instant) row[0];
            BigDecimal amount = row[1] == null ? BigDecimal.ZERO : (BigDecimal) row[1];
            int hour = createdAt.atZone(ZoneId.systemDefault()).getHour();
            counts[hour]++;
            amounts[hour] = amounts[hour].add(amount);
            totalOrders++;
            totalAmount = totalAmount.add(amount);
        }
        List<OrderReportResponse.HourlySalesRow> hourly = new ArrayList<>(24);
        for (int hour = 0; hour < 24; hour++) {
            hourly.add(new OrderReportResponse.HourlySalesRow(hour, counts[hour], scaleAmount(amounts[hour])));
        }
        return new OrderReportResponse(ranking, hourly, totalOrders, scaleAmount(totalAmount));
    }

    /**
     * 支付对账：按支付方式汇总已支付金额与退款金额。
     */
    @Transactional(readOnly = true)
    public OrderReconciliationResponse getReconciliation(AdminOrderFilters filters) {
        Specification<Order> spec = buildAdminOrderSpec(filters)
                .and((root, query, cb) -> cb.isTrue(root.get("paid")));
        CriteriaBuilder cb = entityManager.getCriteriaBuilder();
        CriteriaQuery<Object[]> query = cb.createQuery(Object[].class);
        Root<Order> root = query.from(Order.class);
        query.multiselect(
                root.get("paymentMethod"),
                cb.count(root),
                cb.sum(root.get("amount")),
                cb.sum(root.get("refundedAmount")));
        query.where(spec.toPredicate(root, query, cb));
        query.groupBy(root.get("paymentMethod"));
        query.orderBy(cb.asc(root.get("paymentMethod")));

        List<OrderReconciliationResponse.Row> rows = new ArrayList<>();
        BigDecimal totalPaid = BigDecimal.ZERO;
        BigDecimal totalRefunded = BigDecimal.ZERO;
        for (Object[] row : entityManager.createQuery(query).getResultList()) {
            String method = (String) row[0];
            long paidOrders = row[1] == null ? 0L : ((Number) row[1]).longValue();
            BigDecimal paidAmount = scaleAmount(row[2]);
            BigDecimal refundedAmount = scaleAmount(row[3]);
            BigDecimal net = paidAmount.subtract(refundedAmount).setScale(2, RoundingMode.HALF_UP);
            rows.add(new OrderReconciliationResponse.Row(method, paidOrders, paidAmount, refundedAmount, net));
            totalPaid = totalPaid.add(paidAmount);
            totalRefunded = totalRefunded.add(refundedAmount);
        }
        return new OrderReconciliationResponse(
                rows,
                scaleAmount(totalPaid),
                scaleAmount(totalRefunded),
                scaleAmount(totalPaid.subtract(totalRefunded)));
    }

    /**
     * 查询订单操作审计日志（时间倒序）。
     */
    @Transactional(readOnly = true)
    public List<OrderAuditLogResponse> listAuditLogs(Long orderId) {
        if (!orderRepository.existsById(orderId)) {
            throw new IllegalArgumentException("Order not found: " + orderId);
        }
        return orderAuditLogRepository.findByOrderIdOrderByCreatedAtDescIdDesc(orderId).stream()
                .map(log -> new OrderAuditLogResponse(
                        log.getId(),
                        log.getOrderId(),
                        log.getAction(),
                        auditActionLabel(log.getAction()),
                        log.getDetail(),
                        log.getOperator(),
                        log.getCreatedAt()))
                .toList();
    }

    /**
     * 后厨看板：待制作与制作中的订单，加急优先、下单时间升序。
     */
    @Transactional(readOnly = true)
    public List<OrderResponse> listKdsOrders() {
        Specification<Order> spec = (root, query, cb) -> cb.and(
                cb.equal(root.get("archived"), false),
                root.get("status").in(OrderStatus.PENDING, OrderStatus.COOKING));
        Sort sort = Sort.by(Sort.Direction.DESC, "urgent").and(Sort.by(Sort.Direction.ASC, "createdAt"));
        return orderRepository.findAll(spec, sort).stream().map(this::toResponse).toList();
    }

    /**
     * 转台：把源桌台的进行中订单迁移到目标桌台。
     */
    @Transactional
    public int transferTable(TableTransferRequest req) {
        if (req.fromTableNo() == null || req.toTableNo() == null) {
            throw new IllegalArgumentException("请选择源桌台与目标桌台");
        }
        if (req.fromTableNo().equals(req.toTableNo())) {
            throw new IllegalArgumentException("目标桌台不能与源桌台相同");
        }
        tableSessionRepository.findByTableNo(req.toTableNo())
                .orElseThrow(() -> new IllegalArgumentException("目标桌台不存在: " + req.toTableNo()));
        Specification<Order> spec = (root, query, cb) -> cb.and(
                cb.equal(root.get("tableNo"), req.fromTableNo()),
                cb.equal(root.get("archived"), false),
                root.get("status").in(OrderStatus.WAIT_PAY, OrderStatus.PENDING, OrderStatus.COOKING));
        List<Order> orders = orderRepository.findAll(spec);
        if (orders.isEmpty()) {
            return 0;
        }
        for (Order order : orders) {
            order.setTableNo(req.toTableNo());
        }
        orderRepository.saveAll(orders);
        for (Order order : orders) {
            OrderResponse resp = toResponse(order);
            realtimeNotificationService.broadcastOrderUpdate(toWs(order, resp));
        }
        return orders.size();
    }

    /**
     * 拆单：把订单中的部分明细拆到同一桌台的新订单。
     * 仅待制作/制作中且未退款的订单可拆；优惠与积分按金额比例分摊，保证两单合计不变。
     */
    @Transactional
    public OrderResponse splitOrder(Long id, OrderSplitRequest req, String operator) {
        Order order = orderRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Order not found: " + id));
        if (order.isArchived()) {
            throw new IllegalArgumentException("已归档订单不能拆单");
        }
        if (order.getStatus() != OrderStatus.PENDING && order.getStatus() != OrderStatus.COOKING) {
            throw new IllegalArgumentException("仅待制作/制作中的订单可以拆单");
        }
        if (order.getRefundedAmount().signum() > 0) {
            throw new IllegalArgumentException("已有退款的订单不能拆单");
        }
        if (req == null || req.items() == null || req.items().isEmpty()) {
            throw new IllegalArgumentException("请选择要拆出的菜品与数量");
        }

        Map<Long, OrderItem> itemMap = new HashMap<>();
        for (OrderItem item : order.getItems()) {
            itemMap.put(item.getId(), item);
        }

        Map<Long, Integer> splitQty = new LinkedHashMap<>();
        for (OrderSplitRequest.Item line : req.items()) {
            if (line.itemId() == null || line.quantity() == null || line.quantity() <= 0) {
                throw new IllegalArgumentException("拆单数量必须大于 0");
            }
            OrderItem item = itemMap.get(line.itemId());
            if (item == null) {
                throw new IllegalArgumentException("订单明细不存在：" + line.itemId());
            }
            int qty = splitQty.merge(line.itemId(), line.quantity(), Integer::sum);
            if (qty > item.getQuantity()) {
                throw new IllegalArgumentException("拆出数量超过「" + item.getDishName() + "」的剩余数量");
            }
        }

        BigDecimal oldGross = order.getItems().stream()
                .map(OrderItem::getTotalPrice)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal oldDiscount = order.getDiscountAmount();
        int oldPoints = order.getPointsUsed();

        Order newOrder = new Order();
        newOrder.setTableNo(order.getTableNo());
        newOrder.setDiners(order.getDiners());
        newOrder.setCustomerName(order.getCustomerName());
        newOrder.setCustomerPhone(order.getCustomerPhone());
        newOrder.setRemark(order.getRemark());
        newOrder.setStatus(order.getStatus());
        newOrder.setCreatedAt(Instant.now());
        newOrder.setPaymentExpiresAt(order.getPaymentExpiresAt() == null
                ? newOrder.getCreatedAt().plus(5, ChronoUnit.MINUTES)
                : order.getPaymentExpiresAt());
        newOrder.setPaymentMethod(order.getPaymentMethod());
        newOrder.setPaid(order.isPaid());
        newOrder.setPaymentStatus(order.getPaymentStatus() == null
                ? PaymentStatus.UNPAID
                : order.getPaymentStatus());
        newOrder.setPaidAt(order.getPaidAt());
        newOrder.setCompletedAt(order.getCompletedAt());
        newOrder.setHandledBy(operator);
        newOrder.setUrgent(order.isUrgent());
        newOrder.setCouponCode(null);

        BigDecimal splitGross = BigDecimal.ZERO;
        List<OrderItem> originals = new ArrayList<>(order.getItems());
        for (OrderItem origin : originals) {
            Integer qty = splitQty.get(origin.getId());
            if (qty == null) {
                continue;
            }
            int remain = origin.getQuantity() - qty;
            if (remain <= 0) {
                order.getItems().remove(origin);
            } else {
                origin.setQuantity(remain);
                origin.setTotalPrice(origin.getUnitPrice().multiply(BigDecimal.valueOf(remain)));
            }

            OrderItem part = new OrderItem();
            part.setOrder(newOrder);
            part.setDishId(origin.getDishId());
            part.setDishName(origin.getDishName());
            part.setQuantity(qty);
            part.setPortion(origin.getPortion());
            part.setUnitPrice(origin.getUnitPrice());
            part.setTotalPrice(origin.getUnitPrice().multiply(BigDecimal.valueOf(qty)));
            newOrder.getItems().add(part);
            splitGross = splitGross.add(part.getTotalPrice());
        }

        BigDecimal splitDiscount = oldGross.signum() > 0
                ? oldDiscount.multiply(splitGross).divide(oldGross, 2, RoundingMode.HALF_UP)
                : BigDecimal.ZERO;
        int splitPoints = oldGross.signum() > 0
                ? BigDecimal.valueOf(oldPoints).multiply(splitGross)
                        .divide(oldGross, 0, RoundingMode.DOWN).intValue()
                : 0;

        newOrder.setOriginalAmount(splitGross.setScale(2, RoundingMode.HALF_UP));
        newOrder.setDiscountAmount(splitDiscount);
        newOrder.setPointsUsed(splitPoints);
        newOrder.setAmount(splitGross.subtract(splitDiscount).setScale(2, RoundingMode.HALF_UP));

        BigDecimal remainGross = oldGross.subtract(splitGross);
        BigDecimal remainDiscount = oldDiscount.subtract(splitDiscount);
        order.setOriginalAmount(remainGross.setScale(2, RoundingMode.HALF_UP));
        order.setDiscountAmount(remainDiscount);
        order.setPointsUsed(oldPoints - splitPoints);
        order.setAmount(remainGross.subtract(remainDiscount).max(BigDecimal.ZERO)
                .setScale(2, RoundingMode.HALF_UP));

        orderRepository.save(order);
        Order savedNew = orderRepository.save(newOrder);

        recordAudit(order.getId(), "SPLIT",
                "拆出订单 #" + savedNew.getId() + "，金额 ¥ " + savedNew.getAmount().toPlainString(), operator);
        recordAudit(savedNew.getId(), "SPLIT",
                "由订单 #" + order.getId() + " 拆出，金额 ¥ " + savedNew.getAmount().toPlainString(), operator);

        OrderResponse resp = toResponse(savedNew);
        realtimeNotificationService.broadcastOrderUpdate(toWs(order, toResponse(order)));
        realtimeNotificationService.broadcastOrderUpdate(toWs(savedNew, resp));
        return resp;
    }

    @Transactional(readOnly = true)
    public PageResponse<OrderAuditLogResponse> pageAuditLogs(Long orderId, String action, int page, int size) {
        Specification<OrderAuditLog> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (orderId != null) {
                predicates.add(cb.equal(root.get("orderId"), orderId));
            }
            if (action != null && !action.isBlank()) {
                predicates.add(cb.equal(root.get("action"), action.trim().toUpperCase(Locale.ROOT)));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
        Pageable pageable = PageRequest.of(
                Math.max(page, 0),
                Math.min(Math.max(size, 1), MAX_PAGE_SIZE),
                Sort.by(Sort.Direction.DESC, "createdAt").and(Sort.by(Sort.Direction.DESC, "id")));
        Page<OrderAuditLog> result = orderAuditLogRepository.findAll(spec, pageable);
        var items = result.getContent().stream()
                .map(log -> new OrderAuditLogResponse(
                        log.getId(),
                        log.getOrderId(),
                        log.getAction(),
                        auditActionLabel(log.getAction()),
                        log.getDetail(),
                        log.getOperator(),
                        log.getCreatedAt()))
                .toList();
        return new PageResponse<>(items, result.getNumber(), result.getSize(),
                result.getTotalElements(), result.getTotalPages());
    }

    /**
     * 清理指定日期之前的审计日志。
     */
    @Transactional
    public int cleanupAuditLogs(LocalDate before) {
        if (before == null) {
            throw new IllegalArgumentException("请选择清理截止日期");
        }
        Instant cutoff = before.atStartOfDay(ZoneId.systemDefault()).toInstant();
        return (int) orderAuditLogRepository.deleteByCreatedAtBefore(cutoff);
    }

    /**
     * 顾客消费档案：按顾客姓名统计订单数、消费金额与常点菜品。
     */
    @Transactional(readOnly = true)
    public CustomerProfileResponse getCustomerProfile(String name) {
        String customerName = name == null ? "" : name.trim();
        if (customerName.isEmpty()) {
            throw new IllegalArgumentException("顾客姓名不能为空");
        }
        Specification<Order> spec = (root, query, cb) -> cb.equal(root.get("customerName"), customerName);

        long orderCount = orderRepository.count(spec);
        long paidOrderCount = orderRepository.count(
                spec.and((root, query, cb) -> cb.isTrue(root.get("paid"))));

        CriteriaBuilder cb = entityManager.getCriteriaBuilder();

        CriteriaQuery<Object[]> aggQuery = cb.createQuery(Object[].class);
        Root<Order> aggRoot = aggQuery.from(Order.class);
        aggQuery.multiselect(cb.min(aggRoot.get("createdAt")), cb.max(aggRoot.get("createdAt")));
        aggQuery.where(spec.toPredicate(aggRoot, aggQuery, cb));
        Object[] range = entityManager.createQuery(aggQuery).getSingleResult();
        Instant firstOrderAt = (Instant) range[0];
        Instant lastOrderAt = (Instant) range[1];

        CriteriaQuery<Object[]> paidQuery = cb.createQuery(Object[].class);
        Root<Order> paidRoot = paidQuery.from(Order.class);
        paidQuery.multiselect(
                cb.coalesce(cb.sum(paidRoot.get("amount")), BigDecimal.ZERO),
                cb.coalesce(cb.sum(paidRoot.get("refundedAmount")), BigDecimal.ZERO));
        paidQuery.where(spec.and((root, query, c) -> c.isTrue(root.get("paid")))
                .toPredicate(paidRoot, paidQuery, cb));
        Object[] paidAgg = entityManager.createQuery(paidQuery).getSingleResult();
        BigDecimal totalAmount = scaleAmount(paidAgg[0]);
        BigDecimal refundedAmount = scaleAmount(paidAgg[1]);
        BigDecimal average = paidOrderCount == 0
                ? BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP)
                : totalAmount.divide(BigDecimal.valueOf(paidOrderCount), 2, RoundingMode.HALF_UP);

        CriteriaQuery<Object[]> dishQuery = cb.createQuery(Object[].class);
        Root<Order> dishRoot = dishQuery.from(Order.class);
        Join<Order, OrderItem> item = dishRoot.join("items");
        dishQuery.multiselect(
                item.get("dishName"),
                cb.sum(item.get("quantity")),
                cb.sum(item.get("totalPrice")));
        dishQuery.where(spec.toPredicate(dishRoot, dishQuery, cb));
        dishQuery.groupBy(item.get("dishName"));
        dishQuery.orderBy(cb.desc(cb.sum(item.get("quantity"))), cb.asc(item.get("dishName")));
        List<CustomerProfileResponse.DishPreference> topDishes = new ArrayList<>();
        for (Object[] row : entityManager.createQuery(dishQuery).setMaxResults(5).getResultList()) {
            topDishes.add(new CustomerProfileResponse.DishPreference(
                    (String) row[0],
                    row[1] == null ? 0L : ((Number) row[1]).longValue(),
                    scaleAmount(row[2])));
        }

        return new CustomerProfileResponse(
                customerName, orderCount, paidOrderCount, totalAmount, refundedAmount, average,
                firstOrderAt, lastOrderAt, topDishes);
    }

    private void recordAudit(Long orderId, String action, String detail, String operator) {
        orderAuditLogRepository.save(buildAuditLog(orderId, action, detail, operator));
    }

    private OrderAuditLog buildAuditLog(Long orderId, String action, String detail, String operator) {
        OrderAuditLog log = new OrderAuditLog();
        log.setOrderId(orderId);
        log.setAction(action);
        if (detail != null) {
            String trimmed = detail.trim();
            log.setDetail(trimmed.length() > 500 ? trimmed.substring(0, 500) : trimmed);
        }
        if (operator != null && !operator.isBlank()) {
            log.setOperator(operator.trim());
        }
        log.setCreatedAt(Instant.now());
        return log;
    }

    private String auditActionLabel(String action) {
        if (action == null) {
            return "操作";
        }
        return switch (action) {
            case "STATUS_CHANGE" -> "状态变更";
            case "REFUND" -> "退款";
            case "TAGS" -> "标签变更";
            case "URGENT" -> "加急标记";
            case "ARCHIVE" -> "归档";
            case "RESTORE" -> "恢复归档";
            case "SPLIT" -> "拆单";
            default -> action;
        };
    }

    private BigDecimal scaleAmount(Object value) {
        if (value == null) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        return ((BigDecimal) value).setScale(2, RoundingMode.HALF_UP);
    }

    private String normalizeTag(String value) {
        if (value == null) {
            return null;
        }
        String tag = value.trim().replace(",", "").replace("，", "");
        if (tag.isEmpty()) {
            return null;
        }
        return tag.length() > 20 ? tag.substring(0, 20) : tag;
    }

    private String toCanonicalTags(List<String> tags) {
        LinkedHashSet<String> normalized = new LinkedHashSet<>();
        for (String tag : tags) {
            String value = normalizeTag(tag);
            if (value != null) {
                normalized.add(value);
            }
            if (normalized.size() >= 10) {
                break;
            }
        }
        StringBuilder sb = new StringBuilder(",");
        for (String tag : normalized) {
            if (sb.length() + tag.length() + 2 > 255) {
                break;
            }
            sb.append(tag).append(',');
        }
        return sb.length() == 1 ? null : sb.toString();
    }

    private List<String> tagsToList(String raw) {
        List<String> tags = new ArrayList<>();
        if (raw == null || raw.isBlank()) {
            return tags;
        }
        for (String part : raw.split(",")) {
            String tag = part.trim();
            if (!tag.isEmpty()) {
                tags.add(tag);
            }
        }
        return tags;
    }

    private OrderRefundResponse toRefundResponse(OrderRefund refund) {
        return new OrderRefundResponse(
                refund.getId(),
                refund.getOrderId(),
                refund.getAmount(),
                refund.getReason(),
                refund.getOperator(),
                refund.getCreatedAt()
        );
    }

    private OrderStatus parseStatus(String status) {
        try {
            return OrderStatus.valueOf(status.trim().toUpperCase(Locale.ROOT));
        } catch (Exception e) {
            throw new IllegalArgumentException("Invalid status: " + status);
        }
    }

    private PaymentStatus parsePaymentStatus(String paymentStatus) {
        try {
            return PaymentStatus.valueOf(paymentStatus.trim().toUpperCase(Locale.ROOT));
        } catch (Exception e) {
            throw new IllegalArgumentException("Invalid paymentStatus: " + paymentStatus);
        }
    }

    /**
     * 归档筛选：缺省只看未归档；all 表示不限归档状态。
     */
    private Boolean parseArchived(String archivedOpt) {
        if (archivedOpt == null || archivedOpt.isBlank()) {
            return Boolean.FALSE;
        }
        String value = archivedOpt.trim();
        if ("all".equalsIgnoreCase(value)) {
            return null;
        }
        if ("true".equalsIgnoreCase(value)) {
            return Boolean.TRUE;
        }
        if ("false".equalsIgnoreCase(value)) {
            return Boolean.FALSE;
        }
        throw new IllegalArgumentException("Invalid archived: " + archivedOpt);
    }

    private OrderResponse toResponse(Order order) {
        List<OrderItemResponse> items = order.getItems().stream()
                .map(i -> new OrderItemResponse(
                        i.getId(),
                        i.getDishId(),
                        i.getDishName(),
                        i.getPortion().name(),
                        i.getQuantity(),
                        i.getUnitPrice(),
                        i.getTotalPrice()
                ))
                .toList();

        return new OrderResponse(
                order.getId(),
                order.getTableNo(),
                order.getDiners(),
                order.getCustomerName(),
                order.getCustomerPhone(),
                order.getRemark(),
                order.getStatus().name(),
                order.getCreatedAt(),
                order.getAmount(),
                order.getOriginalAmount(),
                order.getDiscountAmount(),
                order.getCouponCode(),
                order.getPointsUsed(),
                order.getPaymentMethod(),
                order.isPaid(),
                order.getPaymentStatus() == null ? null : order.getPaymentStatus().name(),
                order.getPaymentExpiresAt(),
                order.getPaymentAttemptId(),
                order.getPaymentStartedAt(),
                order.getPaidAt(),
                order.getCompletedAt(),
                order.getCancelReason(),
                order.getHandledBy(),
                order.getRefundedAmount(),
                order.isArchived(),
                order.getArchivedAt(),
                tagsToList(order.getTags()),
                order.isUrgent(),
                items
        );
    }

    private Order requireOrderForTable(Long id, Integer expectedTableNo) {
        Order order = orderRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Order not found: " + id));
        if (expectedTableNo != null && !Objects.equals(order.getTableNo(), expectedTableNo)) {
            throw new IllegalArgumentException("无权限操作该订单");
        }
        return order;
    }

    private Portion parsePortion(String portion) {
        try {
            return Portion.valueOf(portion.trim().toUpperCase(Locale.ROOT));
        } catch (Exception e) {
            throw new IllegalArgumentException("Invalid portion: " + portion);
        }
    }

    private void validatePortion(Dish dish, Portion portion) {
        DishPortionOption option = dish.getPortionOption() == null ? DishPortionOption.BOTH : dish.getPortionOption();
        if (portion == Portion.SMALL && option == DishPortionOption.LARGE_ONLY) {
            throw new IllegalArgumentException("菜品「" + dish.getName() + "」仅支持大份");
        }
        if (portion == Portion.LARGE && option == DishPortionOption.SMALL_ONLY) {
            throw new IllegalArgumentException("菜品「" + dish.getName() + "」仅支持小份");
        }
    }

    private BigDecimal computeUnitPrice(Dish dish, Portion portion) {
        if (portion == Portion.LARGE) {
            BigDecimal largePrice = dish.getLargePrice();
            if (largePrice == null) {
                throw new IllegalArgumentException("菜品「" + dish.getName() + "」未配置大份价格");
            }
            return largePrice;
        }
        return dish.getPrice() == null ? BigDecimal.ZERO : dish.getPrice();
    }

    private OrderUpdateMessage toWs(Order saved, OrderResponse resp) {
        return new OrderUpdateMessage(
                saved.getId(),
                saved.getTableNo(),
                saved.getDiners(),
                saved.getCustomerName(),
                saved.getRemark(),
                saved.getStatus().name(),
                saved.getCreatedAt(),
                saved.getAmount(),
                saved.getPaymentMethod(),
                saved.isPaid(),
                saved.getPaymentStatus() == null ? null : saved.getPaymentStatus().name(),
                saved.getPaymentExpiresAt(),
                saved.getPaymentAttemptId(),
                saved.getPaymentStartedAt(),
                resp.items()
        );
    }
}

