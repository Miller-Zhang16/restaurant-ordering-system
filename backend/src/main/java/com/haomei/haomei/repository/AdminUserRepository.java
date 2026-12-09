package com.haomei.haomei.repository;

import com.haomei.haomei.entity.AdminRole;
import com.haomei.haomei.entity.AdminUser;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface AdminUserRepository extends JpaRepository<AdminUser, Long> {

    Optional<AdminUser> findByUsername(String username);

    boolean existsByUsername(String username);

    long countByRole(AdminRole role);

    long countByRoleAndEnabledTrue(AdminRole role);
}
