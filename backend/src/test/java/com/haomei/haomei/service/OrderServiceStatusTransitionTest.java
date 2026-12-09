package com.haomei.haomei.service;

import com.haomei.haomei.entity.Order;
import com.haomei.haomei.entity.OrderStatus;
import com.haomei.haomei.entity.PaymentStatus;
import com.haomei.haomei.repository.DishRepository;
import com.haomei.haomei.repository.OrderRepository;
import com.haomei.haomei.repository.TableSessionRepository;
import com.haomei.haomei.service.websocket.RealtimeNotificationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class OrderServiceStatusTransitionTest {

    private static final long ORDER_ID = 1L;

    private OrderRepository orderRepository;
    private RealtimeNotificationService realtimeNotificationService;
    private OrderService orderService;

    @BeforeEach
    void setUp() {
        orderRepository = mock(OrderRepository.class);
        DishRepository dishRepository = mock(DishRepository.class);
        TableSessionRepository tableSessionRepository = mock(TableSessionRepository.class);
        realtimeNotificationService = mock(RealtimeNotificationService.class);
        orderService = new OrderService(
                orderRepository,
                mock(com.haomei.haomei.repository.OrderRefundRepository.class),
                mock(com.haomei.haomei.repository.OrderAuditLogRepository.class),
                dishRepository,
                tableSessionRepository,
                realtimeNotificationService,
                mock(OrderSettlementService.class),
                mock(CustomerService.class),
                mock(CouponService.class),
                mock(OrderInventoryService.class),
                mock(jakarta.persistence.EntityManager.class)
        );
    }

    static Stream<Arguments> allowedTransitions() {
        return Stream.of(
                Arguments.of(OrderStatus.WAIT_PAY, OrderStatus.COMPLETED),
                Arguments.of(OrderStatus.WAIT_PAY, OrderStatus.CANCELLED),
                Arguments.of(OrderStatus.PENDING, OrderStatus.COOKING),
                Arguments.of(OrderStatus.PENDING, OrderStatus.COMPLETED),
                Arguments.of(OrderStatus.PENDING, OrderStatus.CANCELLED),
                Arguments.of(OrderStatus.COOKING, OrderStatus.COMPLETED),
                Arguments.of(OrderStatus.COOKING, OrderStatus.CANCELLED)
        );
    }

    static Stream<Arguments> rejectedTransitions() {
        return Stream.of(
                Arguments.of(OrderStatus.WAIT_PAY, OrderStatus.COOKING),
                Arguments.of(OrderStatus.WAIT_PAY, OrderStatus.PENDING),
                Arguments.of(OrderStatus.PENDING, OrderStatus.WAIT_PAY),
                Arguments.of(OrderStatus.COOKING, OrderStatus.WAIT_PAY),
                Arguments.of(OrderStatus.COOKING, OrderStatus.PENDING),
                Arguments.of(OrderStatus.COMPLETED, OrderStatus.WAIT_PAY),
                Arguments.of(OrderStatus.COMPLETED, OrderStatus.COOKING),
                Arguments.of(OrderStatus.COMPLETED, OrderStatus.CANCELLED),
                Arguments.of(OrderStatus.CANCELLED, OrderStatus.WAIT_PAY),
                Arguments.of(OrderStatus.CANCELLED, OrderStatus.COMPLETED)
        );
    }

    @ParameterizedTest(name = "{0} -> {1} 应允许")
    @MethodSource("allowedTransitions")
    @DisplayName("合法的后台状态流转")
    void allowedTransition(OrderStatus from, OrderStatus to) {
        Order order = orderWithStatus(from);
        when(orderRepository.findById(ORDER_ID)).thenReturn(Optional.of(order));
        when(orderRepository.save(any(Order.class))).thenAnswer(invocation -> invocation.getArgument(0));

        var response = orderService.updateOrderStatus(ORDER_ID, to.name());

        assertEquals(to.name(), response.status());
        assertEquals(to, order.getStatus());
        verify(orderRepository).save(order);
        verify(realtimeNotificationService).broadcastOrderUpdate(any());
    }

    @ParameterizedTest(name = "{0} -> {1} 应拒绝")
    @MethodSource("rejectedTransitions")
    @DisplayName("非法的后台状态流转")
    void rejectedTransition(OrderStatus from, OrderStatus to) {
        Order order = orderWithStatus(from);
        when(orderRepository.findById(ORDER_ID)).thenReturn(Optional.of(order));

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> orderService.updateOrderStatus(ORDER_ID, to.name()));

        assertTrue(ex.getMessage().contains("不允许"));
        assertEquals(from, order.getStatus());
        verify(orderRepository, never()).save(any());
        verifyNoInteractions(realtimeNotificationService);
    }

    @Test
    @DisplayName("相同状态重复设置不保存、不推送")
    void sameStatusIsNoop() {
        Order order = orderWithStatus(OrderStatus.PENDING);
        when(orderRepository.findById(ORDER_ID)).thenReturn(Optional.of(order));

        var response = orderService.updateOrderStatus(ORDER_ID, "pending");

        assertEquals(OrderStatus.PENDING.name(), response.status());
        verify(orderRepository, never()).save(any());
        verifyNoInteractions(realtimeNotificationService);
    }

    @Test
    @DisplayName("未知状态值返回参数错误")
    void unknownStatusRejected() {
        when(orderRepository.findById(ORDER_ID))
                .thenReturn(Optional.of(orderWithStatus(OrderStatus.WAIT_PAY)));

        assertThrows(IllegalArgumentException.class,
                () -> orderService.updateOrderStatus(ORDER_ID, "NOT_A_REAL_STATUS"));
        verify(orderRepository, never()).save(any());
    }

    private static Order orderWithStatus(OrderStatus status) {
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
        order.setStatus(status);
        order.setCreatedAt(Instant.now());
        return order;
    }
}
