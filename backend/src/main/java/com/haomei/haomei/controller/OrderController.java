package com.haomei.haomei.controller;

import com.haomei.haomei.dto.OrderCreateRequest;
import com.haomei.haomei.dto.OrderPayConfirmRequest;
import com.haomei.haomei.dto.OrderPayStartRequest;
import com.haomei.haomei.dto.OrderResponse;
import com.haomei.haomei.service.CustomerRateLimitService;
import com.haomei.haomei.service.OrderService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api")
public class OrderController {

    private final OrderService orderService;
    private final CustomerRateLimitService rateLimitService;

    public OrderController(OrderService orderService, CustomerRateLimitService rateLimitService) {
        this.orderService = orderService;
        this.rateLimitService = rateLimitService;
    }

    @PostMapping("/orders")
    public OrderResponse create(
            @Valid @RequestBody OrderCreateRequest req,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey
    ) {
        rateLimitService.checkOrderCreate(req.tableToken());
        return orderService.createOrder(req, idempotencyKey);
    }

    @PostMapping("/orders/{id}/pay/start")
    public OrderResponse startPay(@PathVariable Long id, @Valid @RequestBody OrderPayStartRequest req) {
        rateLimitService.checkPayment("start", req.tableToken());
        Integer tableNo = orderService.resolveTableNo(req.tableToken());
        return orderService.startPay(id, req.paymentMethod(), tableNo);
    }

    @PostMapping("/orders/{id}/pay/confirm")
    public OrderResponse confirmPay(@PathVariable Long id, @Valid @RequestBody OrderPayConfirmRequest req) {
        rateLimitService.checkPayment("confirm", req.tableToken());
        Integer tableNo = orderService.resolveTableNo(req.tableToken());
        return orderService.confirmPay(id, req.paymentAttemptId(), req.success(), tableNo);
    }

    @PostMapping("/orders/{id}/pay/cancel")
    public OrderResponse cancelPay(@PathVariable Long id, @RequestParam String tableToken) {
        rateLimitService.checkPayment("cancel", tableToken);
        Integer tableNo = orderService.resolveTableNo(tableToken);
        return orderService.cancelPay(id, tableNo);
    }

    @GetMapping("/orders")
    public List<OrderResponse> list(
            @RequestParam String tableToken,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "false") boolean activeOnly
    ) {
        Integer tableNo = orderService.resolveTableNo(tableToken);
        return orderService.listOrdersForTable(tableNo, status, activeOnly);
    }
}

