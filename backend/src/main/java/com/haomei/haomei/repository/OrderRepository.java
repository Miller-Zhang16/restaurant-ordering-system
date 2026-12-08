package com.haomei.haomei.repository;

import com.haomei.haomei.entity.Order;
import com.haomei.haomei.entity.OrderStatus;
import com.haomei.haomei.entity.PaymentStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface OrderRepository extends JpaRepository<Order, Long>, JpaSpecificationExecutor<Order> {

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

    @Query("select coalesce(sum(o.amount), 0) from Order o "
            + "where o.paid = true and o.createdAt >= :start and o.createdAt < :end")
    BigDecimal sumPaidAmountBetween(@Param("start") Instant start, @Param("end") Instant end);

    long countByPaidTrueAndCreatedAtGreaterThanEqualAndCreatedAtLessThan(Instant start, Instant end);

    long countByCreatedAtGreaterThanEqualAndCreatedAtLessThan(Instant start, Instant end);

    List<Order> findByCreatedAtGreaterThanEqualAndCreatedAtLessThan(Instant start, Instant end);

    Page<Order> findByTableNoOrderByCreatedAtDesc(Integer tableNo, Pageable pageable);

    Page<Order> findByTableNoAndStatusOrderByCreatedAtDesc(Integer tableNo, OrderStatus status, Pageable pageable);

    Page<Order> findByTableNoAndStatusInOrderByCreatedAtDesc(
            Integer tableNo, Collection<OrderStatus> statuses, Pageable pageable);
}

