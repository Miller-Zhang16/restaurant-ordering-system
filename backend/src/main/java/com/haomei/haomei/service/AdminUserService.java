package com.haomei.haomei.service;

import com.haomei.haomei.dto.AdminUserCreateRequest;
import com.haomei.haomei.dto.AdminUserResponse;
import com.haomei.haomei.dto.AdminUserUpdateRequest;
import com.haomei.haomei.entity.AdminRole;
import com.haomei.haomei.entity.AdminUser;
import com.haomei.haomei.repository.AdminUserRepository;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Locale;

/**
 * 后台账号管理：仅店长可维护账号。
 */
@Service
public class AdminUserService {

    private final AdminUserRepository adminUserRepository;
    private final PasswordEncoder passwordEncoder;

    public AdminUserService(AdminUserRepository adminUserRepository, PasswordEncoder passwordEncoder) {
        this.adminUserRepository = adminUserRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Transactional(readOnly = true)
    public List<AdminUserResponse> list() {
        return adminUserRepository.findAll().stream()
                .sorted((a, b) -> Long.compare(a.getId(), b.getId()))
                .map(this::toResponse)
                .toList();
    }

    @Transactional
    public AdminUserResponse create(AdminUserCreateRequest req) {
        String username = req.username() == null ? "" : req.username().trim();
        if (username.isEmpty()) {
            throw new IllegalArgumentException("用户名不能为空");
        }
        if (adminUserRepository.existsByUsername(username)) {
            throw new IllegalArgumentException("用户名已存在");
        }
        if (req.password() == null || req.password().isBlank()) {
            throw new IllegalArgumentException("密码不能为空");
        }
        AdminUser user = new AdminUser();
        user.setUsername(username);
        user.setPassword(passwordEncoder.encode(req.password().trim()));
        user.setDisplayName(trimToNull(req.displayName()));
        user.setRole(parseRole(req.role(), AdminRole.CASHIER));
        user.setEnabled(req.enabled() == null || req.enabled());
        user.setCreatedAt(Instant.now());
        return toResponse(adminUserRepository.save(user));
    }

    @Transactional
    public AdminUserResponse update(Long id, AdminUserUpdateRequest req, String currentUsername) {
        AdminUser user = adminUserRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("账号不存在: " + id));
        if (req.displayName() != null) {
            user.setDisplayName(trimToNull(req.displayName()));
        }
        if (req.role() != null && !req.role().isBlank()) {
            AdminRole nextRole = parseRole(req.role(), user.getRole());
            if (user.getRole() == AdminRole.ADMIN && nextRole != AdminRole.ADMIN
                    && adminUserRepository.countByRoleAndEnabledTrue(AdminRole.ADMIN) <= 1) {
                throw new IllegalArgumentException("至少保留一个启用的店长账号");
            }
            user.setRole(nextRole);
        }
        if (req.enabled() != null) {
            if (!req.enabled() && user.isEnabled()
                    && user.getRole() == AdminRole.ADMIN
                    && adminUserRepository.countByRoleAndEnabledTrue(AdminRole.ADMIN) <= 1) {
                throw new IllegalArgumentException("至少保留一个启用的店长账号");
            }
            if (!req.enabled() && user.getUsername().equals(currentUsername)) {
                throw new IllegalArgumentException("不能停用当前登录账号");
            }
            user.setEnabled(req.enabled());
        }
        if (req.password() != null && !req.password().isBlank()) {
            user.setPassword(passwordEncoder.encode(req.password().trim()));
        }
        return toResponse(adminUserRepository.save(user));
    }

    @Transactional
    public void delete(Long id, String currentUsername) {
        AdminUser user = adminUserRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("账号不存在: " + id));
        if (user.getUsername().equals(currentUsername)) {
            throw new IllegalArgumentException("不能删除当前登录账号");
        }
        if (user.getRole() == AdminRole.ADMIN && adminUserRepository.countByRole(AdminRole.ADMIN) <= 1) {
            throw new IllegalArgumentException("至少保留一个店长账号");
        }
        adminUserRepository.delete(user);
    }

    private AdminUserResponse toResponse(AdminUser user) {
        return new AdminUserResponse(
                user.getId(),
                user.getUsername(),
                user.getDisplayName(),
                user.getRole().name(),
                user.isEnabled(),
                user.getLastLoginAt(),
                user.getCreatedAt()
        );
    }

    private AdminRole parseRole(String role, AdminRole fallback) {
        if (role == null || role.isBlank()) {
            return fallback;
        }
        try {
            return AdminRole.valueOf(role.trim().toUpperCase(Locale.ROOT));
        } catch (Exception e) {
            throw new IllegalArgumentException("无效的角色: " + role);
        }
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
