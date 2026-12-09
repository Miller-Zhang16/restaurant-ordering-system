package com.haomei.haomei.service;

import com.haomei.haomei.dto.OrderAuditLogResponse;
import com.haomei.haomei.dto.PageResponse;
import com.haomei.haomei.entity.OrderAuditLog;
import com.haomei.haomei.repository.OrderAuditLogRepository;
import com.haomei.haomei.repository.OrderRepository;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 订单审计日志：查询、分页与清理，从订单服务中拆分以保持职责单一。
 */
@Service
public class OrderAuditService {

    private static final int MAX_PAGE_SIZE = 100;

    private final OrderAuditLogRepository orderAuditLogRepository;
    private final OrderRepository orderRepository;

    public OrderAuditService(OrderAuditLogRepository orderAuditLogRepository,
                             OrderRepository orderRepository) {
        this.orderAuditLogRepository = orderAuditLogRepository;
        this.orderRepository = orderRepository;
    }

    @Transactional(readOnly = true)
    public List<OrderAuditLogResponse> listAuditLogs(Long orderId) {
        if (!orderRepository.existsById(orderId)) {
            throw new IllegalArgumentException("Order not found: " + orderId);
        }
        return orderAuditLogRepository.findByOrderIdOrderByCreatedAtDescIdDesc(orderId).stream()
                .map(this::toResponse)
                .toList();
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
        var items = result.getContent().stream().map(this::toResponse).toList();
        return new PageResponse<>(items, result.getNumber(), result.getSize(),
                result.getTotalElements(), result.getTotalPages());
    }

    @Transactional
    public int cleanupAuditLogs(LocalDate before) {
        if (before == null) {
            throw new IllegalArgumentException("请选择清理截止日期");
        }
        Instant cutoff = before.atStartOfDay(ZoneId.systemDefault()).toInstant();
        return (int) orderAuditLogRepository.deleteByCreatedAtBefore(cutoff);
    }

    private OrderAuditLogResponse toResponse(OrderAuditLog log) {
        return new OrderAuditLogResponse(
                log.getId(),
                log.getOrderId(),
                log.getAction(),
                auditActionLabel(log.getAction()),
                log.getDetail(),
                log.getOperator(),
                log.getCreatedAt());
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
}
