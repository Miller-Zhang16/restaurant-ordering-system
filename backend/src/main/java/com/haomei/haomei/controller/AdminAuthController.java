package com.haomei.haomei.controller;

import com.haomei.haomei.dto.AdminLoginRequest;
import com.haomei.haomei.dto.AdminLoginResponse;
import com.haomei.haomei.entity.AdminLoginLog;
import com.haomei.haomei.entity.AdminUser;
import com.haomei.haomei.repository.AdminLoginLogRepository;
import com.haomei.haomei.repository.AdminUserRepository;
import com.haomei.haomei.security.JwtService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@RestController
@RequestMapping("/api/admin")
public class AdminAuthController {
    private static final int MAX_LOGIN_ATTEMPTS = 5;
    private static final long LOGIN_WINDOW_MS = 60_000;
    private static final int LOCK_THRESHOLD = 5;
    private static final Duration LOCK_DURATION = Duration.ofMinutes(15);

    private final JwtService jwtService;
    private final AdminUserRepository adminUserRepository;
    private final AdminLoginLogRepository adminLoginLogRepository;
    private final PasswordEncoder passwordEncoder;
    /** 按来源 IP 记录最近失败时间，防止暴力猜密码 */
    private final Map<String, Deque<Long>> loginFailures = new ConcurrentHashMap<>();

    public AdminAuthController(
            JwtService jwtService,
            AdminUserRepository adminUserRepository,
            AdminLoginLogRepository adminLoginLogRepository,
            PasswordEncoder passwordEncoder
    ) {
        this.jwtService = jwtService;
        this.adminUserRepository = adminUserRepository;
        this.adminLoginLogRepository = adminLoginLogRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @PostMapping("/login")
    public ResponseEntity<?> login(@RequestBody AdminLoginRequest req, HttpServletRequest request) {
        String ip = request.getRemoteAddr();
        long nowMillis = System.currentTimeMillis();
        Deque<Long> failures = loginFailures.computeIfAbsent(ip, k -> new ArrayDeque<>());
        synchronized (failures) {
            while (!failures.isEmpty() && nowMillis - failures.peekFirst() > LOGIN_WINDOW_MS) {
                failures.pollFirst();
            }
            if (failures.size() >= MAX_LOGIN_ATTEMPTS) {
                return ResponseEntity.status(429).body(Map.of("message", "登录尝试过于频繁，请稍后再试"));
            }
        }

        String username = req.username() == null ? "" : req.username().trim();
        String password = req.password() == null ? "" : req.password();
        if (username.isEmpty() || password.isEmpty()) {
            recordLogin(username, false, ip, "用户名或密码为空");
            return ResponseEntity.status(401).body(Map.of("message", "用户名或密码错误"));
        }

        var found = adminUserRepository.findByUsername(username);
        if (found.isEmpty()) {
            recordLogin(username, false, ip, "用户不存在");
            markFailure(failures, nowMillis);
            return ResponseEntity.status(401).body(Map.of("message", "用户名或密码错误"));
        }

        AdminUser user = found.get();
        if (!user.isEnabled()) {
            recordLogin(username, false, ip, "账号已停用");
            return ResponseEntity.status(403).body(Map.of("message", "账号已停用，请联系店长"));
        }
        if (user.getLockedUntil() != null && Instant.now().isBefore(user.getLockedUntil())) {
            recordLogin(username, false, ip, "账号锁定中");
            return ResponseEntity.status(423).body(Map.of("message", "账号已锁定，请稍后再试"));
        }

        if (!passwordEncoder.matches(password, user.getPassword())) {
            int attempts = user.getFailedAttempts() + 1;
            user.setFailedAttempts(attempts);
            if (attempts >= LOCK_THRESHOLD) {
                user.setLockedUntil(Instant.now().plus(LOCK_DURATION));
                user.setFailedAttempts(0);
            }
            adminUserRepository.save(user);
            recordLogin(username, false, ip, "密码错误");
            markFailure(failures, nowMillis);
            return ResponseEntity.status(401).body(Map.of("message", "用户名或密码错误"));
        }

        loginFailures.remove(ip);
        user.setFailedAttempts(0);
        user.setLockedUntil(null);
        user.setLastLoginAt(Instant.now());
        adminUserRepository.save(user);
        recordLogin(username, true, ip, "登录成功");

        String token = jwtService.createToken(user.getUsername(), user.getRole().name(), user.getDisplayName());
        return ResponseEntity.ok(new AdminLoginResponse(
                token, user.getUsername(), user.getDisplayName(), user.getRole().name()));
    }

    private void markFailure(Deque<Long> failures, long nowMillis) {
        synchronized (failures) {
            failures.addLast(nowMillis);
        }
    }

    private void recordLogin(String username, boolean success, String ip, String message) {
        AdminLoginLog log = new AdminLoginLog();
        log.setUsername(username);
        log.setSuccess(success);
        log.setIp(ip);
        log.setMessage(message);
        log.setCreatedAt(Instant.now());
        adminLoginLogRepository.save(log);
    }
}
