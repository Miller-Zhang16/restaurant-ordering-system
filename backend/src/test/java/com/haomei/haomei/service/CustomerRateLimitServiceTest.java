package com.haomei.haomei.service;

import com.haomei.haomei.exception.RateLimitExceededException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

class CustomerRateLimitServiceTest {

    @Test
    @DisplayName("同一桌台 1 分钟内下单超过 10 次被限流")
    void orderCreateLimitPerToken() {
        CustomerRateLimitService service = new CustomerRateLimitService();

        for (int i = 0; i < 10; i++) {
            service.checkOrderCreate("table-token-a");
        }

        assertThrows(RateLimitExceededException.class,
                () -> service.checkOrderCreate("table-token-a"));
        // 其它桌台不受影响
        assertDoesNotThrow(() -> service.checkOrderCreate("table-token-b"));
    }

    @Test
    @DisplayName("支付操作 1 分钟内超过 20 次被限流")
    void paymentLimitPerToken() {
        CustomerRateLimitService service = new CustomerRateLimitService();

        for (int i = 0; i < 20; i++) {
            service.checkPayment("start", "table-token-c");
        }

        assertThrows(RateLimitExceededException.class,
                () -> service.checkPayment("start", "table-token-c"));
    }
}
