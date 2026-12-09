package com.haomei.haomei.controller.admin;

import com.haomei.haomei.dto.AdminLoginLogResponse;
import com.haomei.haomei.dto.AdminUserCreateRequest;
import com.haomei.haomei.dto.AdminUserResponse;
import com.haomei.haomei.dto.AdminUserUpdateRequest;
import com.haomei.haomei.repository.AdminLoginLogRepository;
import com.haomei.haomei.service.AdminUserService;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.security.Principal;
import java.util.List;

/**
 * 后台账号管理，仅店长（ROLE_ADMIN）可访问。
 */
@RestController
@RequestMapping("/api/admin")
@PreAuthorize("hasAuthority('ROLE_ADMIN')")
public class AdminUserController {

    private final AdminUserService adminUserService;
    private final AdminLoginLogRepository adminLoginLogRepository;

    public AdminUserController(
            AdminUserService adminUserService,
            AdminLoginLogRepository adminLoginLogRepository
    ) {
        this.adminUserService = adminUserService;
        this.adminLoginLogRepository = adminLoginLogRepository;
    }

    @GetMapping("/users")
    public List<AdminUserResponse> list() {
        return adminUserService.list();
    }

    @PostMapping("/users")
    public AdminUserResponse create(@Valid @RequestBody AdminUserCreateRequest req) {
        return adminUserService.create(req);
    }

    @PatchMapping("/users/{id}")
    public AdminUserResponse update(
            @PathVariable Long id,
            @RequestBody AdminUserUpdateRequest req,
            Principal principal
    ) {
        return adminUserService.update(id, req, principal == null ? null : principal.getName());
    }

    @DeleteMapping("/users/{id}")
    public void delete(@PathVariable Long id, Principal principal) {
        adminUserService.delete(id, principal == null ? null : principal.getName());
    }

    @GetMapping("/login-logs")
    public List<AdminLoginLogResponse> loginLogs() {
        return adminLoginLogRepository.findTop50ByOrderByCreatedAtDesc().stream()
                .map(log -> new AdminLoginLogResponse(
                        log.getId(),
                        log.getUsername(),
                        log.isSuccess(),
                        log.getIp(),
                        log.getMessage(),
                        log.getCreatedAt()))
                .toList();
    }
}
