# 好美味餐厅点餐系统

[![CI](https://github.com/zlx16/restaurant-ordering-system/actions/workflows/ci.yml/badge.svg)](https://github.com/zlx16/restaurant-ordering-system/actions/workflows/ci.yml)

面向餐厅堂食场景的扫码点餐系统，包含顾客端 H5、后台管理 Web 与实时订单通知。顾客扫码进入桌台后自助点餐、模拟支付；商家可管理菜品与桌台、查看经营统计，并在订单历史中完成筛选、批量处理、小票查看与导出。

## 在线演示

> 以下地址由本机临时隧道提供，仅在演示进程运行期间有效，可能随时失效；长期访问请参考文末 Docker 部署章节自行部署。

- 顾客点餐：https://glucose-sponsorship-glen-film.trycloudflare.com/
- 排队取号：https://glucose-sponsorship-glen-film.trycloudflare.com/queue
- 后台管理：https://glucose-sponsorship-glen-film.trycloudflare.com/admin
- 后厨看板：https://glucose-sponsorship-glen-film.trycloudflare.com/admin/kds
- 排队叫号：https://glucose-sponsorship-glen-film.trycloudflare.com/admin/queue

后台演示账号请向维护者获取，请勿在演示环境录入真实经营数据。

## 功能特性

### 顾客端（H5）

- 扫描桌台二维码进入，自动解析桌台 token，填写用餐人数后点餐
- 菜品分类、搜索、购物车、大小份规格
- 下单幂等：同一购物车重复提交不会产生重复订单
- 模拟支付流程：开始支付 → 确认成功 / 失败 / 取消，订单超时自动置为已超时
- 仅展示本桌进行中的订单，订单状态实时更新
- 支付成功提示与订单小票查看

### 后台管理端（Web）

- 管理员登录 / 退出（JWT 无状态鉴权）
- 桌台总览：空闲 / 用餐中、桌台二维码与重置 token
- 今日经营看板：营业额、已支付订单、总订单、客单价，近 7 天经营趋势
- 订单历史：
  - 按状态、支付状态、关键词（订单号 / 桌号 / 顾客姓名 / 菜品名）、日期范围、排序组合筛选
  - 高级筛选：支付方式、金额区间、人数区间、标签，支持仅看加急
  - 销售报表：菜品销量 TOP、下单时段分布，按当前筛选生成并可导出 CSV
  - 支付对账：按支付方式汇总已收、退款与净收入，支持导出对账 CSV
  - 状态快捷标签与各状态订单数，一键切换筛选
  - 今天 / 近 7 天 / 近 30 天快捷筛选，筛选与分页状态同步到 URL，并记住最近一次筛选
  - 自定义筛选视图：将当前筛选保存为命名视图，支持一键切换与删除
  - 筛选汇总（营业额、已支付单数、总单数、客单价）
  - 表头点击排序、首页 / 末页 / 页码跳转、每页条数切换
  - 单笔与批量「开始制作 / 完成 / 取消」，取消可填写原因，逐笔容错并汇总结果
  - 记录订单处理人，详情、小票与导出均可追溯
  - 支持「全选当前筛选结果」跨页批量处理未完成订单
  - 订单详情：菜品小计、合计、顾客备注、支付信息，以及下单 / 支付完成 / 完成时间线
  - 操作审计日志：状态变更、退款、标签、归档等操作按时间倒序留痕，记录操作人
  - 顾客消费档案：按顾客姓名聚合订单数、已支付单数、消费总额、客单价与常点菜品 TOP
  - 小票查看、单张打印与勾选订单批量打印，门店名称 / 地址 / 电话 / 页脚与是否打印明细可配置
  - 已支付订单支持退款与部分退款，记录退款金额、原因、操作人，展示可退余额与退款记录
  - 已完成 / 已取消订单可归档与恢复，列表可切换未归档 / 已归档 / 全部
  - 订单标签与加急：单笔编辑、批量追加标签、批量加急，加急订单优先展示
  - 新订单提示音与桌面通知，可在页面一键开关
  - CSV 导出（流式写出，带 BOM，Excel 直接打开不乱码），支持仅导出勾选订单与自定义导出字段
  - WebSocket 实时刷新，适配移动端布局
- 后厨看板：待制作 / 制作中双列队列，催菜、开始制作、出餐，菜品一键沽清，桌台并桌 / 转台
- 账号与角色：多管理员账号、店长 / 收银 / 后厨角色、登录失败锁定与登录日志
- 会员档案：下单可填手机号，支付成功后自动建档，累计消费金额、订单数与积分（1 元 = 1 积分）
- 发票信息：下单可选填发票抬头与税号，随订单保存并在后台详情、小票与导出中展示
- 排队叫号：顾客在 `/queue` 取号并查看进度，后台 `/admin/queue` 叫号、入座、取消，自动轮询刷新
- 营销：优惠券（满减 / 折扣、有效期与发放量），会员积分抵扣（100 积分 = 1 元，最多抵订单金额 50%）
- 经营报表：按日 / 月汇总营业额、退款、成本与毛利，支持 Excel 导出，菜品可维护成本价
- 堂食流程：按明细数量拆单、预结单打印、并桌 / 转台
- 运维能力：SQLite WAL、每日 02:00 自动备份（保留 7 份）与备份管理页、审计日志分页清理、Actuator、Swagger 接口文档
- 菜品管理：新增 / 编辑 / 删除、分类、大小份规格、图片上传、成本价与库存
- 库存联动：菜品库存可选维护，下单原子扣减（并发不超卖），售罄自动沽清，取消或支付超时自动回补
- 工程化：订单查询索引、报表聚合下推、统一错误响应、审计日志独立服务、GitHub Actions 持续集成
- 可观测：Prometheus 指标（`/actuator/prometheus`）、请求 ID 日志、默认时区 Asia/Shanghai、备份完整性校验
- 前后端通过 WebSocket（STOMP / SockJS）实时同步菜单与订单

## 技术栈

| 层 | 技术 |
| --- | --- |
| 后端 | Spring Boot 3.2.5、Spring Security + JWT、Spring Data JPA、SQLite、Flyway、WebSocket（STOMP） |
| 前端 | Vue 3、Vite 5、Pinia、Vue Router、Axios、SockJS + StompJS、qrcode |
| 测试 | JUnit 5、MockMvc、Playwright（Edge） |
| 部署 | Docker 多阶段构建、Nginx、Docker Compose |
| CI | GitHub Actions（后端测试、前端构建、E2E） |

## 目录结构

```text
.
├─ backend/                  # Spring Boot 后端
│  ├─ src/main/java/         # 控制器、服务、实体、仓储、安全、WebSocket
│  ├─ src/main/resources/    # application.yml、Flyway 迁移脚本
│  ├─ src/test/              # 集成测试与单元测试
│  ├─ data/                  # 运行时生成的 SQLite 数据库
│  ├─ uploads/               # 运行时生成的菜品图片
│  ├─ Dockerfile
│  └─ start-backend.cmd      # Windows 启动脚本
├─ frontend/                 # Vue 3 前端
│  ├─ src/pages/             # 顾客端、后台、订单历史、小票页面
│  ├─ e2e/                   # Playwright 端到端测试
│  ├─ Dockerfile
│  └─ nginx.conf
├─ docker-compose.yml
└─ .env.example
```

## 快速开始

### 环境要求

- JDK 17+（推荐 21）
- Node.js 20+ 与 npm
- Windows / macOS / Linux 均可，Windows 脚本为 `.cmd`

### 1. 启动后端（默认 8081）

```powershell
cd backend
# 配置 JWT 密钥与管理员密码（任选其一：环境变量或 application-local.yml）
$env:JWT_SECRET = "at-least-32-bytes-random-secret-key-123456"
$env:ADMIN_USERNAME = "admin"
$env:ADMIN_PASSWORD = "{noop}admin123"   # 生产环境请使用 {bcrypt} 密文
.\start-backend.cmd
```

也可直接使用 Maven Wrapper：

```powershell
cd backend
.\mvnw.cmd spring-boot:run
```

首次启动会自动初始化 10 个桌台与示例菜品，并在 `backend/data/haomei.db` 创建 SQLite 数据库。

### 2. 启动前端（默认 5173）

```powershell
cd frontend
npm ci
npm run dev
```

Vite 已配置代理：`/api`、`/ws` → `http://localhost:8081`。

### 3. 访问

- 顾客端：<http://localhost:5173/>
- 后台端：<http://localhost:5173/admin>

局域网访问使用 `http://<本机IP>:5173/`；手机扫码需与电脑处于同一网络，或配置可公网访问的地址。

## 配置说明

| 配置项 | 环境变量 | 说明 |
| --- | --- | --- |
| `jwt.secret` | `JWT_SECRET` | 必填，至少 32 字节 |
| `jwt.ttlMs` | `JWT_TTL_MS` | Token 有效期，默认 24 小时 |
| `app.admin.username` | `ADMIN_USERNAME` | 管理员用户名，默认 `admin` |
| `app.admin.password` | `ADMIN_PASSWORD` | 支持 `{bcrypt}` 密文或 `{noop}` 明文 |
| `app.site.baseUrl` | `APP_SITE_BASE_URL` | 二维码中的站点地址，留空使用浏览器当前地址 |
| `app.cors.allowedOrigins` | `APP_CORS_ALLOWED_ORIGINS` | 允许的前端来源，逗号分隔 |
| `app.images.storageDir` | `APP_IMAGES_STORAGEDIR` | 菜品图片存储目录，默认 `./uploads/dish-images` |
| `spring.datasource.url` | `SPRING_DATASOURCE_URL` | 默认 `jdbc:sqlite:./data/haomei.db` |

本地开发可将配置写入 `backend/application-local.yml`（已在 `.gitignore` 中忽略），避免把密钥提交到仓库。

## Docker 部署

### 方式一：单容器（推荐用于云平台，含免费平台）

根目录 `Dockerfile` 会在构建时打包前端，并由 Spring Boot 同时提供页面与 `/api`，只需一个容器和一个端口。

```bash
docker build -t haomei .
docker run -d --name haomei -p 8080:8080 \
  -v haomei-data:/data \
  -e JWT_SECRET=请替换为至少32字节的随机字符串 \
  -e ADMIN_PASSWORD=请替换为后台密码 \
  haomei
```

访问 `http://localhost:8080`。

- 数据（SQLite 与上传图片）都在容器内 `/data`，**必须挂载持久卷**，否则重新部署会丢失。
- 生产配置见 `backend/src/main/resources/application-prod.yml`，支持 `PORT`、`DB_PATH`、`IMAGE_DIR` 环境变量。
- 平台部署时：选择 Dockerfile 构建，暴露端口 8080，挂载 Volume 到 `/data`，配置 `JWT_SECRET`、`ADMIN_PASSWORD`。
- 注意：部分免费平台（如 Render 免费实例）不提供持久盘，数据会在重启/重新部署后重置，适合演示，不适合正式经营。

### 方式二：双容器（自建服务器）

```bash
cp .env.example .env
# 编辑 .env：修改 JWT_SECRET、ADMIN_PASSWORD、APP_SITE_BASE_URL、APP_CORS_ALLOWED_ORIGINS
docker compose up -d --build
```

- 前端 Nginx 监听 `${HTTP_PORT:-8080}`，反向代理 `/api` 与 `/ws` 到后端
- 后端数据持久化在宿主机 `./data`，包含 SQLite 数据库与上传图片
- 建议定期备份 `./data` 目录

## 测试与 CI

```powershell
# 后端：集成测试 + 单元测试
cd backend
.\mvnw.cmd test

# 前端：生产构建
cd frontend
npm run build

# E2E（需要后端已在 8081 启动，本机安装 Edge）
cd frontend
npx playwright test
```

CI 位于 `.github/workflows/ci.yml`，包含三个任务：后端测试、前端构建、Windows 环境下的 Playwright E2E。

## 关键接口

### 公共接口

- `GET /api/tables/resolve?token=...` 解析桌台
- `GET /api/dishes` 菜品列表
- `POST /api/orders` 创建订单（支持 `Idempotency-Key`；可选 `couponCode`、`usePoints`、`invoiceTitle`、`invoiceTaxNo`）
- `GET /api/orders?tableToken=...` 本桌订单
- `POST /api/orders/{id}/pay/start` 开始支付
- `POST /api/orders/{id}/pay/confirm` 确认支付
- `POST /api/orders/{id}/pay/cancel` 取消支付
- `GET /api/orders/{id}/receipt?tableToken=...` 顾客小票
- `GET /api/tables/bill?tableToken=...` / `POST /api/tables/bill/pay` 桌台合并结账
- `POST /api/queue` 取号、`GET /api/queue/{id}` 查询排队状态（公开）

### 管理接口（需 `Authorization: Bearer <token>`）

- `POST /api/admin/login` 登录（返回角色与显示名称，连续失败 5 次锁定 15 分钟）
- `GET /api/admin/users`、`POST /api/admin/users`、`PATCH /api/admin/users/{id}`、`DELETE /api/admin/users/{id}` 账号管理（仅店长）
- `GET /api/admin/login-logs` 最近登录日志（仅店长）
- `GET /api/admin/tables`、`POST /api/admin/tables/{tableNo}/regenerate-token` 桌台管理
- `GET /api/admin/dishes`、`POST /api/admin/dishes/{id}/image` 菜品与图片
- `GET /api/admin/orders` 订单分页查询（`status`、`paymentStatus`、`keyword`、`from`、`to`、`sort`、`archived`、`paymentMethod`、`minAmount`、`maxAmount`、`minDiners`、`maxDiners`、`tag`、`urgent`、`page`、`size`）
- `GET /api/admin/orders/report` 销售报表（菜品销量、时段分布）
- `GET /api/admin/orders/reconciliation` 支付对账汇总
- `GET /api/admin/orders/tags` 标签列表
- `PATCH /api/admin/orders/{id}/tags`、`POST /api/admin/orders/tags/batch` 单笔与批量标签 / 加急
- `GET /api/admin/orders/summary` 筛选汇总
- `GET /api/admin/orders/status-counts` 各状态订单数
- `GET /api/admin/orders/export` CSV 导出（流式，支持 `ids` 指定订单、`fields` 选择导出列）
- `GET /api/admin/orders/{id}/audit` 订单操作审计日志
- `GET /api/admin/orders/audit-logs`、`DELETE /api/admin/orders/audit-logs?before=` 审计日志分页查询与清理
- `GET /api/admin/orders/customer-profile?name=` 顾客消费档案
- `GET /api/admin/orders/kds` 后厨看板（待制作 / 制作中）
- `POST /api/admin/orders/table-transfer` 桌台并桌 / 转台
- `POST /api/admin/orders/{id}/split` 拆单（按明细数量拆出新订单）
- `GET /api/admin/orders/{id}/prebill` 预结单
- `GET /api/admin/coupons`、`POST /api/admin/coupons`、`PUT /api/admin/coupons/{id}`、`DELETE /api/admin/coupons/{id}` 优惠券管理（仅店长）
- `GET /api/admin/queue`、`POST /api/admin/queue/{id}/call|seat|cancel` 排队叫号（店长 / 收银）
- `GET /api/members/points?phone=` 顾客积分查询
- `GET /api/admin/reports/business?granularity=day|month&from=&to=` 经营报表（营业额 / 退款 / 成本 / 毛利）
- `GET /api/admin/reports/business/export` 经营报表 Excel 导出
- `GET /api/admin/system/backups`、`POST /api/admin/system/backups`、`GET /api/admin/system/backups/{name}`、`GET /api/admin/system/backups/{name}/verify` 备份列表 / 手动备份 / 下载 / 完整性校验
- `GET /api/admin/dishes/low-stock?threshold=5` 库存预警
- `GET /swagger-ui.html` OpenAPI 接口文档
- `PATCH /api/admin/dishes/{id}/availability` 菜品沽清 / 恢复
- `GET /api/admin/customers?keyword=&page=&size=` 会员档案列表
- `GET /api/admin/system/backup` 下载数据库备份（仅店长）
- `GET /actuator/health` 健康检查
- `GET /api/admin/orders/actionable-ids` 当前筛选下可批量操作的订单 ID
- `GET /api/admin/orders/{id}/receipt` 管理员查看小票
- `PATCH /api/admin/orders/{id}/status` 订单状态流转
- `POST /api/admin/orders/archive` 批量归档 / 恢复（`ids` 或筛选条件）
- `GET /api/admin/orders/{id}/refunds`、`POST /api/admin/orders/{id}/refunds` 退款记录与发起退款
- `GET /api/admin/settings/store`、`PUT /api/admin/settings/store` 门店小票设置
- `GET /api/admin/stats/today`、`GET /api/admin/stats/range?from=&to=` 经营统计

## 安全说明

- 管理端使用 JWT 无状态鉴权，仅携带 token 访问 `/api/admin/**`；前端会提前清理过期 token
- 角色权限细化：优惠券 / 账号 / 系统维护仅店长，报表 / 退款 / 导出 / 会员限店长与收银，后厨仅可操作看板与沽清
- 统一错误响应：`code`（如 VALIDATION_ERROR、RATE_LIMITED）+ `message` + `timestamp` + 字段 `errors`
- 顾客端接口不携带管理 token，避免过期 token 影响点餐
- CORS 白名单限制来源；下单接口有频率限制
- 管理员密码支持 BCrypt 密文，生产环境务必通过环境变量注入
- 菜品图片上传校验文件类型与大小

## 常见问题

- **前端提示 `host is not allowed`**：确认 `frontend/vite.config.js` 中 `server.allowedHosts` 配置，修改后重启前端。
- **8081 端口被占用**：关闭占用进程，或修改 `server.port` 与 Vite 代理目标。
- **手机扫码打不开**：本地需同一 Wi-Fi；跨网络请使用部署域名或内网穿透地址。
- **SQLite 写锁超时**：高并发写场景建议切换 PostgreSQL（Flyway 迁移与 JPA 配置已就绪）。
- **后台登录失败**：确认后端已启动，且 `ADMIN_USERNAME` / `ADMIN_PASSWORD` 与当前配置一致。

---

如新增业务功能，请同步更新本 README 与相关接口文档。
