package com.haomei.haomei;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.haomei.haomei.entity.Order;
import com.haomei.haomei.entity.Customer;
import com.haomei.haomei.entity.Dish;
import com.haomei.haomei.entity.OrderStatus;
import com.haomei.haomei.jobs.PaymentExpiryJob;
import com.haomei.haomei.repository.OrderRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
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

    @Autowired
    private OrderRepository orderRepository;

    @Autowired
    private com.haomei.haomei.repository.OrderRefundRepository orderRefundRepository;

    @Autowired
    private com.haomei.haomei.repository.OrderAuditLogRepository orderAuditLogRepository;

    @Autowired
    private com.haomei.haomei.repository.CustomerRepository customerRepository;

    @Autowired
    private PaymentExpiryJob paymentExpiryJob;

    @Autowired
    private com.haomei.haomei.repository.DishRepository dishRepository;

    @Autowired
    private com.haomei.haomei.repository.QueueTicketRepository queueTicketRepository;

    @BeforeEach
    void cleanOrders() {
        // 每个用例从空订单表开始，避免用例间互相影响（例如精确订单数断言）
        // 先清退款、审计与会员记录：SQLite 删除订单后可能复用主键，残留记录会串到新订单上
        orderAuditLogRepository.deleteAll();
        orderRefundRepository.deleteAll();
        customerRepository.deleteAll();
        orderRepository.deleteAll();
        queueTicketRepository.deleteAll();
        // 重置菜品库存与可售状态，避免库存用例影响后续用例
        for (Dish dish : dishRepository.findAll()) {
            if (dish.getStock() != null || !dish.isAvailable()) {
                dish.setStock(null);
                dish.setAvailable(true);
                dishRepository.save(dish);
            }
        }
    }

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

    @Test
    @DisplayName("支付完整链路：开始支付并确认成功")
    void paymentSuccessFlow() throws Exception {
        String tableToken = tableToken(6);
        long orderId = createOrder(tableToken, "it-pay-success");

        String attemptId = startPay(orderId, tableToken).get("paymentAttemptId").asText();
        JsonNode confirmed = confirmPay(orderId, tableToken, attemptId, true);

        assertTrue(confirmed.get("paid").asBoolean());
        assertEquals("PENDING", confirmed.get("status").asText());
        assertEquals("PAID", confirmed.get("paymentStatus").asText());
    }

    @Test
    @DisplayName("支付失败后订单保持待支付")
    void paymentFailureFlow() throws Exception {
        String tableToken = tableToken(7);
        long orderId = createOrder(tableToken, "it-pay-failure");

        String attemptId = startPay(orderId, tableToken).get("paymentAttemptId").asText();
        JsonNode confirmed = confirmPay(orderId, tableToken, attemptId, false);

        assertEquals(false, confirmed.get("paid").asBoolean());
        assertEquals("WAIT_PAY", confirmed.get("status").asText());
        assertEquals("FAILED", confirmed.get("paymentStatus").asText());
    }

    @Test
    @DisplayName("桌台合并结账返回逐单结果")
    void tableBillPaySettlesAllOrders() throws Exception {
        String tableToken = tableToken(8);
        createOrder(tableToken, "it-bill-1");
        createOrder(tableToken, "it-bill-2");

        String body = mvc.perform(post("/api/tables/bill/pay")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tableToken\":\"" + tableToken + "\",\"paymentMethod\":\"CASH\",\"success\":true}"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        JsonNode result = objectMapper.readTree(body);

        assertEquals(2, result.get("settledCount").asInt());
        assertEquals(0, result.get("failedCount").asInt());
        assertEquals(2, result.get("settled").size());
    }

    @Test
    @DisplayName("后台订单接口按页返回")
    void adminOrderPagination() throws Exception {
        createOrder(tableToken(9), "it-pagination");

        String body = mvc.perform(get("/api/admin/orders?page=0&size=2")
                        .header("Authorization", "Bearer " + adminToken()))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        JsonNode page = objectMapper.readTree(body);

        assertEquals(2, page.get("size").asInt());
        assertTrue(page.get("items").size() <= 2);
        assertTrue(page.get("total").asLong() > 0);
    }

    @Test
    @DisplayName("后台订单支持关键词、支付状态与日期筛选")
    void adminOrderFilters() throws Exception {
        String token = adminToken();
        JsonNode table = tables(token).get(4);
        String tableToken = table.get("token").asText();
        int tableNo = table.get("tableNo").asInt();

        String body = mvc.perform(post("/api/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(orderBody(tableToken))
                        .header("Idempotency-Key", "it-admin-filters"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        long orderId = objectMapper.readTree(body).get("id").asLong();

        // 关键词命中订单号 + 状态筛选（关键词会同时匹配桌号，因此只断言目标订单出现）
        JsonNode byId = adminOrders(token, "keyword=" + orderId + "&status=WAIT_PAY");
        assertTrue(containsOrder(byId, orderId));

        // 关键词命中桌号 + 支付状态筛选
        JsonNode byTable = adminOrders(token, "keyword=" + tableNo + "&paymentStatus=UNPAID");
        assertTrue(containsOrder(byTable, orderId));

        // 支付状态不匹配时不包含该订单
        JsonNode paid = adminOrders(token, "keyword=" + orderId + "&paymentStatus=PAID");
        assertFalse(containsOrder(paid, orderId));

        // 日期范围过滤
        LocalDate today = LocalDate.now();
        JsonNode todayRange = adminOrders(token, "keyword=" + orderId + "&from=" + today + "&to=" + today);
        assertTrue(containsOrder(todayRange, orderId));

        JsonNode future = adminOrders(token, "keyword=" + orderId + "&from=" + today.plusDays(1));
        assertFalse(containsOrder(future, orderId));

        // 非法支付状态返回 400
        mvc.perform(get("/api/admin/orders").param("paymentStatus", "NOT_A_STATUS")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("后台订单关键词支持顾客姓名模糊匹配")
    void adminOrderKeywordMatchesCustomerName() throws Exception {
        String token = adminToken();
        String tableToken = tableToken(6);
        String body = mvc.perform(post("/api/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "tableToken", tableToken,
                                "diners", 2,
                                "customerName", "集成测试顾客Pat",
                                "items", List.of(Map.of("dishId", firstDishId(), "portion", "SMALL", "quantity", 1)))))
                        .header("Idempotency-Key", "it-keyword-customer-name"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        long orderId = objectMapper.readTree(body).get("id").asLong();

        // 小写关键词也应命中（大小写不敏感）
        assertTrue(containsOrder(adminOrders(token, "keyword=pat"), orderId));
        assertFalse(containsOrder(adminOrders(token, "keyword=not-exist-name"), orderId));
    }

    @Test
    @DisplayName("管理员可查看任意订单小票")
    void adminOrderReceipt() throws Exception {
        long orderId = createOrder(tableToken(2), "it-admin-receipt");
        String token = adminToken();

        String body = mvc.perform(get("/api/admin/orders/" + orderId + "/receipt")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        JsonNode receipt = objectMapper.readTree(body);
        assertEquals(orderId, receipt.get("id").asLong());
        assertTrue(receipt.get("items").size() > 0);

        mvc.perform(get("/api/admin/orders/999999999/receipt")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("批量可操作订单仅返回未完成订单")
    void adminActionableOrderIds() throws Exception {
        String token = adminToken();
        String tableToken = tableToken(5);
        long activeId = createOrder(tableToken, "it-actionable-active");
        long doneId = createOrder(tableToken, "it-actionable-done");

        mvc.perform(patch("/api/admin/orders/" + doneId + "/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"COMPLETED\"}")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());

        JsonNode activeIds = adminActionableIds(token, activeId);
        assertTrue(containsId(activeIds, activeId));
        assertFalse(containsId(activeIds, doneId));
    }

    @Test
    @DisplayName("后台订单支持排序且拒绝非法排序")
    void adminOrderSortValidation() throws Exception {
        String token = adminToken();
        String tableToken = tableToken(9);
        for (int quantity = 1; quantity <= 2; quantity++) {
            mvc.perform(post("/api/orders")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "tableToken", tableToken,
                                    "diners", 2,
                                    "items", List.of(Map.of(
                                            "dishId", firstDishId(),
                                            "portion", "SMALL",
                                            "quantity", quantity)))))
                            .header("Idempotency-Key", "it-sort-" + quantity))
                    .andExpect(status().isOk());
        }

        double previous = -1;
        for (JsonNode order : adminOrders(token, "sort=amount,asc&size=100").get("items")) {
            double amount = order.get("amount").asDouble();
            assertTrue(amount >= previous, "金额升序应有序");
            previous = amount;
        }

        previous = Double.MAX_VALUE;
        for (JsonNode order : adminOrders(token, "sort=amount,desc&size=100").get("items")) {
            double amount = order.get("amount").asDouble();
            assertTrue(amount <= previous, "金额降序应有序");
            previous = amount;
        }

        mvc.perform(get("/api/admin/orders").param("sort", "invalid,desc")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("筛选汇总在支付后同步增加")
    void adminOrderSummaryIncreaseAfterPayment() throws Exception {
        String token = adminToken();
        JsonNode before = orderSummary(token, "");
        BigDecimal revenueBefore = before.get("revenue").decimalValue();
        long paidBefore = before.get("paidOrders").asLong();
        long totalBefore = before.get("totalOrders").asLong();

        String tableToken = tableToken(7);
        String body = mvc.perform(post("/api/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(orderBody(tableToken))
                        .header("Idempotency-Key", "it-order-summary"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        JsonNode created = objectMapper.readTree(body);
        long orderId = created.get("id").asLong();
        BigDecimal amount = created.get("amount").decimalValue();

        String attemptId = startPay(orderId, tableToken).get("paymentAttemptId").asText();
        confirmPay(orderId, tableToken, attemptId, true);

        JsonNode after = orderSummary(token, "");
        assertEquals(0, after.get("revenue").decimalValue().compareTo(revenueBefore.add(amount)));
        assertEquals(paidBefore + 1, after.get("paidOrders").asLong());
        assertEquals(totalBefore + 1, after.get("totalOrders").asLong());
    }

    @Test
    @DisplayName("后台可导出订单 CSV")
    void adminOrderExportCsv() throws Exception {
        long orderId = createOrder(tableToken(3), "it-export-csv");

        String csv = mvc.perform(get("/api/admin/orders/export")
                        .param("keyword", String.valueOf(orderId))
                        .header("Authorization", "Bearer " + adminToken()))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);

        assertTrue(csv.startsWith("\uFEFF订单号,桌号,下单时间,人数,金额(元),支付状态,订单状态,支付方式,顾客姓名,备注"));
        assertTrue(csv.contains(orderId + ","));
    }

    @Test
    @DisplayName("非仅小份菜品必须提供大份价格")
    void dishValidationRequiresLargePrice() throws Exception {
        String token = adminToken();

        mvc.perform(post("/api/admin/dishes")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"测试菜\",\"price\":10,\"available\":true,\"category\":\"HOT\",\"portionOption\":\"BOTH\"}"))
                .andExpect(status().isBadRequest());

        String body = mvc.perform(post("/api/admin/dishes")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"仅小份测试菜\",\"price\":10,\"largePrice\":99,\"available\":true,\"category\":\"HOT\",\"portionOption\":\"SMALL_ONLY\"}"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);

        assertTrue(objectMapper.readTree(body).get("largePrice").isNull());
    }

    @Test
    @DisplayName("伪造图片上传被拒绝")
    void uploadRejectsNonImage() throws Exception {
        MockMultipartFile fake = new MockMultipartFile(
                "file", "fake.jpg", "image/jpeg", "<html>not an image</html>".getBytes(StandardCharsets.UTF_8));

        mvc.perform(multipart("/api/admin/dishes/" + firstDishId() + "/image")
                        .file(fake)
                        .header("Authorization", "Bearer " + adminToken()))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("CORS 拒绝非白名单来源")
    void corsRejectsUnknownOrigin() throws Exception {
        mvc.perform(options("/api/dishes")
                        .header("Origin", "http://evil.example")
                        .header("Access-Control-Request-Method", "GET"))
                .andExpect(status().isForbidden());

        mvc.perform(options("/api/dishes")
                        .header("Origin", "http://localhost:5173")
                        .header("Access-Control-Request-Method", "GET"))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("取消支付后订单恢复未支付")
    void cancelPaymentRestoresUnpaid() throws Exception {
        String tableToken = tableToken(0);
        long orderId = createOrder(tableToken, "it-pay-cancel");
        startPay(orderId, tableToken);

        String body = mvc.perform(post("/api/orders/" + orderId + "/pay/cancel")
                        .param("tableToken", tableToken))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        JsonNode order = objectMapper.readTree(body);

        assertEquals("WAIT_PAY", order.get("status").asText());
        assertEquals("UNPAID", order.get("paymentStatus").asText());
        assertEquals(false, order.get("paid").asBoolean());
    }

    @Test
    @DisplayName("支付超时任务自动取消订单并标记过期")
    void paymentExpiryJobExpiresOverdueOrders() throws Exception {
        String tableToken = tableToken(9);
        long orderId = createOrder(tableToken, "it-pay-expiry");

        Order order = orderRepository.findById(orderId).orElseThrow();
        order.setPaymentExpiresAt(Instant.now().minusSeconds(60));
        orderRepository.save(order);
        paymentExpiryJob.expireUnpaidOrders();

        Order cancelled = orderRepository.findById(orderId).orElseThrow();
        assertEquals(OrderStatus.CANCELLED, cancelled.getStatus());
        assertEquals(com.haomei.haomei.entity.PaymentStatus.EXPIRED, cancelled.getPaymentStatus());
        assertFalse(cancelled.isPaid());
    }

    @Test
    @DisplayName("完成全部活跃订单后桌台恢复空闲")
    void completingActiveOrdersFreesTable() throws Exception {
        JsonNode firstTable = tables(adminToken()).get(0);
        int tableNo = firstTable.get("tableNo").asInt();
        String tableToken = firstTable.get("token").asText();
        createOrder(tableToken, "it-free-table");

        String ordersBody = mvc.perform(get("/api/admin/orders/table/" + tableNo)
                        .header("Authorization", "Bearer " + adminToken())
                        .param("activeOnly", "true")
                        .param("size", "100"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        for (JsonNode order : objectMapper.readTree(ordersBody).get("items")) {
            mvc.perform(patch("/api/admin/orders/" + order.get("id").asLong() + "/status")
                            .header("Authorization", "Bearer " + adminToken())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"status\":\"COMPLETED\"}"))
                    .andExpect(status().isOk());
        }

        JsonNode table = tables(adminToken()).get(0);
        assertEquals(tableNo, table.get("tableNo").asInt());
        assertEquals(0, table.get("activeOrderCount").asInt());
        assertEquals(false, table.get("inUse").asBoolean());
    }

    @Test
    @DisplayName("支付后今日统计的营业额与订单数增加")
    void todayStatsIncreaseAfterPayment() throws Exception {
        String token = adminToken();
        JsonNode before = todayStats(token);
        BigDecimal revenueBefore = before.get("revenue").decimalValue();
        long paidBefore = before.get("paidOrders").asLong();
        long totalBefore = before.get("totalOrders").asLong();

        String tableToken = tableToken(2);
        String createdBody = mvc.perform(post("/api/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(orderBody(tableToken))
                        .header("Idempotency-Key", "it-today-stats"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        JsonNode created = objectMapper.readTree(createdBody);
        long orderId = created.get("id").asLong();
        BigDecimal amount = created.get("amount").decimalValue();

        String attemptId = startPay(orderId, tableToken).get("paymentAttemptId").asText();
        confirmPay(orderId, tableToken, attemptId, true);

        JsonNode after = todayStats(token);
        BigDecimal revenueAfter = after.get("revenue").decimalValue();
        long paidAfter = after.get("paidOrders").asLong();
        long totalAfter = after.get("totalOrders").asLong();

        assertEquals(0, revenueAfter.compareTo(revenueBefore.add(amount)), "营业额应增加该订单金额");
        assertEquals(paidBefore + 1, paidAfter);
        assertEquals(totalBefore + 1, totalAfter);
        assertEquals(0, after.get("averageOrderValue").decimalValue()
                .compareTo(revenueAfter.divide(BigDecimal.valueOf(paidAfter), 2, RoundingMode.HALF_UP)));
    }

    @Test
    @DisplayName("区间统计返回每日趋势与汇总")
    void rangeStatsReturnsDailyTrend() throws Exception {
        String token = adminToken();
        LocalDate today = LocalDate.now();

        String body = mvc.perform(get("/api/admin/stats/range")
                        .param("from", today.minusDays(6).toString())
                        .param("to", today.toString())
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        JsonNode stats = objectMapper.readTree(body);

        assertEquals(7, stats.get("daily").size());
        assertEquals(today.toString(), stats.get("to").asText());
        assertTrue(stats.get("totalOrders").asLong() >= stats.get("paidOrders").asLong());

        // 结束日期早于开始日期返回 400
        mvc.perform(get("/api/admin/stats/range")
                        .param("from", today.toString())
                        .param("to", today.minusDays(1).toString())
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("支付与完成时记录时间戳")
    void orderStatusTimestamps() throws Exception {
        String token = adminToken();
        String tableToken = tableToken(2);
        long orderId = createOrder(tableToken, "it-timestamps");

        JsonNode started = startPay(orderId, tableToken);
        JsonNode paid = confirmPay(orderId, tableToken, started.get("paymentAttemptId").asText(), true);
        assertFalse(paid.get("paidAt").isNull());
        assertTrue(paid.get("completedAt").isNull());

        mvc.perform(patch("/api/admin/orders/" + orderId + "/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"COMPLETED\"}")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());

        JsonNode receipt = adminReceipt(token, orderId);
        assertFalse(receipt.get("paidAt").isNull());
        assertFalse(receipt.get("completedAt").isNull());
    }

    @Test
    @DisplayName("CSV 导出支持仅导出指定订单")
    void adminOrderExportByIds() throws Exception {
        String token = adminToken();
        String tableToken = tableToken(3);
        long keepId = createOrder(tableToken, "it-export-keep");
        long otherId = createOrder(tableToken, "it-export-other");

        String body = mvc.perform(get("/api/admin/orders/export")
                        .param("ids", String.valueOf(keepId))
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);

        String[] lines = body.split("\n");
        assertEquals(2, lines.length);
        assertTrue(lines[0].contains("取消原因"));
        assertTrue(lines[0].contains("操作人"));
        assertTrue(lines[1].startsWith(keepId + ","));
        assertFalse(lines[1].startsWith(otherId + ","));
    }

    @Test
    @DisplayName("取消订单记录原因与操作人")
    void adminCancelReasonAndOperator() throws Exception {
        String token = adminToken();
        long orderId = createOrder(tableToken(4), "it-cancel-reason");

        String body = mvc.perform(patch("/api/admin/orders/" + orderId + "/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"CANCELLED\",\"cancelReason\":\"顾客临时有事\"}")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        JsonNode cancelled = objectMapper.readTree(body);
        assertEquals("顾客临时有事", cancelled.get("cancelReason").asText());
        assertEquals("admin", cancelled.get("handledBy").asText());

        JsonNode receipt = adminReceipt(token, orderId);
        assertEquals("顾客临时有事", receipt.get("cancelReason").asText());
        assertEquals("admin", receipt.get("handledBy").asText());
    }

    @Test
    @DisplayName("关键词支持按菜品名搜索订单")
    void adminOrderKeywordMatchesDishName() throws Exception {
        String token = adminToken();
        long orderId = createOrder(tableToken(6), "it-dish-keyword");
        String dishName = firstDishName();

        String body = mvc.perform(get("/api/admin/orders")
                        .param("keyword", dishName)
                        .param("size", "100")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        assertTrue(containsOrder(objectMapper.readTree(body), orderId));
    }

    @Test
    @DisplayName("状态计数按其他筛选条件统计")
    void adminStatusCounts() throws Exception {
        String token = adminToken();
        createOrder(tableToken(7), "it-status-counts");

        String body = mvc.perform(get("/api/admin/orders/status-counts")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        JsonNode counts = objectMapper.readTree(body);
        assertEquals(1, counts.get("ALL").asLong());
        assertEquals(1, counts.get("WAIT_PAY").asLong());
        assertEquals(0, counts.get("COMPLETED").asLong());
    }

    @Test
    @DisplayName("已支付订单支持部分退款且不能超额退款")
    void adminRefundPartialAmount() throws Exception {
        String token = adminToken();
        String tableToken = tableToken(8);
        long orderId = createOrder(tableToken, "it-refund-partial");
        JsonNode started = startPay(orderId, tableToken);
        confirmPay(orderId, tableToken, started.get("paymentAttemptId").asText(), true);

        long unpaidId = createOrder(tableToken, "it-refund-unpaid");
        mvc.perform(post("/api/admin/orders/" + unpaidId + "/refunds")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":1.00,\"reason\":\"未支付测试\"}")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isBadRequest());

        String body = mvc.perform(post("/api/admin/orders/" + orderId + "/refunds")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":1.00,\"reason\":\"菜品不满意\"}")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        JsonNode refund = objectMapper.readTree(body);
        assertEquals(0, new BigDecimal(refund.get("amount").asText()).compareTo(new BigDecimal("1.00")));
        assertEquals("admin", refund.get("operator").asText());

        JsonNode receipt = adminReceipt(token, orderId);
        assertEquals(0, new BigDecimal(receipt.get("refundedAmount").asText()).compareTo(new BigDecimal("1.00")));

        mvc.perform(post("/api/admin/orders/" + orderId + "/refunds")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":99999.00,\"reason\":\"超额\"}")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isBadRequest());

        String listBody = mvc.perform(get("/api/admin/orders/" + orderId + "/refunds")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        assertEquals(1, objectMapper.readTree(listBody).size());
    }

    @Test
    @DisplayName("仅已完成或已取消订单可归档，并可按状态筛选")
    void adminArchiveOrders() throws Exception {
        String token = adminToken();
        long orderId = createOrder(tableToken(9), "it-archive-order");
        String activeBody = mvc.perform(post("/api/admin/orders/archive")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ids\":[" + orderId + "],\"archived\":true}")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        assertEquals(0, objectMapper.readTree(activeBody).get("updated").asInt());

        mvc.perform(patch("/api/admin/orders/" + orderId + "/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"CANCELLED\"}")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());

        String archivedBody = mvc.perform(post("/api/admin/orders/archive")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ids\":[" + orderId + "],\"archived\":true}")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        assertEquals(1, objectMapper.readTree(archivedBody).get("updated").asInt());

        // 默认只看未归档
        assertFalse(containsOrder(adminOrders(token, "size=100"), orderId));
        // 归档视图可见
        assertTrue(containsOrder(adminOrders(token, "archived=true&size=100"), orderId));

        mvc.perform(post("/api/admin/orders/archive")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ids\":[" + orderId + "],\"archived\":false}")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
        assertTrue(containsOrder(adminOrders(token, "size=100"), orderId));
    }

    @Test
    @DisplayName("门店小票设置支持读取默认值与更新")
    void adminStoreSettings() throws Exception {
        String token = adminToken();

        String defaultBody = mvc.perform(get("/api/admin/settings/store")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        assertEquals("好美餐厅", objectMapper.readTree(defaultBody).get("storeName").asText());

        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .put("/api/admin/settings/store")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"storeName\":\"好美餐厅二店\",\"address\":\"人民路 1 号\",\"phone\":\"010-12345678\","
                                + "\"footerText\":\"欢迎再来\",\"showItems\":false}")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());

        String updatedBody = mvc.perform(get("/api/admin/settings/store")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        JsonNode updated = objectMapper.readTree(updatedBody);
        assertEquals("好美餐厅二店", updated.get("storeName").asText());
        assertEquals("人民路 1 号", updated.get("address").asText());
        assertFalse(updated.get("showItems").asBoolean());
    }

    @Test
    @DisplayName("高级筛选支持支付方式、金额与人数区间")
    void adminAdvancedFilters() throws Exception {
        String token = adminToken();
        String tableToken = tableToken(1);
        long wechatId = createOrder(tableToken, "it-filter-wechat");
        long unpaidId = createOrder(tableToken, "it-filter-unpaid");
        JsonNode started = startPay(wechatId, tableToken);
        confirmPay(wechatId, tableToken, started.get("paymentAttemptId").asText(), true);

        JsonNode wechat = adminOrders(token, "paymentMethod=WECHAT&size=100");
        assertTrue(containsOrder(wechat, wechatId));
        assertFalse(containsOrder(wechat, unpaidId));

        JsonNode bigAmount = adminOrders(token, "minAmount=99999&size=100");
        assertEquals(0, bigAmount.get("total").asLong());

        JsonNode smallDiners = adminOrders(token, "minDiners=3&size=100");
        assertEquals(0, smallDiners.get("total").asLong());
    }

    @Test
    @DisplayName("订单标签与加急标记可更新、筛选与批量追加")
    void adminOrderTagsAndUrgent() throws Exception {
        String token = adminToken();
        String tableToken = tableToken(2);
        long olderId = createOrder(tableToken, "it-tag-older");
        long newerId = createOrder(tableToken, "it-tag-newer");

        String body = mvc.perform(patch("/api/admin/orders/" + olderId + "/tags")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tags\":[\"VIP\",\"加急\"],\"urgent\":true}")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        JsonNode tagged = objectMapper.readTree(body);
        assertTrue(tagged.get("urgent").asBoolean());
        assertEquals(2, tagged.get("tags").size());

        String tagsBody = mvc.perform(get("/api/admin/orders/tags")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        assertTrue(tagsBody.contains("VIP"));

        JsonNode byTag = adminOrders(token, "tag=VIP&urgent=true&size=100");
        assertTrue(containsOrder(byTag, olderId));
        assertFalse(containsOrder(byTag, newerId));

        // 默认时间倒序下，加急订单优先展示
        JsonNode sorted = adminOrders(token, "size=100");
        assertEquals(olderId, sorted.get("items").get(0).get("id").asLong());

        mvc.perform(post("/api/admin/orders/tags/batch")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ids\":[" + newerId + "],\"addTag\":\"外卖\"}")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());

        JsonNode takeaway = adminOrders(token, "tag=外卖&size=100");
        assertTrue(containsOrder(takeaway, newerId));
    }

    @Test
    @DisplayName("销售报表与支付对账按筛选条件统计")
    void adminReportAndReconciliation() throws Exception {
        String token = adminToken();
        String tableToken = tableToken(3);
        long orderId = createOrder(tableToken, "it-report-order");
        JsonNode started = startPay(orderId, tableToken);
        JsonNode paid = confirmPay(orderId, tableToken, started.get("paymentAttemptId").asText(), true);
        BigDecimal paidAmount = new BigDecimal(paid.get("amount").asText());

        String reportBody = mvc.perform(get("/api/admin/orders/report")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        JsonNode report = objectMapper.readTree(reportBody);
        assertTrue(report.get("totalOrders").asLong() >= 1);
        assertTrue(report.get("dishRanking").size() >= 1);
        assertEquals(24, report.get("hourly").size());

        mvc.perform(post("/api/admin/orders/" + orderId + "/refunds")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":1.00,\"reason\":\"对账测试\"}")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());

        String reconcileBody = mvc.perform(get("/api/admin/orders/reconciliation")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        JsonNode reconciliation = objectMapper.readTree(reconcileBody);
        JsonNode wechatRow = null;
        for (JsonNode row : reconciliation.get("rows")) {
            if ("WECHAT".equals(row.get("paymentMethod").asText())) {
                wechatRow = row;
            }
        }
        assertTrue(wechatRow != null);
        assertEquals(1, wechatRow.get("paidOrders").asLong());
        assertEquals(0, new BigDecimal(wechatRow.get("paidAmount").asText()).compareTo(paidAmount));
        assertEquals(0, new BigDecimal(wechatRow.get("refundedAmount").asText()).compareTo(new BigDecimal("1.00")));
        assertEquals(0, new BigDecimal(wechatRow.get("netAmount").asText())
                .compareTo(paidAmount.subtract(new BigDecimal("1.00"))));
    }

    @Test
    @DisplayName("后台操作会写入订单审计日志")
    void adminOrderAuditLog() throws Exception {
        String token = adminToken();
        long orderId = createOrder(tableToken(4), "it-audit-order");

        mvc.perform(patch("/api/admin/orders/" + orderId + "/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"CANCELLED\",\"cancelReason\":\"顾客改约\"}")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());

        mvc.perform(patch("/api/admin/orders/" + orderId + "/tags")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tags\":[\"VIP\"]}")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());

        String body = mvc.perform(get("/api/admin/orders/" + orderId + "/audit")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        JsonNode logs = objectMapper.readTree(body);
        assertTrue(logs.size() >= 2);
        boolean statusLogged = false;
        boolean tagLogged = false;
        for (JsonNode log : logs) {
            if ("STATUS_CHANGE".equals(log.get("action").asText())) {
                statusLogged = true;
                assertTrue(log.get("detail").asText().contains("已取消"));
                assertEquals("admin", log.get("operator").asText());
            }
            if ("TAGS".equals(log.get("action").asText())) {
                tagLogged = true;
                assertTrue(log.get("detail").asText().contains("VIP"));
            }
        }
        assertTrue(statusLogged);
        assertTrue(tagLogged);
    }

    @Test
    @DisplayName("顾客消费档案按姓名聚合消费数据")
    void customerProfileAggregatesOrders() throws Exception {
        String token = adminToken();
        String tableToken = tableToken(5);
        long orderId = createOrder(tableToken, "it-profile-order");
        Order order = orderRepository.findById(orderId).orElseThrow();
        order.setCustomerName("张三");
        orderRepository.save(order);

        JsonNode started = startPay(orderId, tableToken);
        JsonNode paid = confirmPay(orderId, tableToken, started.get("paymentAttemptId").asText(), true);
        BigDecimal paidAmount = new BigDecimal(paid.get("amount").asText());

        String body = mvc.perform(get("/api/admin/orders/customer-profile")
                        .param("name", "张三")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        JsonNode profile = objectMapper.readTree(body);
        assertEquals("张三", profile.get("customerName").asText());
        assertEquals(1, profile.get("orderCount").asLong());
        assertEquals(1, profile.get("paidOrderCount").asLong());
        assertEquals(0, new BigDecimal(profile.get("totalAmount").asText()).compareTo(paidAmount));
        assertEquals(1, profile.get("topDishes").size());
        assertFalse(profile.get("lastOrderAt").isNull());
    }

    @Test
    @DisplayName("CSV 导出支持按字段选择列")
    void adminOrderExportSelectedFields() throws Exception {
        String token = adminToken();
        long orderId = createOrder(tableToken(6), "it-export-fields");

        String csv = mvc.perform(get("/api/admin/orders/export")
                        .param("keyword", String.valueOf(orderId))
                        .param("fields", "id,tableNo")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);

        String[] lines = csv.split("\n");
        assertEquals("\uFEFF订单号,桌号", lines[0]);
        assertTrue(lines[1].startsWith(orderId + ","));
    }

    @Test
    @DisplayName("账号角色：后厨不能管理账号，但可访问后厨看板")
    void adminRolePermissions() throws Exception {
        String token = adminToken();
        mvc.perform(post("/api/admin/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"kitchen1\",\"password\":\"kitchen123\","
                                + "\"displayName\":\"后厨小王\",\"role\":\"KITCHEN\"}")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());

        String kitchenToken = loginToken("kitchen1", "kitchen123");
        mvc.perform(get("/api/admin/users").header("Authorization", "Bearer " + kitchenToken))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/orders/kds").header("Authorization", "Bearer " + kitchenToken))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("后厨看板展示进行中订单并支持转台")
    void adminKdsAndTableTransfer() throws Exception {
        String token = adminToken();
        String tableToken = tableToken(1);
        long orderId = createOrder(tableToken, "it-kds-order");
        JsonNode started = startPay(orderId, tableToken);
        confirmPay(orderId, tableToken, started.get("paymentAttemptId").asText(), true);

        String kdsBody = mvc.perform(get("/api/admin/orders/kds")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        boolean found = false;
        for (JsonNode node : objectMapper.readTree(kdsBody)) {
            if (node.get("id").asLong() == orderId) {
                found = true;
            }
        }
        assertTrue(found);

        mvc.perform(post("/api/admin/orders/table-transfer")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fromTableNo\":1,\"toTableNo\":2}")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());

        String tableBody = mvc.perform(get("/api/admin/orders/table/2?activeOnly=true")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        assertTrue(containsOrder(objectMapper.readTree(tableBody), orderId));
    }

    @Test
    @DisplayName("支付成功后按手机号累计会员消费与积分")
    void memberAccumulatesAfterPayment() throws Exception {
        String token = adminToken();
        String tableToken = tableToken(3);
        long orderId = createOrder(tableToken, "it-member-order");
        Order order = orderRepository.findById(orderId).orElseThrow();
        order.setCustomerName("会员甲");
        order.setCustomerPhone("13800000000");
        orderRepository.save(order);

        JsonNode started = startPay(orderId, tableToken);
        JsonNode paid = confirmPay(orderId, tableToken, started.get("paymentAttemptId").asText(), true);
        BigDecimal amount = new BigDecimal(paid.get("amount").asText());

        String body = mvc.perform(get("/api/admin/customers")
                        .param("keyword", "13800000000")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        JsonNode page = objectMapper.readTree(body);
        assertEquals(1, page.get("total").asLong());
        JsonNode member = page.get("items").get(0);
        assertEquals("13800000000", member.get("phone").asText());
        assertEquals(1, member.get("orderCount").asInt());
        assertEquals(0, new BigDecimal(member.get("totalSpent").asText()).compareTo(amount));
        assertEquals(amount.setScale(0, RoundingMode.DOWN).intValue(), member.get("points").asInt());
    }

    @Test
    @DisplayName("健康检查与数据库备份接口可用")
    void systemHealthAndBackup() throws Exception {
        mvc.perform(get("/actuator/health")).andExpect(status().isOk());
        mvc.perform(get("/api/admin/system/backup")
                        .header("Authorization", "Bearer " + adminToken()))
                .andExpect(status().isOk());
    }

    private String loginToken(String username, String password) throws Exception {
        String body = mvc.perform(post("/api/admin/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"" + password + "\"}"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        return objectMapper.readTree(body).get("token").asText();
    }

    private JsonNode adminReceipt(String token, long orderId) throws Exception {
        String body = mvc.perform(get("/api/admin/orders/" + orderId + "/receipt")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        return objectMapper.readTree(body);
    }

    @Test
    @DisplayName("优惠券与积分抵扣：下单计算优惠，支付后扣积分并累计券使用次数")
    void couponAndPointsDiscount() throws Exception {
        String token = adminToken();
        mvc.perform(post("/api/admin/coupons")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"IT5\",\"name\":\"集成测试券\",\"type\":\"AMOUNT\","
                                + "\"value\":5,\"minAmount\":0,\"totalQuantity\":0,\"enabled\":true}"))
                .andExpect(status().isOk());

        Customer member = new Customer();
        member.setPhone("13900000001");
        member.setName("积分测试");
        member.setPoints(1000);
        member.setTotalSpent(BigDecimal.ZERO);
        member.setOrderCount(0);
        member.setCreatedAt(Instant.now());
        member.setUpdatedAt(Instant.now());
        customerRepository.save(member);

        String tableToken = tableToken(0);
        long dishId = firstDishId();
        BigDecimal dishPrice = new BigDecimal(objectMapper.readTree(
                        mvc.perform(get("/api/dishes")).andReturn().getResponse()
                                .getContentAsString(StandardCharsets.UTF_8))
                .get(0).get("price").asText());

        String body = objectMapper.writeValueAsString(Map.of(
                "tableToken", tableToken,
                "diners", 2,
                "customerPhone", "13900000001",
                "couponCode", "it5",
                "usePoints", true,
                "items", List.of(Map.of("dishId", dishId, "portion", "SMALL", "quantity", 1))
        ));
        JsonNode created = objectMapper.readTree(mvc.perform(post("/api/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));

        BigDecimal expectedOriginal = dishPrice.setScale(2, RoundingMode.HALF_UP);
        BigDecimal afterCoupon = expectedOriginal.subtract(new BigDecimal("5.00"));
        int maxPointsByAmount = afterCoupon.multiply(new BigDecimal("0.5"))
                .multiply(BigDecimal.valueOf(100))
                .setScale(0, RoundingMode.DOWN)
                .intValue();
        int expectedPoints = Math.min(1000, maxPointsByAmount);
        BigDecimal expectedAmount = afterCoupon
                .subtract(BigDecimal.valueOf(expectedPoints).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP))
                .setScale(2, RoundingMode.HALF_UP);

        assertEquals(0, expectedOriginal.compareTo(created.get("originalAmount").decimalValue()));
        assertEquals("IT5", created.get("couponCode").asText());
        assertEquals(expectedPoints, created.get("pointsUsed").asInt());
        assertEquals(0, expectedAmount.compareTo(created.get("amount").decimalValue()));

        long orderId = created.get("id").asLong();
        String attemptId = startPay(orderId, tableToken).get("paymentAttemptId").asText();
        confirmPay(orderId, tableToken, attemptId, true);

        JsonNode points = objectMapper.readTree(mvc.perform(get("/api/members/points")
                        .param("phone", "13900000001"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        // 支付后先用掉本单积分，再按实付金额累计 1 元 1 积分
        assertEquals(created.get("amount").intValue(), points.get("points").asInt());

        JsonNode coupons = objectMapper.readTree(mvc.perform(get("/api/admin/coupons")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertEquals(1, coupons.get(0).get("usedQuantity").asInt());
    }

    @Test
    @DisplayName("拆单：按数量拆出新订单，两单金额合计与原单一致")
    void splitOrderKeepsTotalAmount() throws Exception {
        String token = adminToken();
        String tableToken = tableToken(1);
        long dishId = firstDishId();
        BigDecimal dishPrice = new BigDecimal(objectMapper.readTree(
                        mvc.perform(get("/api/dishes")).andReturn().getResponse()
                                .getContentAsString(StandardCharsets.UTF_8))
                .get(0).get("price").asText());

        String body = objectMapper.writeValueAsString(Map.of(
                "tableToken", tableToken,
                "diners", 2,
                "items", List.of(Map.of("dishId", dishId, "portion", "SMALL", "quantity", 2))
        ));
        long orderId = objectMapper.readTree(mvc.perform(post("/api/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8))
                .get("id").asLong();
        String attemptId = startPay(orderId, tableToken).get("paymentAttemptId").asText();
        confirmPay(orderId, tableToken, attemptId, true);

        JsonNode receipt = objectMapper.readTree(mvc.perform(
                        get("/api/admin/orders/" + orderId + "/receipt")
                                .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        long itemId = receipt.get("items").get(0).get("id").asLong();

        String splitBody = "{\"items\":[{\"itemId\":" + itemId + ",\"quantity\":1}]}";
        JsonNode newOrder = objectMapper.readTree(mvc.perform(
                        post("/api/admin/orders/" + orderId + "/split")
                                .header("Authorization", "Bearer " + token)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(splitBody))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));

        BigDecimal half = dishPrice.setScale(2, RoundingMode.HALF_UP);
        assertEquals(half.compareTo(newOrder.get("amount").decimalValue()), 0);

        JsonNode original = objectMapper.readTree(mvc.perform(
                        get("/api/admin/orders/" + orderId + "/receipt")
                                .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertEquals(half.compareTo(original.get("amount").decimalValue()), 0);
        assertEquals(0, newOrder.get("amount").decimalValue()
                .add(original.get("amount").decimalValue())
                .compareTo(half.multiply(BigDecimal.valueOf(2))));
    }

    @Test
    @DisplayName("经营报表：返回按日汇总与成本毛利")
    void businessReportHasRows() throws Exception {
        String token = adminToken();
        String tableToken = tableToken(2);
        long orderId = createOrder(tableToken, "it-business-report");
        String attemptId = startPay(orderId, tableToken).get("paymentAttemptId").asText();
        confirmPay(orderId, tableToken, attemptId, true);

        JsonNode report = objectMapper.readTree(mvc.perform(
                        get("/api/admin/reports/business")
                                .param("granularity", "day")
                                .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertTrue(report.get("totalOrders").asLong() >= 1);
        assertTrue(report.get("rows").size() >= 1);
        assertTrue(report.get("rows").get(0).has("grossProfit"));
    }

    @Test
    @DisplayName("库存：下单原子扣减，售罄自动沽清，取消订单回补")
    void stockDeductedSoldOutAndRestored() throws Exception {
        String token = adminToken();
        long dishId = firstDishId();
        Dish dish = dishRepository.findById(dishId).orElseThrow();
        dish.setStock(1);
        dish.setAvailable(true);
        dishRepository.saveAndFlush(dish);

        String tableToken = tableToken(3);
        long orderId = createOrder(tableToken, "it-stock-1");

        Dish soldOut = dishRepository.findById(dishId).orElseThrow();
        assertEquals(0, soldOut.getStock());
        assertFalse(soldOut.isAvailable());

        // 库存不足时第二单应被拒绝（使用同一个菜品，避免售罄后菜单列表变化）
        String sameDishBody = objectMapper.writeValueAsString(Map.of(
                "tableToken", tableToken,
                "diners", 1,
                "items", List.of(Map.of("dishId", dishId, "portion", "SMALL", "quantity", 1))
        ));
        mvc.perform(post("/api/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(sameDishBody))
                .andExpect(status().isBadRequest());

        mvc.perform(patch("/api/admin/orders/" + orderId + "/status")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"CANCELLED\"}"))
                .andExpect(status().isOk());

        Dish restored = dishRepository.findById(dishId).orElseThrow();
        assertEquals(1, restored.getStock());
        assertEquals(true, restored.isAvailable());
    }

    @Test
    @DisplayName("超时未支付订单自动取消并回补库存")
    void expiredUnpaidOrderAutoCancelled() throws Exception {
        long dishId = firstDishId();
        Dish dish = dishRepository.findById(dishId).orElseThrow();
        dish.setStock(5);
        dish.setAvailable(true);
        dishRepository.saveAndFlush(dish);

        String tableToken = tableToken(4);
        long orderId = createOrder(tableToken, "it-expire-1");

        Order order = orderRepository.findById(orderId).orElseThrow();
        order.setPaymentExpiresAt(Instant.now().minusSeconds(60));
        orderRepository.saveAndFlush(order);

        paymentExpiryJob.expireUnpaidOrders();

        Order expired = orderRepository.findById(orderId).orElseThrow();
        assertEquals(OrderStatus.CANCELLED, expired.getStatus());
        Dish restored = dishRepository.findById(dishId).orElseThrow();
        assertEquals(5, restored.getStock());
    }

    @Test
    @DisplayName("下单可携带发票抬头与税号")
    void orderStoresInvoiceInfo() throws Exception {
        String tableToken = tableToken(5);
        String body = objectMapper.writeValueAsString(Map.of(
                "tableToken", tableToken,
                "diners", 2,
                "invoiceTitle", " 测试科技有限公司 ",
                "invoiceTaxNo", "91310000TEST",
                "items", List.of(Map.of("dishId", firstDishId(), "portion", "SMALL", "quantity", 1))
        ));
        String resp = mvc.perform(post("/api/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().is2xxSuccessful())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode node = objectMapper.readTree(resp);
        assertEquals("测试科技有限公司", node.get("invoiceTitle").asText());
        assertEquals("91310000TEST", node.get("invoiceTaxNo").asText());
    }

    @Test
    @DisplayName("排队叫号：取号后可叫号并入座，终态不可再取消")
    void queueTicketLifecycle() throws Exception {
        String body = objectMapper.writeValueAsString(Map.of(
                "name", "张三", "phone", "13800000000", "diners", 3));
        String created = mvc.perform(post("/api/queue")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode ticket = objectMapper.readTree(created);
        long id = ticket.get("id").asLong();
        assertEquals("A001", ticket.get("ticketNo").asText());
        assertEquals("WAITING", ticket.get("status").asText());

        String token = adminToken();
        mvc.perform(post("/api/admin/queue/" + id + "/call")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.status").value("CALLED"));

        mvc.perform(post("/api/admin/queue/" + id + "/seat")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.status").value("SEATED"));

        mvc.perform(post("/api/admin/queue/" + id + "/cancel")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isBadRequest());
    }

    private JsonNode startPay(long orderId, String tableToken) throws Exception {
        String body = mvc.perform(post("/api/orders/" + orderId + "/pay/start")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tableToken\":\"" + tableToken + "\",\"paymentMethod\":\"WECHAT\"}"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        return objectMapper.readTree(body);
    }

    private JsonNode confirmPay(long orderId, String tableToken, String attemptId, boolean success) throws Exception {
        String body = mvc.perform(post("/api/orders/" + orderId + "/pay/confirm")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tableToken\":\"" + tableToken + "\",\"paymentAttemptId\":\"" + attemptId
                                + "\",\"success\":" + success + "}"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        return objectMapper.readTree(body);
    }

    private String firstDishName() throws Exception {
        return objectMapper.readTree(
                        mvc.perform(get("/api/dishes")).andReturn().getResponse()
                                .getContentAsString(StandardCharsets.UTF_8))
                .get(0).get("name").asText();
    }

    private long firstDishId() throws Exception {
        return objectMapper.readTree(
                        mvc.perform(get("/api/dishes")).andReturn().getResponse()
                                .getContentAsString(StandardCharsets.UTF_8))
                .get(0).get("id").asLong();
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

    private JsonNode todayStats(String token) throws Exception {
        String body = mvc.perform(get("/api/admin/stats/today").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        return objectMapper.readTree(body);
    }

    private JsonNode adminOrders(String token, String query) throws Exception {
        String body = mvc.perform(get("/api/admin/orders?" + query)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        return objectMapper.readTree(body);
    }

    private JsonNode orderSummary(String token, String query) throws Exception {
        String url = "/api/admin/orders/summary" + (query.isEmpty() ? "" : "?" + query);
        String body = mvc.perform(get(url).header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        return objectMapper.readTree(body);
    }

    private JsonNode adminActionableIds(String token, long keyword) throws Exception {
        String body = mvc.perform(get("/api/admin/orders/actionable-ids")
                        .param("keyword", String.valueOf(keyword))
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        return objectMapper.readTree(body);
    }

    private boolean containsId(JsonNode ids, long orderId) {
        for (JsonNode node : ids) {
            if (node.asLong() == orderId) {
                return true;
            }
        }
        return false;
    }

    private boolean containsOrder(JsonNode page, long orderId) {
        for (JsonNode node : page.get("items")) {
            if (node.get("id").asLong() == orderId) {
                return true;
            }
        }
        return false;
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
        long dishId = firstDishId();
        return objectMapper.writeValueAsString(Map.of(
                "tableToken", tableToken,
                "diners", 2,
                "items", List.of(Map.of("dishId", dishId, "portion", "SMALL", "quantity", 1))
        ));
    }
}
