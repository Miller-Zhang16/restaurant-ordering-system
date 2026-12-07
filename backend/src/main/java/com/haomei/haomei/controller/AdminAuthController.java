package com.haomei.haomei.controller;

import com.haomei.haomei.dto.AdminLoginRequest;
import com.haomei.haomei.dto.AdminLoginResponse;
import com.haomei.haomei.security.JwtService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@RestController
@RequestMapping("/api/admin")
public class AdminAuthController {
    private static final int MAX_LOGIN_ATTEMPTS = 5;
    private static final long LOGIN_WINDOW_MS = 60_000;

    private final JwtService jwtService;
    private final String adminUsername;
    private final String adminPasswordEncoded;
    /** 按来源 IP 记录最近失败时间，防止暴力猜密码 */
    private final Map<String, Deque<Long>> loginFailures = new ConcurrentHashMap<>();

    public AdminAuthController(
            JwtService jwtService,
            @Value("${app.admin.username}") String adminUsername,
            @Value("${app.admin.password}") String adminPasswordEncoded
    ) {
        this.jwtService = jwtService;
        this.adminUsername = adminUsername;
        this.adminPasswordEncoded = adminPasswordEncoded;
    }

    @PostMapping("/login")
    public ResponseEntity<?> login(@RequestBody AdminLoginRequest req, HttpServletRequest request) {
        String ip = request.getRemoteAddr();
        long now = System.currentTimeMillis();
        Deque<Long> failures = loginFailures.computeIfAbsent(ip, k -> new ArrayDeque<>());
        synchronized (failures) {
            while (!failures.isEmpty() && now - failures.peekFirst() > LOGIN_WINDOW_MS) {
                failures.pollFirst();
            }
            if (failures.size() >= MAX_LOGIN_ATTEMPTS) {
                return ResponseEntity.status(429).body(Map.of("message", "登录尝试过于频繁，请稍后再试"));
            }
        }

        PasswordEncoder encoder = PasswordEncoderFactories.createDelegatingPasswordEncoder();
        boolean ok = adminUsername.equals(req.username())
                && adminPasswordEncoded != null
                && !adminPasswordEncoded.isBlank()
                && encoder.matches(req.password(), adminPasswordEncoded);
        if (!ok) {
            synchronized (failures) {
                failures.addLast(now);
            }
            return ResponseEntity.status(401).build();
        }

        loginFailures.remove(ip);
        String token = jwtService.createToken(adminUsername);
        return ResponseEntity.ok(new AdminLoginResponse(token));
    }
}

