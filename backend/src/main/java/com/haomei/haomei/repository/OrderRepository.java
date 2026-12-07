package com.haomei.haomei.repository;

import com.haomei.haomei.entity.Order;
import com.haomei.haomei.entity.OrderStatus;
import com.haomei.haomei.entity.PaymentStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface OrderRepository extends JpaRepository<Order, Long> {

    Optional<Order> findByIdempotencyKey(String idempotencyKey);

    long countByTableNoAndStatusIn(Integer tableNo, Collection<OrderStatus> statuses);

    @EntityGraph(attributePaths = "items")
    List<Order> findByTableNoOrderByCreatedAtDesc(Integer tableNo);

    @EntityGraph(attributePaths = "items")
    List<Order> findByTableNoAndStatusOrderByCreatedAtDesc(Integer tableNo, OrderStatus status);

    @EntityGraph(attributePaths = "items")
    List<Order> findByTableNoAndStatusInOrderByCreatedAtDesc(Integer tableNo, Collection<OrderStatus> statuses);

    @EntityGraph(attributePaths = "items")
    List<Order> findByTableNoAndStatusAndPaidFalseAndPaymentStatusInOrderByCreatedAtDesc(
            Integer tableNo, OrderStatus status, Collection<PaymentStatus> paymentStatuses);

    List<Order> findByStatusAndPaidFalseAndPaymentExpiresAtBeforeAndPaymentStatusNot(
            OrderStatus status, Instant expiresAt, PaymentStatus paymentStatus);

    Page<Order> findAllByOrderByCreatedAtDesc(Pageable pageable);

    Page<Order> findByStatusOrderByCreatedAtDesc(OrderStatus status, Pageable pageable);

    Page<Order> findByTableNoOrderByCreatedAtDesc(Integer tableNo, Pageable pageable);

    Page<Order> findByTableNoAndStatusOrderByCreatedAtDesc(Integer tableNo, OrderStatus status, Pageable pageable);

    Page<Order> findByTableNoAndStatusInOrderByCreatedAtDesc(
            Integer tableNo, Collection<OrderStatus> statuses, Pageable pageable);
}

