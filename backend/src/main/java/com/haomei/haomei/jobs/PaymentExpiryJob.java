package com.haomei.haomei.jobs;

import com.haomei.haomei.entity.Order;
import com.haomei.haomei.entity.OrderStatus;
import com.haomei.haomei.entity.PaymentStatus;
import com.haomei.haomei.repository.OrderRepository;
import com.haomei.haomei.service.OrderService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;

@Component
@EnableScheduling
public class PaymentExpiryJob {

    private static final Logger log = LoggerFactory.getLogger(PaymentExpiryJob.class);

    private final OrderRepository orderRepository;
    private final OrderService orderService;

    public PaymentExpiryJob(OrderRepository orderRepository, OrderService orderService) {
        this.orderRepository = orderRepository;
        this.orderService = orderService;
    }

    @Scheduled(fixedDelay = 10_000)
    public void expireUnpaidOrders() {
        Instant now = Instant.now();
        List<Order> expired = orderRepository.findByStatusAndPaidFalseAndPaymentExpiresAtBeforeAndPaymentStatusNot(
                OrderStatus.WAIT_PAY,
                now,
                PaymentStatus.EXPIRED
        );
        for (Order o : expired) {
            try {
                orderService.cancelPay(o.getId());
            } catch (RuntimeException ex) {
                // 订单可能刚被支付或并发更新，跳过即可
                log.warn("跳过超时订单 {}: {}", o.getId(), ex.getMessage());
            }
        }
    }
}

