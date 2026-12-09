package com.haomei.haomei.service;

import com.haomei.haomei.entity.Order;
import com.haomei.haomei.entity.OrderStatus;
import com.haomei.haomei.entity.PaymentStatus;
import com.haomei.haomei.repository.OrderRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

@Service
public class OrderSettlementService {

    private final OrderRepository orderRepository;
    private final CustomerService customerService;
    private final CouponService couponService;

    public OrderSettlementService(OrderRepository orderRepository, CustomerService customerService,
                                  CouponService couponService) {
        this.orderRepository = orderRepository;
        this.customerService = customerService;
        this.couponService = couponService;
    }

    /**
     * 单笔结算使用独立事务：某笔订单并发冲突/状态变化只影响该笔，不影响其它订单。
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Order settleOne(Long id, String paymentMethod, boolean success) {
        Order order = orderRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Order not found: " + id));
        if (order.isPaid()) {
            throw new IllegalStateException("订单已支付");
        }
        if (order.getStatus() != OrderStatus.WAIT_PAY) {
            throw new IllegalStateException("订单状态已变化：" + order.getStatus());
        }
        if (order.getPaymentStatus() != PaymentStatus.UNPAID
                && order.getPaymentStatus() != PaymentStatus.FAILED) {
            throw new IllegalStateException("订单正在支付中，已跳过");
        }

        if (success) {
            order.setPaymentStatus(PaymentStatus.PAID);
            order.setPaid(true);
            order.setPaidAt(Instant.now());
            order.setStatus(OrderStatus.PENDING);
        } else {
            order.setPaymentStatus(PaymentStatus.FAILED);
            order.setPaid(false);
        }
        order.setPaymentMethod(paymentMethod);
        order.setPaymentAttemptId(null);
        order.setPaymentStartedAt(null);
        Order saved = orderRepository.save(order);
        if (success) {
            customerService.deductPoints(saved.getCustomerPhone(), saved.getPointsUsed());
            couponService.consume(saved.getCouponCode());
            customerService.accumulateOnPaid(saved);
        }
        // 事务提交后实体会变为游离态，先初始化明细，供外层组装响应使用
        saved.getItems().size();
        return saved;
    }
}
