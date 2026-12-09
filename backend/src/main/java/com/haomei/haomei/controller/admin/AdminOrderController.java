package com.haomei.haomei.controller.admin;

import com.haomei.haomei.dto.OrderResponse;
import com.haomei.haomei.dto.OrderStatusUpdateRequest;
import com.haomei.haomei.dto.OrderSummaryResponse;
import com.haomei.haomei.dto.PageResponse;
import com.haomei.haomei.service.OrderService;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/admin/orders")
public class AdminOrderController {

    private final OrderService orderService;

    public AdminOrderController(OrderService orderService) {
        this.orderService = orderService;
    }

    @GetMapping
    public PageResponse<OrderResponse> list(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String paymentStatus,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String sort,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return orderService.listOrdersForAdmin(status, paymentStatus, keyword, from, to, sort, page, size);
    }

    @GetMapping("/actionable-ids")
    public List<Long> actionableIds(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String paymentStatus,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to
    ) {
        return orderService.listActionableOrderIdsForAdmin(status, paymentStatus, keyword, from, to);
    }

    @GetMapping("/status-counts")
    public java.util.Map<String, Long> statusCounts(
            @RequestParam(required = false) String paymentStatus,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to
    ) {
        return orderService.countOrdersByStatus(paymentStatus, keyword, from, to);
    }

    @GetMapping("/summary")
    public OrderSummaryResponse summary(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String paymentStatus,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to
    ) {
        return orderService.summarizeOrders(status, paymentStatus, keyword, from, to);
    }

    @GetMapping("/export")
    public void export(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String paymentStatus,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String sort,
            @RequestParam(required = false) List<Long> ids,
            HttpServletResponse response
    ) throws IOException {
        response.setHeader(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"orders.csv\"");
        response.setContentType("text/csv;charset=UTF-8");
        orderService.exportOrdersCsv(status, paymentStatus, keyword, from, to, sort, ids, response.getOutputStream());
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

    @PatchMapping("/{id}/status")
    public OrderResponse updateStatus(
            @PathVariable Long id,
            @Valid @RequestBody OrderStatusUpdateRequest req,
            java.security.Principal principal
    ) {
        String operator = principal == null ? null : principal.getName();
        return orderService.updateOrderStatus(id, req.status(), req.cancelReason(), operator);
    }
}

