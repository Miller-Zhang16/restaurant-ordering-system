package com.haomei.haomei.service;

import com.haomei.haomei.dto.OrderArchiveRequest;
import com.haomei.haomei.dto.OrderCreateRequest;
import com.haomei.haomei.dto.OrderItemCreateRequest;
import com.haomei.haomei.dto.OrderItemResponse;
import com.haomei.haomei.dto.OrderRefundCreateRequest;
import com.haomei.haomei.dto.OrderRefundResponse;
import com.haomei.haomei.dto.OrderResponse;
import com.haomei.haomei.dto.OrderSummaryResponse;
import com.haomei.haomei.dto.PageResponse;
import com.haomei.haomei.dto.TableBillPayFailure;
import com.haomei.haomei.dto.TableBillPayResult;
import com.haomei.haomei.repository.DishRepository;
import com.haomei.haomei.repository.OrderRefundRepository;
import com.haomei.haomei.repository.OrderRepository;
import com.haomei.haomei.repository.TableSessionRepository;
import com.haomei.haomei.entity.Dish;
import com.haomei.haomei.entity.DishPortionOption;
import com.haomei.haomei.entity.Order;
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
    private final DishRepository dishRepository;
    private final TableSessionRepository tableSessionRepository;
    private final RealtimeNotificationService realtimeNotificationService;
    private final OrderSettlementService orderSettlementService;
    private final EntityManager entityManager;

    public OrderService(
            OrderRepository orderRepository,
            OrderRefundRepository orderRefundRepository,
            DishRepository dishRepository,
            TableSessionRepository tableSessionRepository,
            RealtimeNotificationService realtimeNotificationService,
            OrderSettlementService orderSettlementService,
            EntityManager entityManager
    ) {
        this.orderRepository = orderRepository;
        this.orderRefundRepository = orderRefundRepository;
        this.dishRepository = dishRepository;
        this.tableSessionRepository = tableSessionRepository;
        this.realtimeNotificationService = realtimeNotificationService;
        this.orderSettlementService = orderSettlementService;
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

        order.setAmount(amount);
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
            String statusOpt, String paymentStatusOpt, String keywordOpt,
            LocalDate from, LocalDate to, String sortOpt, String archivedOpt, int page, int size) {
        Pageable pageable = PageRequest.of(
                Math.max(page, 0),
                Math.min(Math.max(size, 1), MAX_PAGE_SIZE),
                buildOrderSort(sortOpt));
        return toPageResponse(orderRepository.findAll(
                buildAdminOrderSpec(statusOpt, paymentStatusOpt, keywordOpt, from, to, parseArchived(archivedOpt)),
                pageable));
    }

    @Transactional(readOnly = true)
    public List<Long> listActionableOrderIdsForAdmin(
            String statusOpt, String paymentStatusOpt, String keywordOpt,
            LocalDate from, LocalDate to, String archivedOpt) {
        Specification<Order> spec = buildAdminOrderSpec(
                statusOpt, paymentStatusOpt, keywordOpt, from, to, parseArchived(archivedOpt))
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

    @Transactional(readOnly = true)
    public void exportOrdersCsv(
            String statusOpt, String paymentStatusOpt, String keywordOpt,
            LocalDate from, LocalDate to, String sortOpt, String archivedOpt, List<Long> ids, OutputStream output)
            throws IOException {
        // 先完成筛选与排序校验，避免写出一半响应后才报错
        Specification<Order> spec = buildAdminOrderSpec(
                statusOpt, paymentStatusOpt, keywordOpt, from, to, parseArchived(archivedOpt));
        if (ids != null && !ids.isEmpty()) {
            spec = spec.and((root, query, cb) -> root.get("id").in(ids));
        }
        Sort sort = buildOrderSort(sortOpt);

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
                root.get("refundedAmount"));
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
        writer.write("订单号,桌号,下单时间,人数,金额(元),支付状态,订单状态,支付方式,顾客姓名,备注,取消原因,操作人,退款金额(元)\n");

        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
                .withZone(ZoneId.systemDefault());
        StringBuilder line = new StringBuilder(128);
        // 逐行读取、逐行写出，避免把全部订单（或整份 CSV）放进内存
        try (var rows = entityManager.createQuery(query).getResultStream()) {
            var iterator = rows.iterator();
            while (iterator.hasNext()) {
                Object[] row = iterator.next();
                line.setLength(0);
                line.append(csv(row[0])).append(',')
                        .append(csv(row[1])).append(',')
                        .append(csv(formatter.format((Instant) row[2]))).append(',')
                        .append(csv(row[3])).append(',')
                        .append(csv(row[4] == null ? null : ((BigDecimal) row[4]).toPlainString())).append(',')
                        .append(csv(paymentStatusLabel((PaymentStatus) row[5]))).append(',')
                        .append(csv(orderStatusLabel((OrderStatus) row[6]))).append(',')
                        .append(csv(row[7])).append(',')
                        .append(csv(row[8])).append(',')
                        .append(csv(row[9])).append(',')
                        .append(csv(row[10])).append(',')
                        .append(csv(row[11])).append(',')
                        .append(csv(row[12] == null ? null : ((BigDecimal) row[12]).toPlainString())).append('\n');
                writer.write(line.toString());
            }
        }
        writer.flush();
    }

    @Transactional(readOnly = true)
    public Map<String, Long> countOrdersByStatus(
            String paymentStatusOpt, String keywordOpt, LocalDate from, LocalDate to, String archivedOpt) {
        Specification<Order> spec = buildAdminOrderSpec(
                null, paymentStatusOpt, keywordOpt, from, to, parseArchived(archivedOpt));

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
    public OrderSummaryResponse summarizeOrders(
            String statusOpt, String paymentStatusOpt, String keywordOpt,
            LocalDate from, LocalDate to, String archivedOpt) {
        Specification<Order> spec = buildAdminOrderSpec(
                statusOpt, paymentStatusOpt, keywordOpt, from, to, parseArchived(archivedOpt));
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
            return Sort.by(Sort.Direction.DESC, "createdAt");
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
        return Sort.by(dir, field);
    }

    private Specification<Order> buildAdminOrderSpec(
            String statusOpt, String paymentStatusOpt, String keywordOpt,
            LocalDate from, LocalDate to, Boolean archived) {
        final OrderStatus status = (statusOpt == null || statusOpt.isBlank()) ? null : parseStatus(statusOpt);
        final PaymentStatus paymentStatus = (paymentStatusOpt == null || paymentStatusOpt.isBlank())
                ? null : parsePaymentStatus(paymentStatusOpt);

        String rawKeyword = keywordOpt == null ? "" : keywordOpt.trim();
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
        Set<OrderStatus> allowed = ADMIN_TRANSITIONS.getOrDefault(order.getStatus(), Set.of());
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
        boolean archived = req.archived() == null || req.archived();
        Specification<Order> spec = buildAdminOrderSpec(
                req.status(), req.paymentStatus(), req.keyword(), req.from(), req.to(), parseArchived("all"))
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
        return entityManager.createQuery(update).executeUpdate();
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
                order.getRemark(),
                order.getStatus().name(),
                order.getCreatedAt(),
                order.getAmount(),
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

