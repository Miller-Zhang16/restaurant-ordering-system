package com.haomei.haomei.repository;

import com.haomei.haomei.entity.AdminLoginLog;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface AdminLoginLogRepository extends JpaRepository<AdminLoginLog, Long> {

    List<AdminLoginLog> findTop50ByOrderByCreatedAtDesc();
}
