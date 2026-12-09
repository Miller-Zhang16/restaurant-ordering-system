package com.haomei.haomei.jobs;

import com.haomei.haomei.service.OrderService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 支付超时任务：把超时未支付订单自动取消并回补库存。
 */
@Component
@EnableScheduling
public class PaymentExpiryJob {

    private static final Logger log = LoggerFactory.getLogger(PaymentExpiryJob.class);

    private final OrderService orderService;

    public PaymentExpiryJob(OrderService orderService) {
        this.orderService = orderService;
    }

    @Scheduled(fixedDelay = 10_000)
    public void expireUnpaidOrders() {
        try {
            int cancelled = orderService.cancelExpiredOrders();
            if (cancelled > 0) {
                log.info("自动取消超时未支付订单 {} 笔", cancelled);
            }
        } catch (RuntimeException ex) {
            log.warn("处理支付超时订单失败：{}", ex.getMessage());
        }
    }
}

