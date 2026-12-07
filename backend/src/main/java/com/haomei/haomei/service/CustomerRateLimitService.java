package com.haomei.haomei.service;

import com.haomei.haomei.exception.RateLimitExceededException;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 顾客写接口的轻量限流：按桌台 token 计数，避免餐厅共享公网 IP 时互相影响。
 * 单实例内存实现，多实例部署时可替换为 Redis。
 */
@Service
public class CustomerRateLimitService {

    private static final long WINDOW_MS = Duration.ofMinutes(1).toMillis();
    private static final int MAX_BUCKETS = 10_000;

    private final Map<String, Deque<Long>> buckets = new ConcurrentHashMap<>();

    /** 下单：每桌每分钟最多 10 次 */
    public void checkOrderCreate(String tableToken) {
        acquire("create", tableToken, 10);
    }

    /** 支付开始/确认/取消：每桌每分钟最多 20 次 */
    public void checkPayment(String action, String tableToken) {
        acquire("pay:" + action, tableToken, 20);
    }

    /** 合并结账：每桌每分钟最多 10 次 */
    public void checkBillPay(String tableToken) {
        acquire("bill", tableToken, 10);
    }

    private void acquire(String action, String tableToken, int limit) {
        long now = System.currentTimeMillis();
        cleanupIfNeeded(now);

        String key = action + ":" + safeTokenKey(tableToken);
        Deque<Long> timestamps = buckets.computeIfAbsent(key, k -> new ArrayDeque<>());
        synchronized (timestamps) {
            while (!timestamps.isEmpty() && now - timestamps.peekFirst() > WINDOW_MS) {
                timestamps.pollFirst();
            }
            if (timestamps.size() >= limit) {
                throw new RateLimitExceededException("操作过于频繁，请稍后再试");
            }
            timestamps.addLast(now);
        }
    }

    /** 用哈希作为 key，避免超长或随机 token 造成内存膨胀 */
    private String safeTokenKey(String tableToken) {
        if (tableToken == null || tableToken.isBlank()) {
            return "-";
        }
        return Integer.toHexString(tableToken.hashCode());
    }

    private void cleanupIfNeeded(long now) {
        if (buckets.size() <= MAX_BUCKETS) {
            return;
        }
        buckets.entrySet().removeIf(entry -> {
            Deque<Long> timestamps = entry.getValue();
            synchronized (timestamps) {
                return timestamps.isEmpty() || now - timestamps.peekLast() > WINDOW_MS;
            }
        });
    }
}
