package com.haomei.haomei.controller.admin;

import com.haomei.haomei.dto.AdminOrderFilters;
import com.haomei.haomei.dto.OrderArchiveRequest;
import com.haomei.haomei.dto.OrderAuditLogResponse;
import com.haomei.haomei.dto.OrderReconciliationResponse;
import com.haomei.haomei.dto.OrderRefundCreateRequest;
import com.haomei.haomei.dto.OrderRefundResponse;
import com.haomei.haomei.dto.OrderReportResponse;
import com.haomei.haomei.dto.OrderResponse;
import com.haomei.haomei.dto.OrderStatusUpdateRequest;
import com.haomei.haomei.dto.OrderSummaryResponse;
import com.haomei.haomei.dto.OrderTagsBatchRequest;
import com.haomei.haomei.dto.OrderTagsUpdateRequest;
import com.haomei.haomei.dto.PageResponse;
import com.haomei.haomei.dto.TableTransferRequest;
import com.haomei.haomei.service.OrderService;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.math.BigDecimal;
import java.security.Principal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/admin/orders")
public class AdminOrderController {

    private final OrderService orderService;
    private final com.haomei.haomei.service.OrderAuditService orderAuditService;

    public AdminOrderController(OrderService orderService,
                                com.haomei.haomei.service.OrderAuditService orderAuditService) {
        this.orderService = orderService;
        this.orderAuditService = orderAuditService;
    }

    @GetMapping
    public PageResponse<OrderResponse> list(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String paymentStatus,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String sort,
            @RequestParam(required = false) String archived,
            @RequestParam(required = false) String paymentMethod,
            @RequestParam(required = false) BigDecimal minAmount,
            @RequestParam(required = false) BigDecimal maxAmount,
            @RequestParam(required = false) Integer minDiners,
            @RequestParam(required = false) Integer maxDiners,
            @RequestParam(required = false) String tag,
            @RequestParam(required = false) Boolean urgent,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return orderService.listOrdersForAdmin(
                filters(status, paymentStatus, keyword, from, to, archived,
                        paymentMethod, minAmount, maxAmount, minDiners, maxDiners, tag, urgent),
                sort, page, size);
    }

    @GetMapping("/kds")
    public List<OrderResponse> kds() {
        return orderService.listKdsOrders();
    }

    @PostMapping("/table-transfer")
    public Map<String, Integer> transferTable(@Valid @RequestBody TableTransferRequest req) {
        return Map.of("updated", orderService.transferTable(req));
    }

    @GetMapping("/audit-logs")
    public PageResponse<OrderAuditLogResponse> auditLogs(
            @RequestParam(required = false) Long orderId,
            @RequestParam(required = false) String action,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return orderAuditService.pageAuditLogs(orderId, action, page, size);
    }

    @DeleteMapping("/audit-logs")
    @PreAuthorize("hasAuthority('ROLE_ADMIN')")
    public Map<String, Integer> cleanupAuditLogs(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate before
    ) {
        return Map.of("deleted", orderAuditService.cleanupAuditLogs(before));
    }

    @GetMapping("/actionable-ids")
    public List<Long> actionableIds(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String paymentStatus,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String archived,
            @RequestParam(required = false) String paymentMethod,
            @RequestParam(required = false) BigDecimal minAmount,
            @RequestParam(required = false) BigDecimal maxAmount,
            @RequestParam(required = false) Integer minDiners,
            @RequestParam(required = false) Integer maxDiners,
            @RequestParam(required = false) String tag,
            @RequestParam(required = false) Boolean urgent
    ) {
        return orderService.listActionableOrderIdsForAdmin(
                filters(status, paymentStatus, keyword, from, to, archived,
                        paymentMethod, minAmount, maxAmount, minDiners, maxDiners, tag, urgent));
    }

    @GetMapping("/status-counts")
    public Map<String, Long> statusCounts(
            @RequestParam(required = false) String paymentStatus,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String archived,
            @RequestParam(required = false) String paymentMethod,
            @RequestParam(required = false) BigDecimal minAmount,
            @RequestParam(required = false) BigDecimal maxAmount,
            @RequestParam(required = false) Integer minDiners,
            @RequestParam(required = false) Integer maxDiners,
            @RequestParam(required = false) String tag,
            @RequestParam(required = false) Boolean urgent
    ) {
        // 计数不按状态收窄，否则切换标签后其它状态的数量会变成 0
        return orderService.countOrdersByStatus(
                filters(null, paymentStatus, keyword, from, to, archived,
                        paymentMethod, minAmount, maxAmount, minDiners, maxDiners, tag, urgent));
    }

    @GetMapping("/summary")
    public OrderSummaryResponse summary(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String paymentStatus,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String archived,
            @RequestParam(required = false) String paymentMethod,
            @RequestParam(required = false) BigDecimal minAmount,
            @RequestParam(required = false) BigDecimal maxAmount,
            @RequestParam(required = false) Integer minDiners,
            @RequestParam(required = false) Integer maxDiners,
            @RequestParam(required = false) String tag,
            @RequestParam(required = false) Boolean urgent
    ) {
        return orderService.summarizeOrders(
                filters(status, paymentStatus, keyword, from, to, archived,
                        paymentMethod, minAmount, maxAmount, minDiners, maxDiners, tag, urgent));
    }

    @GetMapping("/export")
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_CASHIER')")
    public void export(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String paymentStatus,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String sort,
            @RequestParam(required = false) String archived,
            @RequestParam(required = false) String paymentMethod,
            @RequestParam(required = false) BigDecimal minAmount,
            @RequestParam(required = false) BigDecimal maxAmount,
            @RequestParam(required = false) Integer minDiners,
            @RequestParam(required = false) Integer maxDiners,
            @RequestParam(required = false) String tag,
            @RequestParam(required = false) Boolean urgent,
            @RequestParam(required = false) List<Long> ids,
            @RequestParam(required = false) List<String> fields,
            HttpServletResponse response
    ) throws IOException {
        response.setHeader(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"orders.csv\"");
        response.setContentType("text/csv;charset=UTF-8");
        orderService.exportOrdersCsv(
                filters(status, paymentStatus, keyword, from, to, archived,
                        paymentMethod, minAmount, maxAmount, minDiners, maxDiners, tag, urgent),
                sort, ids, fields, response.getOutputStream());
    }

    @GetMapping("/report")
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_CASHIER')")
    public OrderReportResponse report(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String paymentStatus,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String archived,
            @RequestParam(required = false) String paymentMethod,
            @RequestParam(required = false) BigDecimal minAmount,
            @RequestParam(required = false) BigDecimal maxAmount,
            @RequestParam(required = false) Integer minDiners,
            @RequestParam(required = false) Integer maxDiners,
            @RequestParam(required = false) String tag,
            @RequestParam(required = false) Boolean urgent
    ) {
        return orderService.getReport(
                filters(status, paymentStatus, keyword, from, to, archived,
                        paymentMethod, minAmount, maxAmount, minDiners, maxDiners, tag, urgent));
    }

    @GetMapping("/reconciliation")
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_CASHIER')")
    public OrderReconciliationResponse reconciliation(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String paymentStatus,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String archived,
            @RequestParam(required = false) String paymentMethod,
            @RequestParam(required = false) BigDecimal minAmount,
            @RequestParam(required = false) BigDecimal maxAmount,
            @RequestParam(required = false) Integer minDiners,
            @RequestParam(required = false) Integer maxDiners,
            @RequestParam(required = false) String tag,
            @RequestParam(required = false) Boolean urgent
    ) {
        return orderService.getReconciliation(
                filters(status, paymentStatus, keyword, from, to, archived,
                        paymentMethod, minAmount, maxAmount, minDiners, maxDiners, tag, urgent));
    }

    @GetMapping("/tags")
    public List<String> tags() {
        return orderService.listTags();
    }

    @GetMapping("/customer-profile")
    public com.haomei.haomei.dto.CustomerProfileResponse customerProfile(@RequestParam String name) {
        return orderService.getCustomerProfile(name);
    }

    @GetMapping("/{id}/audit")
    public List<com.haomei.haomei.dto.OrderAuditLogResponse> auditLogs(@PathVariable Long id) {
        return orderAuditService.listAuditLogs(id);
    }

    @GetMapping("/table/{tableNo}")
    public PageResponse<OrderResponse> listByTable(
            @PathVariable Integer tableNo,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "false") boolean activeOnly,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return orderService.listOrdersByTableNo(tableNo, status, activeOnly, page, size);
    }

    @GetMapping("/{id}/receipt")
    public OrderResponse receipt(@PathVariable Long id) {
        return orderService.getReceiptForAdmin(id);
    }

    /** 预结单：返回当前账单金额与明细，用于前台打印核对 */
    @GetMapping("/{id}/prebill")
    public OrderResponse prebill(@PathVariable Long id) {
        return orderService.getReceiptForAdmin(id);
    }

    @PostMapping("/{id}/split")
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_CASHIER')")
    public OrderResponse split(
            @PathVariable Long id,
            @Valid @RequestBody com.haomei.haomei.dto.OrderSplitRequest req,
            Principal principal
    ) {
        String operator = principal == null ? null : principal.getName();
        return orderService.splitOrder(id, req, operator);
    }

    @PatchMapping("/{id}/status")
    public OrderResponse updateStatus(
            @PathVariable Long id,
            @Valid @RequestBody OrderStatusUpdateRequest req,
            Principal principal
    ) {
        String operator = principal == null ? null : principal.getName();
        return orderService.updateOrderStatus(id, req.status(), req.cancelReason(), operator);
    }

    @PatchMapping("/{id}/tags")
    public OrderResponse updateTags(
            @PathVariable Long id,
            @Valid @RequestBody OrderTagsUpdateRequest req,
            Principal principal
    ) {
        String operator = principal == null ? null : principal.getName();
        return orderService.updateTags(id, req, operator);
    }

    @PostMapping("/tags/batch")
    public Map<String, Integer> batchTags(
            @Valid @RequestBody OrderTagsBatchRequest req,
            Principal principal
    ) {
        String operator = principal == null ? null : principal.getName();
        return Map.of("updated", orderService.batchUpdateTags(req, operator));
    }

    @GetMapping("/{id}/refunds")
    public List<OrderRefundResponse> listRefunds(@PathVariable Long id) {
        return orderService.listRefunds(id);
    }

    @PostMapping("/{id}/refunds")
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_CASHIER')")
    public OrderRefundResponse createRefund(
            @PathVariable Long id,
            @Valid @RequestBody OrderRefundCreateRequest req,
            Principal principal
    ) {
        String operator = principal == null ? null : principal.getName();
        return orderService.createRefund(id, req, operator);
    }

    @PostMapping("/archive")
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_CASHIER')")
    public Map<String, Integer> archive(@RequestBody OrderArchiveRequest req, Principal principal) {
        String operator = principal == null ? null : principal.getName();
        return Map.of("updated", orderService.updateArchive(req, operator));
    }

    private AdminOrderFilters filters(
            String status, String paymentStatus, String keyword, LocalDate from, LocalDate to, String archived,
            String paymentMethod, BigDecimal minAmount, BigDecimal maxAmount,
            Integer minDiners, Integer maxDiners, String tag, Boolean urgent) {
        return new AdminOrderFilters(status, paymentStatus, keyword, from, to, archived,
                paymentMethod, minAmount, maxAmount, minDiners, maxDiners, tag, urgent);
    }
}
