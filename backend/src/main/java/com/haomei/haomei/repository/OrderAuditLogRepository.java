package com.haomei.haomei.repository;

import com.haomei.haomei.entity.OrderAuditLog;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface OrderAuditLogRepository extends JpaRepository<OrderAuditLog, Long> {

    List<OrderAuditLog> findByOrderIdOrderByCreatedAtDescIdDesc(Long orderId);
}
