package com.haomei.haomei.repository;

import com.haomei.haomei.entity.OrderRefund;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface OrderRefundRepository extends JpaRepository<OrderRefund, Long> {

    List<OrderRefund> findByOrderIdOrderByCreatedAtDesc(Long orderId);
}
