package com.haomei.haomei.repository;

import com.haomei.haomei.entity.OrderAuditLog;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.time.Instant;
import java.util.List;

public interface OrderAuditLogRepository extends JpaRepository<OrderAuditLog, Long>,
        JpaSpecificationExecutor<OrderAuditLog> {

    List<OrderAuditLog> findByOrderIdOrderByCreatedAtDescIdDesc(Long orderId);

    long deleteByCreatedAtBefore(Instant cutoff);
}
