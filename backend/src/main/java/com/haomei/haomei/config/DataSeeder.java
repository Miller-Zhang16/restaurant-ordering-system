package com.haomei.haomei.config;

import com.haomei.haomei.entity.AdminRole;
import com.haomei.haomei.entity.AdminUser;
import com.haomei.haomei.entity.Dish;
import com.haomei.haomei.entity.DishCategory;
import com.haomei.haomei.entity.DishPortionOption;
import com.haomei.haomei.entity.TableSession;
import com.haomei.haomei.repository.AdminUserRepository;
import com.haomei.haomei.repository.DishRepository;
import com.haomei.haomei.repository.TableSessionRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Component
public class DataSeeder implements CommandLineRunner {

    private final DishRepository dishRepository;
    private final TableSessionRepository tableSessionRepository;
    private final AdminUserRepository adminUserRepository;
    private final PasswordEncoder passwordEncoder;
    private final JdbcTemplate jdbcTemplate;
    private final String adminUsername;
    private final String adminPasswordEncoded;

    public DataSeeder(
            DishRepository dishRepository,
            TableSessionRepository tableSessionRepository,
            AdminUserRepository adminUserRepository,
            PasswordEncoder passwordEncoder,
            JdbcTemplate jdbcTemplate,
            @Value("${app.admin.username}") String adminUsername,
            @Value("${app.admin.password}") String adminPasswordEncoded
    ) {
        this.dishRepository = dishRepository;
        this.tableSessionRepository = tableSessionRepository;
        this.adminUserRepository = adminUserRepository;
        this.passwordEncoder = passwordEncoder;
        this.jdbcTemplate = jdbcTemplate;
        this.adminUsername = adminUsername;
        this.adminPasswordEncoded = adminPasswordEncoded;
    }

    @Override
    public void run(String... args) {
        seedAdminIfNeeded();
        seedTablesIfNeeded();
        seedDishesIfNeeded();
        backfillLargePrices();
        backfillOrderVersion();
        ensureIdempotencyIndex();
    }

    /** 首次启动时用配置中的管理员账号初始化店长账号 */
    private void seedAdminIfNeeded() {
        if (adminUserRepository.count() > 0) {
            return;
        }
        if (adminPasswordEncoded == null || adminPasswordEncoded.isBlank()) {
            return;
        }
        AdminUser user = new AdminUser();
        user.setUsername(adminUsername == null || adminUsername.isBlank() ? "admin" : adminUsername.trim());
        // 配置值可能已是 {noop}/{bcrypt} 格式，保持原样；否则按默认编码器加密
        user.setPassword(adminPasswordEncoded.startsWith("{")
                ? adminPasswordEncoded
                : passwordEncoder.encode(adminPasswordEncoded));
        user.setDisplayName("店长");
        user.setRole(AdminRole.ADMIN);
        user.setEnabled(true);
        user.setCreatedAt(Instant.now());
        adminUserRepository.save(user);
    }

    /** 新增 @Version 列后，历史订单需要初始化为 0，否则更新时会被判定为版本冲突 */
    private void backfillOrderVersion() {
        jdbcTemplate.update("UPDATE orders SET version = 0 WHERE version IS NULL");
    }

    /** SQLite 不支持 ALTER TABLE 添加 UNIQUE 列，改为单独创建唯一索引 */
    private void ensureIdempotencyIndex() {
        jdbcTemplate.execute("CREATE UNIQUE INDEX IF NOT EXISTS idx_orders_idempotency_key ON orders(idempotency_key)");
    }

    private void seedTablesIfNeeded() {
        if (!tableSessionRepository.findAll().isEmpty()) return;

        for (int i = 1; i <= 10; i++) {
            TableSession t = new TableSession();
            t.setTableNo(i);
            t.setToken(UUID.randomUUID().toString().replace("-", ""));
            tableSessionRepository.save(t);
        }
    }

    private void seedDishesIfNeeded() {
        if (!dishRepository.findAll().isEmpty()) return;

        // Seed with demo dishes (images are optional; admin can upload later).
        List<Dish> dishes = List.of(
                demoDish("宫保鸡丁", "花生香辣风味", new BigDecimal("28.00"), new BigDecimal("42.00"), DishCategory.RECOMMEND),
                demoDish("麻婆豆腐", "嫩豆腐搭配经典麻辣酱", new BigDecimal("22.00"), new BigDecimal("33.00"), DishCategory.HOT),
                demoDish("番茄牛腩", "慢炖牛腩，浓郁番茄香", new BigDecimal("45.00"), new BigDecimal("67.50"), DishCategory.RECOMMEND),
                demoDish("青椒肉丝", "青椒清香，肉丝入味", new BigDecimal("26.00"), new BigDecimal("39.00"), DishCategory.HOT),
                demoDish("蛋炒饭", "粒粒分明，香气扑鼻", new BigDecimal("18.00"), new BigDecimal("27.00"), DishCategory.STAPLE),
                demoDish("鲜榨橙汁", "清爽果香，自制冰镇", new BigDecimal("16.00"), new BigDecimal("24.00"), DishCategory.DRINK),
                demoDish("焦糖布丁", "香甜细腻，冰爽口感", new BigDecimal("20.00"), new BigDecimal("30.00"), DishCategory.DESSERT),
                demoDish("冰美式", "清爽提神，微苦回甘", new BigDecimal("18.00"), new BigDecimal("27.00"), DishCategory.DRINK)
        );

        dishRepository.saveAll(dishes);
    }

    /** 历史数据回填：旧版本没有大份价格字段，按原 1.5 倍规则补齐一次 */
    private void backfillLargePrices() {
        for (Dish d : dishRepository.findAll()) {
            if (d.getLargePrice() != null) continue;
            if (d.getPortionOption() == DishPortionOption.SMALL_ONLY) continue;
            if (d.getPrice() == null) continue;
            d.setLargePrice(d.getPrice().multiply(new BigDecimal("1.5")));
            dishRepository.save(d);
        }
    }

    private Dish demoDish(String name, String desc, BigDecimal price, BigDecimal largePrice, DishCategory category) {
        Dish d = new Dish();
        d.setName(name);
        d.setDescription(desc);
        d.setPrice(price);
        d.setLargePrice(largePrice);
        d.setAvailable(true);
        d.setCategory(category);
        d.setImageFilename(null);
        return d;
    }
}

