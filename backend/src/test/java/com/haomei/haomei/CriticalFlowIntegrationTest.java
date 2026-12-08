package com.haomei.haomei;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:sqlite:target/test-integration.db",
        "spring.flyway.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "jwt.secret=integration-test-secret-key-0123456789abcdef",
        "app.admin.username=admin",
        "app.admin.password={noop}test123",
        "app.site.baseUrl=http://localhost:5173",
        "spring.jpa.open-in-view=false"
})
@AutoConfigureMockMvc
class CriticalFlowIntegrationTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    @DisplayName("公共接口忽略无效 token")
    void publicEndpointIgnoresInvalidToken() throws Exception {
        mvc.perform(get("/api/dishes").header("Authorization", "Bearer invalid-token"))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("管理接口拒绝无效 token")
    void adminEndpointRejectsInvalidToken() throws Exception {
        mvc.perform(get("/api/admin/tables").header("Authorization", "Bearer invalid-token"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("管理员登录成功与失败")
    void adminLogin() throws Exception {
        mvc.perform(post("/api/admin/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"admin\",\"password\":\"test123\"}"))
                .andExpect(status().isOk());

        mvc.perform(post("/api/admin/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"admin\",\"password\":\"wrong\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("下单必须提供有效桌台 token")
    void createOrderRequiresValidTableToken() throws Exception {
        mvc.perform(post("/api/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(orderBody("not-a-valid-token")))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("相同幂等键重复下单返回同一订单")
    void idempotentOrderCreation() throws Exception {
        String tableToken = tableToken(1);

        long firstId = createOrder(tableToken, "it-idempotency-1");
        long secondId = createOrder(tableToken, "it-idempotency-1");

        assertEquals(firstId, secondId);
    }

    @Test
    @DisplayName("不能使用其他桌台的 token 支付订单")
    void crossTablePaymentRejected() throws Exception {
        long orderId = createOrder(tableToken(2), "it-cross-table");
        String otherTableToken = tableToken(3);

        mvc.perform(post("/api/orders/" + orderId + "/pay/start")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tableToken\":\"" + otherTableToken + "\",\"paymentMethod\":\"WECHAT\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("非法状态流转返回 400")
    void adminStatusTransitionValidation() throws Exception {
        long orderId = createOrder(tableToken(4), "it-status-flow");
        String token = adminToken();

        mvc.perform(patch("/api/admin/orders/" + orderId + "/status")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"COMPLETED\"}"))
                .andExpect(status().isOk());

        mvc.perform(patch("/api/admin/orders/" + orderId + "/status")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"COOKING\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("同一桌台超频下单返回 429")
    void orderCreateRateLimit() throws Exception {
        String invalidToken = "it-rate-limit-token";
        for (int i = 0; i < 10; i++) {
            mvc.perform(post("/api/orders")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(orderBody(invalidToken)))
                    .andExpect(status().isBadRequest());
        }

        mvc.perform(post("/api/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(orderBody(invalidToken)))
                .andExpect(status().isTooManyRequests());
    }

    @Test
    @DisplayName("重置二维码后旧 token 失效")
    void qrTokenRegeneration() throws Exception {
        String adminToken = adminToken();
        JsonNode table = tables(adminToken).get(5);
        int tableNo = table.get("tableNo").asInt();
        String oldToken = table.get("token").asText();

        String response = mvc.perform(post("/api/admin/tables/" + tableNo + "/regenerate-token")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        String newToken = objectMapper.readTree(response).get("token").asText();

        assertNotEquals(oldToken, newToken);
        mvc.perform(get("/api/tables/resolve").param("token", oldToken))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/tables/resolve").param("token", newToken))
                .andExpect(status().isOk());
    }

    private String adminToken() throws Exception {
        String body = mvc.perform(post("/api/admin/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"admin\",\"password\":\"test123\"}"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        return objectMapper.readTree(body).get("token").asText();
    }

    private JsonNode tables(String token) throws Exception {
        String body = mvc.perform(get("/api/admin/tables").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        return objectMapper.readTree(body);
    }

    private String tableToken(int index) throws Exception {
        return tables(adminToken()).get(index).get("token").asText();
    }

    private long createOrder(String tableToken, String idempotencyKey) throws Exception {
        MockHttpServletRequestBuilder request = post("/api/orders")
                .contentType(MediaType.APPLICATION_JSON)
                .content(orderBody(tableToken));
        if (idempotencyKey != null) {
            request.header("Idempotency-Key", idempotencyKey);
        }
        String body = mvc.perform(request)
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        JsonNode node = objectMapper.readTree(body);
        assertTrue(node.get("id").asLong() > 0);
        return node.get("id").asLong();
    }

    private String orderBody(String tableToken) throws Exception {
        long dishId = objectMapper.readTree(
                        mvc.perform(get("/api/dishes")).andReturn().getResponse()
                                .getContentAsString(StandardCharsets.UTF_8))
                .get(0).get("id").asLong();
        return objectMapper.writeValueAsString(Map.of(
                "tableToken", tableToken,
                "diners", 2,
                "items", List.of(Map.of("dishId", dishId, "portion", "SMALL", "quantity", 1))
        ));
    }
}
