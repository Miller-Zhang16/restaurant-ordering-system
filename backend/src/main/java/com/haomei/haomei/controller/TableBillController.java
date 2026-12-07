package com.haomei.haomei.controller;

import com.haomei.haomei.dto.TableBillPayRequest;
import com.haomei.haomei.dto.TableBillPayResponse;
import com.haomei.haomei.dto.TableBillSummaryResponse;
import com.haomei.haomei.repository.TableSessionRepository;
import com.haomei.haomei.service.CustomerRateLimitService;
import com.haomei.haomei.service.OrderService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;

@RestController
@RequestMapping("/api/tables")
public class TableBillController {

    private final TableSessionRepository tableSessionRepository;
    private final OrderService orderService;
    private final CustomerRateLimitService rateLimitService;

    public TableBillController(
            TableSessionRepository tableSessionRepository,
            OrderService orderService,
            CustomerRateLimitService rateLimitService
    ) {
        this.tableSessionRepository = tableSessionRepository;
        this.orderService = orderService;
        this.rateLimitService = rateLimitService;
    }

    @GetMapping("/bill")
    public TableBillSummaryResponse bill(@RequestParam String tableToken) {
        Integer tableNo = tableSessionRepository.findByToken(tableToken)
                .orElseThrow(() -> new IllegalArgumentException("无效二维码/桌台token"))
                .getTableNo();

        var orders = orderService.listUnpaidWaitPayOrdersForTable(tableNo).stream()
                .map(orderService::toResponseForController)
                .toList();

        BigDecimal total = orders.stream()
                .map(o -> o.amount() == null ? BigDecimal.ZERO : o.amount())
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        return new TableBillSummaryResponse(tableNo, total, orders.size(), orders);
    }

    @PostMapping("/bill/pay")
    public TableBillPayResponse pay(@Valid @RequestBody TableBillPayRequest req) {
        rateLimitService.checkBillPay(req.tableToken());
        Integer tableNo = tableSessionRepository.findByToken(req.tableToken())
                .orElseThrow(() -> new IllegalArgumentException("无效二维码/桌台token"))
                .getTableNo();

        var result = orderService.settleTable(tableNo, req.paymentMethod(), req.success());
        BigDecimal total = result.settled().stream()
                .map(o -> o.amount() == null ? BigDecimal.ZERO : o.amount())
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return new TableBillPayResponse(
                tableNo,
                total,
                result.settled().size(),
                result.failed().size(),
                result.settled(),
                result.failed()
        );
    }
}

