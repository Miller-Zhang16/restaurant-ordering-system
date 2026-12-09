package com.haomei.haomei.service;

import com.haomei.haomei.entity.Order;
import com.haomei.haomei.entity.OrderStatus;
import com.haomei.haomei.entity.PaymentStatus;
import com.haomei.haomei.repository.DishRepository;
import com.haomei.haomei.repository.OrderRepository;
import com.haomei.haomei.repository.TableSessionRepository;
import com.haomei.haomei.service.websocket.RealtimeNotificationService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class OrderServiceSettleTableTest {

    @Test
    @DisplayName("单笔结算失败不影响其它订单")
    void partialSettlementFailure() {
        OrderRepository orderRepository = mock(OrderRepository.class);
        OrderSettlementService settlementService = mock(OrderSettlementService.class);
        RealtimeNotificationService realtime = mock(RealtimeNotificationService.class);
        OrderService orderService = new OrderService(
                orderRepository,
                mock(com.haomei.haomei.repository.OrderRefundRepository.class),
                mock(com.haomei.haomei.repository.OrderAuditLogRepository.class),
                mock(DishRepository.class),
                mock(TableSessionRepository.class),
                realtime,
                settlementService,
                mock(CustomerService.class),
                mock(CouponService.class),
                mock(OrderInventoryService.class),
                mock(jakarta.persistence.EntityManager.class)
        );

        Order first = order();
        Order second = order();
        when(orderRepository.findByTableNoAndStatusAndPaidFalseAndPaymentStatusInOrderByCreatedAtDesc(
                eq(1), eq(OrderStatus.WAIT_PAY), any())).thenReturn(List.of(first, second));
        when(settlementService.settleOne(any(), eq("WECHAT"), eq(true)))
                .thenReturn(first)
                .thenThrow(new IllegalStateException("订单状态已变化"));

        var result = orderService.settleTable(1, "WECHAT", true);

        assertEquals(1, result.settled().size());
        assertEquals(1, result.failed().size());
        assertEquals("订单状态已变化", result.failed().get(0).message());
        verify(realtime, times(1)).broadcastOrderUpdate(any());
    }

    private static Order order() {
        Order order = new Order();
        order.setTableNo(1);
        order.setDiners(2);
        order.setCustomerName("测试用户");
        order.setRemark("");
        order.setAmount(new BigDecimal("28.00"));
        order.setPaymentMethod("UNPAID");
        order.setPaid(false);
        order.setPaymentStatus(PaymentStatus.UNPAID);
        order.setPaymentExpiresAt(Instant.now().plusSeconds(300));
        order.setStatus(OrderStatus.WAIT_PAY);
        order.setCreatedAt(Instant.now());
        return order;
    }
}
