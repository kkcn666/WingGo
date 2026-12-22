## 结构迁移版本

在项目根目录执行以下命令。
# 翼递 WingGo 校园无人机外卖配送系统

## 环境与启动
Java 17 或 21（目标 17），Maven 3.9，Node.js 24，MySQL Community 8.0，Redis 7.2，Nginx。使用独立教学环境，禁止接入生产数据。
1. 在空白 MySQL 实例依序导入 database/schema.sql、database/seed.sql。脚本会删除重建业务表，已有数据先备份。给应用账号授予 winggo 库所需权限。启动本机 Redis 7.2。
2. 设置环境变量 WINGGO_DB_USER、WINGGO_DB_PASSWORD、WINGGO_JWT_SECRET（至少32字节随机值）。默认地址 127.0.0.1，MySQL 3306、Redis 6379。可设置 WINGGO_DB_PORT 和 WINGGO_REDIS_PORT。
3. 源码根执行 mvn -DskipTests package，然后 java -jar winggo-server/system-provider/target/winggo-server.jar。可部署包直接执行 java -jar winggo-server.jar。默认 8080。访问 http://127.0.0.1:8080/api/v1/health 同时检查 database、redis。
4. 源码版进入 winggo-pc-web 和 winggo-mobile-web 各运行 npm ci、npm run dev。分别访问 5173 和 5174。若使用 scripts/backend-run.ps1，其演示默认端口是8081、数据库3307，须相应设置 VITE_API_TARGET。-SkipBuild 仅复用新模块产物。
5. 生产构建在两个前端目录分别 npm run build。PC 的 dist 内容放入 www，H5 的 dist 内容放入 www/m。可部署包已包含 www。将 www 放入 /var/www/winggo/，按 deploy/nginx.conf 配置站点并检查 nginx -t。入口为 / 与 /m/，反代 /api/，默认上游8080。
6. 在本机演示登录页选择 admin、merchant1 或 customer1 并一键填入。消费者下单，商家接单出餐，管理员选择候选、派单并按界面推进，消费者确认收货和评价。演示数据和口令仅限隔离教学环境。
## 验证
源码根执行 python scripts/verify_routes.py。执行 mvn "-Dtest=*UnitTest" "-Dsurefire.failIfNoSpecifiedTests=false" test。移动端运行 npm test，PC 运行 node qa/marginSort.mjs。全量 mvn test 需独立空库 winggo_test 及 Redis DB15，测试会重建数据。设置 WINGGO_TEST_DB_PORT、WINGGO_TEST_DB_USER、WINGGO_TEST_DB_PASSWORD 和 WINGGO_TEST_REDIS_PORT 后再运行。

# 工程目录迁移与配置清单
参照 [siam-server](https://github.com/siam1026/siam-server/tree/1f4da055242143b7e0b24c263e66eb12942c6d5a) 的 Maven 聚合、模型和提供方划分，仅借鉴结构。
|参照目录|WingGo 落点|职责|
|---|---|---|
|pom.xml|根 pom.xml、winggo-server/pom.xml|根聚合与统一版本|
|siam-common|winggo-common|18 个公共 Java 文件，原 common 中 Web 异常处理器分出|
|siam-system/system-api|system-api|46 个 Java 文件，dto、vo、entity，依赖校验及持久化注解|
|siam-system/system-provider|system-provider|64 个主源码文件，含应用入口、service、mapper、config、security、controller|
|controller/admin、merchant、member|controller/admin、merchant、customer|按调用方分组；另设 shared 及 support 处理公共和异常入口|
|vue-siam-admin、vue-siam-shop|winggo-pc-web/src/views/admin、merchant|共用角色登录和 UI，不重复打包|
|uniapp-siam-user|winggo-mobile-web|保留独立 Vue H5，生产路径 /m/|
|bin、doc|scripts、deploy、提交文件|构建、运维、课程交付隔离|
旧 winggo-server/src 下的资源和测试移入 system-provider/src。测试夹具由模块目录向上两层找 database。启动脚本改为优先显式工具配置、兼容 JAVA_HOME 和 PATH，默认重新构建以避免旧包。原 winggo-server/target 下旧 jar 不作为新版交付。未引入独立监控服务和微信支付。旧版说明、图源及历史日志仅用于追溯，运行路径按本文件。

## 以下为原版归档记录（旧路径与哈希仅供历史对照）

# 翼递 WingGo · 后端（winggo-server）

> 无人机外卖配送接单平台「翼递 WingGo」的后端服务：Java 17 + Spring Boot 3.2.12 + MyBatis-Plus 3.5.7 + MySQL 8 + Redis + JWT + BCrypt。
>
> 接口与数据契约以 [`../docs/接口与数据契约.md`](../docs/接口与数据契约.md) 为准；实现口径补充见 [`../docs/变更说明.md`](../docs/变更说明.md) 的 CHG-002 / CHG-003；真实测试记录见 [`TEST_RESULTS.md`](TEST_RESULTS.md)。

---

## 1. 技术栈与版本

| 组件 | 版本 / 选型 |
|---|---|
| JDK | Java 17（`maven.compiler.release=17`；本机 JDK 17.0.21.1） |
| 构建 | Maven 3.9.9；`spring-boot-starter-parent 3.2.12` |
| Web / 校验 | Spring Web、Spring Validation（`jakarta.validation`） |
| 持久层 | MyBatis-Plus 3.5.7（`mybatis-plus-spring-boot3-starter`）+ MySQL Connector/J；不使用 JPA/Hibernate |
| 缓存 / 锁 | Spring Data Redis（Lettuce）、`StringRedisTemplate`、Redis `SET NX PX` 短锁 + Lua 释放 |
| 认证 | jjwt 0.12.6（HS256）；`spring-security-crypto` BCrypt（**未引入 Spring Security 过滤链**，自定义 `HandlerInterceptor` + `@RequireRole`） |
| 工具 | Lombok（编译期 getter/setter）、Jackson（`yyyy-MM-dd HH:mm:ss`、Asia/Shanghai） |
| 测试 | JUnit 5、Spring Boot Test、真实 HTTP（`java.net.http.HttpClient`，随机端口）、真实 MySQL `winggo_test`、真实 Redis |
| 构建产物 | `target/winggo-server.jar`（可执行 fat jar，40,213,467 B；最终构建 2026-12-20 20:45:58，SHA-256 `9E8E7FB6BEEA28DBE8033E193176FE5296FC88D12CE52E51083F1BF2971D8F47`） |

无任何付费/云服务、真实地图、真实支付或飞控依赖；轨迹/电量/位置/送达时间均为教学模拟。

---

## 2. 目录结构

```
winggo-server/
├─ pom.xml
├─ README.md / TEST_RESULTS.md
├─ .gitignore                     # target/、.m2repo/、*.log、application-local.yml 等
├─ src/main/resources/
│  ├─ application.yml             # 默认配置（敏感值全部 env 占位，不含真实密钥）
│  └─ application-local.yml.example  # 本机开发样例（含本地演示口令，禁止用于生产）
├─ src/main/java/com/winggo/
│  ├─ WingGoApplication.java
│  ├─ common/        Result、PageResult、ErrorCode、BusinessException、GlobalExceptionHandler、
│  │                 ApiErrorController、UserContext/UserPrincipal、TimeUtil、NumUtil、
│  │                 OrderRules、PageUtils；enums/（OrderStatus、DroneStatus、TaskStatus…）
│  ├─ config/        WinggoProperties(@ConfigurationProperties)、JacksonConfig、MybatisPlusConfig、WebConfig
│  ├─ security/      JwtService、AuthInterceptor、@RequireRole、@PublicAccess
│  ├─ entity/        13 张业务表实体（SysUser、ConsumerAddress、Merchant、DishCategory、Dish、
│  │                 DroneNest、Drone、OrderEntity、OrderItem、DeliveryTask、TracePoint、Review、
│  │                 DeliveryException、StatusTransitionLog）
│  ├─ mapper/        MyBatis-Plus BaseMapper + StatsMapper（看板聚合 SQL）+ row/
│  ├─ dto/           AuthDtos、AddressDtos、MerchantDtos、DishDtos、OrderDtos、FleetDtos
│  ├─ vo/            所有响应 VO（UserVO、MerchantVO、DishVO、OrderDetailVO、TrackingVO、
│  │                 CandidateVO/CandidateListVO、DispatchResultVO、DashboardVO 等）
│  ├─ service/       AuthService、AddressService、MerchantService、DishService、ReviewService、
│  │                 FleetService、DashboardService、OrderService、DeliveryFlowService（集中状态机+派单）、
│  │                 CandidateCalculator、EnergyMath、RouteBuilder、CacheService、RedisLockService、RedisAvailabilityGuard
│  └─ controller/    18 个业务 Controller，共 71 个接口（A-01～I-01 全量；另有 common/ApiErrorController 统一 /error 兜底）
└─ src/test/
   ├─ resources/application-test.yml   # test profile：winggo_test + 独立测试 JWT secret
   └─ java/com/winggo/                 # 6 个测试类（44 tests）+ support/（BaseApiTest、DatabaseFixture）
```

代码含中文 Javadoc/注释；Controller 只做参数接收与编排，业务与状态迁移在 Service 中完成。

---

## 3. 环境要求

- JDK 17、Maven 3.9+；
- MySQL 8.0（本机 `127.0.0.1:3307`，演示库 `winggo`、测试库 `winggo_test`；本机账号 `winggo / WingGoDb@2026`，**仅本地演示，生产必须用环境变量覆盖**）；
- Redis 7.2+ 协议兼容（本机 WSL Redis 8.0.2，`127.0.0.1:6379`，无密码）；
- 可选：Node.js 20+（运行 `../scripts/lead-e2e.mjs`、`../scripts/oracle_dispatch.py` 的准备工作）。

> Redis 不可用时后端设计为可降级运行（健康检查 200/UP、缓存/锁回退数据库），但**依赖 Redis 缓存/锁断言的测试**（如看板 TTL、缓存失效、并发锁）需 Redis 可达。本机 WSL 空闲会停 Redis：跑测试前可执行
> `wsl -d Debian -- sh -lc "redis-cli ping >/dev/null 2>&1 || redis-server --daemonize yes; exec sleep 86400"` 保持 WSL 存活。

---

## 4. 配置与环境变量

`application.yml` 的敏感值均为环境变量占位，**JWT 密钥无默认值**（缺失或不足 32 字节时启动失败并给出明确提示）。本地开发可复制 `application-local.yml.example` 为 `application-local.yml`（已在 `.gitignore`），以 `--spring.profiles.active=local` 启动。

| 环境变量 | 默认值（application.yml） | 说明 |
|---|---|---|
| `WINGGO_SERVER_PORT` | `8080` | 服务端口；本机 8080 被占，使用 `--server.port=8081` |
| `WINGGO_DB_HOST` / `WINGGO_DB_PORT` | `127.0.0.1` / `3306` | MySQL 地址；本机为 3307 |
| `WINGGO_DB_NAME` | `winggo` | 演示库；测试 profile 用 `WINGGO_TEST_DB_NAME=winggo_test` |
| `WINGGO_DB_USER` / `WINGGO_DB_PASSWORD` | `winggo` / 空 | 密码必须注入（`application.yml` 不写默认密码；`application-local.yml.example` 为本机演示值） |
| `WINGGO_REDIS_HOST` / `WINGGO_REDIS_PORT` | `127.0.0.1` / `6379` | Redis 地址 |
| `WINGGO_REDIS_PASSWORD` / `WINGGO_REDIS_DATABASE` | 空 / `0` | Redis 认证/库号 |
| `WINGGO_JWT_SECRET` | **无默认，必填** | HS256 签名密钥，≥32 字节随机值；缺失/过短启动失败。本地演示可用 `winggo-local-demo-only-jwt-secret-please-replace-with-random-32bytes-2026`（仅演示） |
| `WINGGO_JWT_EXPIRE_MINUTES` | `720` | Token 有效期（分钟） |
| `WINGGO_TOMCAT_BASEDIR` | `./target/tomcat` | Tomcat 工作目录（避开受限环境 %TEMP%，普通环境保持默认即可） |
| `WINGGO_REDIS_FAILURE_BACKOFF_MS` | `3000` | Redis 访问失败后的快速降级退避窗口（毫秒）：窗口内直接查库/跳过缓存与派单锁，不再逐请求等 Redis 超时；窗口后自动重试，成功即清理降级期间可能遗留的旧缓存 |
| 测试专用：`WINGGO_TEST_DB_HOST/PORT/NAME/USER/PASSWORD` | `127.0.0.1` / `3307` / `winggo_test` / `winggo` / `WingGoDb@2026` | `application-test.yml`，仅测试 profile |
| 测试专用：`WINGGO_TEST_REDIS_HOST/PORT` | `127.0.0.1` / `6379` | 降级测试会以 `spring.data.redis.port=6399` 覆盖为不可达端口 |
| 测试专用：`WINGGO_TEST_REDIS_DATABASE` | `15` | 测试独占 Redis 逻辑库 15，避免与 8081 演示实例（DB 0）共用 `winggo:*` 键而互相污染 |
| 测试专用：`WINGGO_TEST_JWT_SECRET` | 内置测试专用长随机值 | 与任何本地/生产密钥无关 |

派单/耗电阈值与缓存 TTL 在 `application.yml` 的 `winggo.dispatch.*` / `winggo.cache.*`（**不硬编码于代码**），可通过 `application-local.yml` 或命令行 `--winggo.dispatch.energy-per-100-units=...` 覆盖：

```yaml
winggo:
  dispatch:
    energy-per-100-units: 2.5     # 每 100 归一化坐标单位耗电 %
    takeoff-energy-percent: 2.0   # 固定起飞耗电 %
    landing-energy-percent: 1.5   # 固定降落耗电 %
    safety-margin-percent: 8.0    # 安全余量 %
    charging-target-percent: 100.0
    lock-ttl-ms: 5000             # 派单 Redis 短锁 TTL
  cache:
    order-detail-ttl-seconds: 30
    drone-realtime-ttl-seconds: 120
    dashboard-ttl-seconds: 30
```

> `drone.energy_per_100_units` 仅为档案/展示参数，**不参与**派单资格判定与扣电（统一用全局配置）。

---

## 5. 初始化数据库

```powershell
# 方式一（推荐；lead 提供，已含 UTF-8 BOM，PowerShell 5.1/7 均可）
powershell -NoProfile -ExecutionPolicy Bypass -File scripts\reset-demo-db.ps1
# 等价于依次执行 database\schema.sql 与 database\seed.sql（重建 winggo 全部业务表并载入演示数据）
```

- `winggo_test` 库由测试自动建表/载入 seed（`DatabaseFixture` 读取 `../database/schema.sql`/`seed.sql`，只允许 catalog=`winggo_test`，**不碰 winggo**）；只需保证 `winggo_test` 数据库已存在。
- 演示账号（口令统一 `WingGo@2026`，库内为 BCrypt 哈希）：`admin` / `merchant1` / `merchant2` / `customer1` / `customer2`（可用手机号登录：`13900000000` 等）。
- 演示数据：17 单、7 架无人机、3 个机巢、3 条评价；READY 订单 3/4/5/6。

---

## 6. 构建、测试与启动

### 6.1 本机快捷脚本（自动设置 JDK17、Maven、临时目录、测试库默认值）

```powershell
# 运行全部测试（可加 -Clean；可加 -TestPattern "DispatchDeliveryIntegrationTest"）
powershell -ExecutionPolicy Bypass -File scripts\backend-test.ps1 -Clean
# 构建（如无 jar）+ 启动：默认 8081，使用本机演示库 winggo / 本地演示 JWT secret（可用环境变量覆盖）
powershell -ExecutionPolicy Bypass -File scripts\backend-run.ps1 -Port 8081
```

脚本中的本机演示默认值（`127.0.0.1:3307`、`winggo/WingGoDb@2026`、本地演示 JWT secret）**仅供本机演示**；生产/其他环境请通过环境变量覆盖。

### 6.2 手工命令（本机，`workdir=winggo-server`）

```powershell
$env:JAVA_HOME='<workspace>\tools\jdk17\jdk-17.0.21.1+2'
$env:Path="$env:JAVA_HOME\bin;$env:Path"
$mvn='<workspace>\tools\maven\apache-maven-3.9.9\bin\mvn.cmd'
$repo='<workspace>\winggo\winggo-server\.m2repo'   # 本机 Java 无法写 ~/.m2，故本地仓库放项目内（已 .gitignore）

# 测试（自动重建 winggo_test；要求 MySQL 3307、Redis 6379 可用；测试使用 Redis 逻辑库 15）
& $mvn -B -ntp -o "-Dmaven.repo.local=$repo" test

# 打包（含测试）→ target\winggo-server.jar
& $mvn -B -ntp -o "-Dmaven.repo.local=$repo" package
# 仅打包跳过测试：& $mvn ... -DskipTests package
```

> 普通机器（Java 可写 `~/.m2` 与 `%TEMP%`）不需要 `-Dmaven.repo.local` 与 `WINGGO_TOMCAT_BASEDIR`，直接 `mvn test` / `mvn package` 即可。
> 本机 surefire 已配置 `-Djava.io.tmpdir=${project.build.directory}`，Tomcat 使用 `server.tomcat.basedir`，裸 `mvn test` 也可运行（可能有 surefire 临时目录回退告警，不影响结果）；用 `backend-test.ps1` 可消除告警。

### 6.3 启动（本机 8081）

```powershell
$env:WINGGO_JWT_SECRET='winggo-local-demo-only-jwt-secret-please-replace-with-random-32bytes-2026'
$env:WINGGO_DB_HOST='127.0.0.1'; $env:WINGGO_DB_PORT='3307'; $env:WINGGO_DB_NAME='winggo'
$env:WINGGO_DB_USER='winggo'; $env:WINGGO_DB_PASSWORD='WingGoDb@2026'
$env:WINGGO_REDIS_HOST='127.0.0.1'; $env:WINGGO_REDIS_PORT='6379'
# 本机受限环境附加：-Djava.io.tmpdir=<winggo-server>\target\tmp 与 WINGGO_TOMCAT_BASEDIR=<winggo-server>\target\tomcat（backend-run.ps1 已处理）
& "$env:JAVA_HOME\bin\java.exe" -Dfile.encoding=UTF-8 -Duser.timezone=Asia/Shanghai -jar target\winggo-server.jar --server.port=8081
```

验证：

```powershell
curl.exe -s http://127.0.0.1:8081/api/v1/health
# {"code":0,"message":"success","data":{"service":"winggo-server","status":"UP","time":"...","database":"UP","redis":"UP"},"timestamp":"..."}

$login = Invoke-RestMethod -Method Post -Uri http://127.0.0.1:8081/api/v1/auth/login -ContentType 'application/json' -Body '{"account":"admin","password":"WingGo@2026"}'
Invoke-RestMethod -Uri http://127.0.0.1:8081/api/v1/admin/dashboard/overview -Headers @{Authorization="Bearer $($login.data.token)"}
```

接口前缀：`server.servlet.context-path=/api` + Controller `/v1/...` = **`/api/v1`**。默认端口 `8080`，本机用 `--server.port=8081`。

---

## 7. 统一响应、认证与权限

- 统一响应：`{"code":0,"message":"success","data":<T>,"timestamp":"yyyy-MM-dd HH:mm:ss"}`；失败 HTTP 400/401/403/404/405/409/500，仍为同一结构，`data` 可带明细（如无候选的 `DispatchFailureVO`、60004 的候选判定），**不泄露堆栈/SQL**。
- 分页：`{items,total,page,size,pages}`；`page>=1`、`1<=size<=100`，默认 `1/10`；非法分页/枚举 → 400/10001。
- 认证：`Authorization: Bearer <token>`；JWT HS256，claims `sub=userId, role, username, exp`，密钥/过期时间来自环境变量。未带 Token 401/20000、无效 20001、过期 20002、账号或密码错误 20003、停用 20004。
- 角色：`ADMIN` / `MERCHANT` / `CUSTOMER`；`@RequireRole` 拦截器按**数据库当前用户角色**判定（不信任 Token 里的 role/前端传值），因此入驻审核通过后旧 Token 立即生效。角色不符 403/30002；数据越权 403/30001；`/merchant/**` 除 `profile` 外要求商家 APPROVED（否则 403/40001）；`GET /merchant/profile` 允许所有 MERCHANT，`PUT /merchant/profile` 仅 APPROVED。
- 错误码分段（完整表见契约 §4 与 `ErrorCode.java`，共 70 个）：10xxx 通用（含新增 `10002 API_NOT_FOUND`）、20xxx 认证、30xxx 权限、40xxx 商家/菜品（含 `40016`、`10002` 由 CHG-002/003 补充）、41xxx 地址、50xxx 订单、60xxx 派单、70xxx 机队（含新增 `70006 NEST_CAPACITY_TOO_SMALL`）、80xxx 配送、90xxx 评价。
- 未知路径 → 404/10002；方法不允许 → 405/10005；坏 JSON → 400/10006；容器级错误由 `ApiErrorController` 也转统一结构。

---

## 8. 接口总览（71 个接口，完整字段见契约 §5）

| 编号组 | 路径 | 说明 |
|---|---|---|
| A-01 | `GET /health` | 健康检查（公开；Redis DOWN 仍 200/UP） |
| A-02～A-06 | `/auth/register`、`/auth/login`、`/auth/me`、`/auth/password`、`/auth/logout` | 注册（仅 CUSTOMER）/登录（用户名或手机号）/当前用户/改密/退出 |
| B-01～B-05 | `/addresses`、`/addresses/{id}`、`/addresses/{id}/default` | 地址 CRUD/设默认（仅本人，≤20 条，默认规则） |
| C-01～C-04 | `/public/merchants`、`/public/merchants/{id}`、`/public/merchants/{id}/menu`、`/public/dishes/{id}` | 公开菜单（仅 APPROVED 商家 + APPROVED+ON_SALE 未删除菜品） |
| D-01/D-02 | `POST /merchant-applications`、`GET /merchant-applications/mine` | 入驻申请（CUSTOMER 或本人有 REJECTED 申请的 MERCHANT；重提更新原记录） |
| D-03～D-05 | `/admin/merchants`、`/admin/merchants/{id}`、`/admin/merchants/{id}/audit` | 管理员商家列表/详情/审核（驳回必填原因；通过升级 owner 角色） |
| D-06/D-07 | `GET/PUT /merchant/profile` | 商家本人资料 |
| D-08～D-11 | `/merchant/categories`、`/merchant/categories/{id}` | 分类 CRUD（重名 40006、跨店 40014、有菜 40007） |
| D-12～D-17 | `/merchant/dishes`、`/merchant/dishes/{id}`、`/merchant/dishes/{id}/status` | 本店菜品分页/详情/新增/编辑/上下架/软删除 |
| D-18～D-20 | `/admin/dishes`、`/admin/dishes/{id}`、`/admin/dishes/{id}/audit` | 管理员菜品列表/详情/审核 |
| D-21/D-22 | `/merchant/reviews`、`/merchant/reviews/summary` | 本店评价分页/评价摘要（均分 2 位、5→1 分布） |
| D-23 | `/admin/reviews` | 管理员评价分页（merchantId/rating 筛选） |
| E-01/E-02 | `POST/GET /orders` | 下单（服务端重算/快照/幂等）、我的订单分页（status/statusGroup） |
| E-03/E-04 | `GET /orders/{id}`、`GET /orders/{id}/tracking` | 订单详情（归属鉴权 + 详情缓存）、追踪（永远读库） |
| E-05～E-07 | `POST /orders/{id}/cancel`、`/confirm`、`/review` | 取消（本人/ADMIN）、确认收货（本人 DELIVERED）、评价（本人 COMPLETED 一次） |
| F-01～F-05 | `/merchant/orders`、`/merchant/orders/stats`、`/merchant/orders/{id}/accept|reject|ready` | 商家订单工作台 |
| G-01 | `GET /admin/orders` | 管理员订单总览（keyword/status/statusGroup（含 DISPATCH_ACTIVE）/merchantId/dateFrom/dateTo） |
| G-02～G-06 | `/admin/dispatch/pending|active`、`/admin/dispatch/orders/{orderId}/candidates|auto|assign` | 待派/进行中队列、候选解释、自动派单、人工选机 |
| G-07 | `POST /admin/orders/{orderId}/delivery/advance` | 手动推进 `{event, remark?}`（5 事件） |
| G-08/G-09 | `POST /admin/orders/{orderId}/exception`、`.../exception/resolve` | 异常登记 / `CLOSE|REOPEN` |
| H-01～H-06 | `/admin/nests`、`/admin/nests/{id}`、`/admin/nests/{id}/status` | 机巢 CRUD/启停/删除保护/容量统计 |
| H-07～H-11 | `/admin/drones`、`/admin/drones/{id}` | 无人机 CRUD/详情（`drone:realtime` 缓存）/运行态保护/删除保护 |
| I-01 | `GET /admin/dashboard/overview` | 数据看板（真实聚合 + 30s Redis 缓存） |

所有请求/响应 DTO 字段名与契约一致；请求体未知字段被忽略（因此 H-10 夹带运行态字段也不会生效）。

---

## 9. 核心业务口径（与契约 / oracle 对齐）

### 9.1 订单状态机与集中迁移

`DeliveryFlowService` 是唯一状态迁移入口；所有写迁移使用 **`WHERE status=?` 条件更新**，受影响行数≠1 → 抛错回滚；同时写 `status_transition_log` 的 **ORDER / DRONE / TASK 三线日志**（时间线只读 `resource_type='ORDER'`）。无自动定时推进（手动推进始终可用）。

| 事件 | 订单 | 无人机 | 任务 | 副作用 |
|---|---|---|---|---|
| 自动/人工派单 | READY→ASSIGNED | STANDBY→LOADING | 新建 LOADING | assignedAt、currentTaskId/currentLoad、轨迹 1–5（至取餐点） |
| `START_DELIVERY` | ASSIGNED→DELIVERING | LOADING→DELIVERING | LOADING→DELIVERING | deliveringAt/startedAt；扣 `takeoff+per100*(rawNP+rawPD)/100`；轨迹 6–9 |
| `BEGIN_LANDING` | DELIVERING 不变 | DELIVERING→LANDING | DELIVERING→LANDING | 扣 `landing`；轨迹 10–11（至收货点） |
| `CONFIRM_DELIVERED` | DELIVERING→DELIVERED | LANDING→RETURNING | LANDING→RETURNING | deliveredAt；无人机载重清零；不追加轨迹 |
| `CONFIRM_RETURNED` | 不变（DELIVERED/COMPLETED） | RETURNING→CHARGING | RETURNING→CHARGING | returnedAt；扣 `per100*rawDN/100`；轨迹 12–16（回机巢） |
| `COMPLETE_CHARGING` | 不变（DELIVERED/COMPLETED） | CHARGING→STANDBY | CHARGING→COMPLETED | completedAt；电量置 100；清空 currentTaskId/currentLoad |

- 合法事件由 `GET /orders/{id}/tracking` 的 `allowedEvents` 给出（无活跃任务为 `[]`）；非法/重复推进 409/80001，条件更新 0 行 409/80002，无活跃任务 409/80003。
- 订单其他迁移：接单 `ORDER_ACCEPTED`、拒单 `ORDER_REJECTED`（原因必填，退款编号）、出餐 `ORDER_READY`、取消 `ORDER_CANCELLED`、确认收货 `ORDER_CONFIRMED`、异常 `ORDER_EXCEPTION`、关闭 `EXCEPTION_CLOSED`、恢复 `ORDER_REOPENED`。
- 取消：WAIT_ACCEPT/ACCEPTED/READY 或 ASSIGNED 且任务/无人机仍 LOADING；ASSIGNED 时同事务订单/任务 CANCELLED、无人机 STANDBY 清空任务与载重；DELIVERING 起 50006。
- 异常：READY（无任务）→ 仅订单 EXCEPTION、可恢复；ASSIGNED/LOADING → 订单+任务 EXCEPTION、无人机立即 STANDBY 释放、可恢复；DELIVERING/LANDING → 订单+任务 EXCEPTION、无人机 RETURNING 安全返航、不可恢复。REOPEN 仅可恢复异常（无人机已释放）；CLOSE → 订单 CANCELLED（模拟退款）、异常 CLOSED、任务 CANCELLED、按需回收无人机。
- 确认收货与返航/充电并行：订单先 COMPLETED 后仍可 `CONFIRM_RETURNED`/`COMPLETE_CHARGING`。

### 9.2 派单硬条件、排序与耗电（契约 §3.3）

- 对**全部无人机**逐机判定：`status=STANDBY`、机巢 `ENABLED`、`battery >= requiredEnergy`、`currentLoad + orderWeight <= maxPayload`。
- 距离：`dNP=dist(N,P)`、`dPD=dist(P,D)`、`dDN=dist(D,N)`（欧氏，坐标 0–1000）；展示字段 `distanceToPickup/outboundDistance/returnDistance = round2(HALF_UP)`。
- 能量（用**未舍入原始距离**，与 `scripts/oracle_dispatch.py` 一致）：`outE=round1(takeoff+per100*(rawNP+rawPD)/100+landing)`、`retE=round1(per100*rawDN/100)`、`required=round1(outE+retE+safety)`。
- 排序：eligible 优先，`distanceToPickup↑ → batteryPercent↓ → id↑`，`rank=1..n`；非 eligible 按 `id↑` 排后且 `rank=null`。
- 无候选：409/60000，`data=DispatchFailureVO`（`success=false, eligibleCount=0, candidates(含逐机 reasons), thresholds, reason`）；订单保持 READY、无人机/任务不变。
- 人工选机 `assign`：仅 `eligible=true` 的 STANDBY 机；不合格 409/60004，`data` 含 `candidate: CandidateVO`、`reasons` 且**平铺候选字段**（顶层 `eligible:false` 等）；候选机不存在 404/60006。
- 幂等：ASSIGNED/DELIVERING/DELIVERED/COMPLETED 且有任务 → 200 `success=true,idempotent=true` 返回原任务（自动/人工一致）；锁被占用时先回读订单，已派则幂等，否则 409/60002；其他非 READY 状态 60001。
- 并发：订单级 Redis 锁 `winggo:lock:dispatch:order:{orderId}`（`SET NX PX 5000`，UUID token；Lua 比对释放；Redis 不可用降级为纯 DB）；同事务条件更新订单、无人机（**先**取得无人机行锁，再插 `delivery_task`，最后绑定 `current_task_id`——避免外键共享锁升级造成 InnoDB 死锁），`active_order_id` 生成列唯一索引兜底；失败统一 409/60003（含数据库死锁/锁等待 `ConcurrencyFailureException`）。
- `assign` 的 `data` 结构见 `DeliveryFlowService.buildAssignFailureData`（`success,orderId,orderNo,droneId,candidate,reasons` + 平铺 CandidateVO 字段）。
- 人工选机仅用于 READY；已派单后的改派、顺路合并、自动定时推进**不实现**（契约允许）。

### 9.3 模拟轨迹与追踪（`RouteBuilder` / `OrderService.getTracking`）

- `buildRoute(nest,pickup,receiver)`：三段线性插值，共 **16 点**：机巢→取餐点 4 等分 5 点、取餐点→收货点 6 等分 7 点（去接缝）、收货点→机巢 5 等分 6 点（去接缝）；kind：`NEST/WAYPOINT/PICKUP/DELIVERY`（第 1、16 点 NEST，第 5 PICKUP，第 11 DELIVERY）。逐点与 seed 任务 2 轨迹对齐（单测覆盖）。
- 轨迹随推进写入：派单 1–5、`START_DELIVERY` 6–9、`BEGIN_LANDING` 10–11、`CONFIRM_RETURNED` 12–16（`CONFIRM_DELIVERED`、`COMPLETE_CHARGING` 不追加）。
- `traveled` 按 `trace_point.seq` 升序、**相邻重复坐标去重**后重编号 1..n（保留起终点同坐标的 NEST）；`currentPosition`=最后一点；`progressPercent=round(traveled/16*100)`；`route` 永远完整 16 点。
- `phase`：无任务→订单状态；活跃任务→任务状态；否则订单为 WAIT_ACCEPT/ACCEPTED/READY→订单状态（覆盖“异常恢复后旧任务为 CANCELLED”的展示）；其余→任务状态（COMPLETED/CANCELLED/EXCEPTION）。
- `estimatedMinutesRemaining`：LOADING 12 / DELIVERING 7 / LANDING 2 / RETURNING 4 / CHARGING 3 / COMPLETED 0；CANCELLED/EXCEPTION/无任务为 null；`estimatedArrivalAt` 仅活跃任务阶段 = now+分钟数（COMPLETED/CANCELLED/EXCEPTION/无任务为 null）；`allowedEvents` 仅活跃任务映射，否则 `[]`。
- 电量扣减：`battery = clamp(round1(battery - delta), 0, 100)`；`START_DELIVERY` delta 不含 landing、不预舍入；`BEGIN_LANDING` 扣 landing；`CONFIRM_RETURNED` 扣返航；`COMPLETE_CHARGING` 置 `charging-target-percent`（100）。

### 9.4 缓存与降级（`CacheService` / `RedisLockService`）

| Redis 键 | 内容 | TTL | 读 / 失效 |
|---|---|---|---|
| `winggo:order:detail:{orderId}` | 订单详情快照（items/timeline/review/drone/task 等） | 30s | E-03 先归属鉴权再读缓存，未命中查库回填；**`availableActions` 每次按当前登录角色/归属重算覆盖，不信任缓存值**；状态迁移/评价后 afterCommit 删除；E-04 tracking 永远读库 |
| `winggo:drone:realtime:{droneId}` | `DroneVO`（H-08 单机详情展示投影） | 120s | H-08 先读缓存；未命中查库回填；无人机/机巢/状态变更 afterCommit 失效；**不参与候选/守卫**（候选与状态一律读 MySQL） |
| `winggo:dashboard:overview` | `DashboardVO` | 30s | I-01 读缓存；未命中真实聚合回填；下单/取消/状态变化/评价外审核/机队变更 afterCommit 失效 |
| `winggo:lock:dispatch:order:{orderId}` | 派单短锁 token | 5s（`lock-ttl-ms`） | `SET NX PX` 获取；Lua 比对 token 释放；Redis 异常→降级放行（DB 条件更新兜底） |

- 所有 Redis 读写均 catch `RuntimeException` 并 WARN，降级查库；JWT 不依赖 Redis；健康检查不因 Redis 失败返回非 200。
- **故障快速降级（性能保护）**：Redis 命令超时 `500ms`、连接 `300ms`；一次失败进入 `WINGGO_REDIS_FAILURE_BACKOFF_MS`（默认 3000ms）退避窗口（`RedisAvailabilityGuard`）：窗口内缓存读=未命中、缓存写/失效=跳过、派单锁=降级放行，订单详情直接读 MySQL，不再每个请求都等满“读超时+回填超时”（旧实现 1.2s+1.2s≈2.4s）；窗口结束自动重试；任一 Redis 调用成功（包括 `/health` 的真实探测）即恢复并清理降级期间可能遗留的 `order:detail / drone:realtime / dashboard` 旧缓存，避免跳过失效后的陈旧读。`/health` **始终真实探测 Redis**，因此仍能及时报告 `redis=DOWN/UP`。实测（最终 jar，Redis 指向不可达 6399）：`GET /orders/8` 首次 217 ms、后续 51–64 ms（修复前每次 ≈2400 ms）；`tracking` 76 ms。
- 缓存失效在**事务提交后**执行（`TransactionSynchronization.afterCommit`），避免“先删缓存后提交”脏回填。`POST .../delivery/advance` 等接口在事务提交返回详情时会把最新详情重新回填缓存（因此操作后缓存键重新存在，但内容为新状态；测试已验证）。
- 看板聚合（`StatsMapper`）：`statusDistribution` 固定 9 项、`fleetStatusDistribution` 固定 6 项（缺省 0）；`orderTrend` 近 7 日含今日升序、缺失补 0（`orderCount` 按 created_at 新单，`completedCount` 为这些单中当前 COMPLETED）；`topMerchants/topDishes` 仅有效订单（排除 CANCELLED/EXCEPTION）；`fleetSummary` 按全部无人机（含停用机巢的待命机）；`averageDeliveryMinutes` 取 COMPLETED/DELIVERED 的 delivering_at→delivered_at 平均（1 位）；空库返回 0/全 0 分布/空 Top 数组；均与 seed 期望一致（17/9/6/2/1、35.3%、437.00、13.9、7/5/65.3/1）。

### 9.5 下单与编号

- `POST /orders`：items 不允许空（50002）/quantity 非 1–99（50011）/跨商家（50004）/菜品不可售或商家未通过（50003）；地址必须属于本人（50005）；按 DB 价格重算金额（忽略前端金额），保存菜品名称/价格/重量快照、取餐点/收货点/收货人快照；`deliveryFee=0.00`；`payStatus=SIMULATED_PAID`、`paymentNo=PAY-<yyyyMMddHHmmss>-<4 位随机>`；初始 WAIT_ACCEPT；同消费者 + 相同 `requestId` → 返回已创建订单（不重复建单/扣款）；同一菜品多行合并数量（合计 ≤99）；累计 `dish.sales_count`。
- `orderNo = WG + yyyyMMdd + 4 位当日序列`（查当日最大单 +1，从 0001 起，冲突重试）；`taskNo = DT + yyyyMMddHHmmss + 4 位随机数字`；`refundNo = REFUND- + yyyyMMddHHmmss + 4 位随机`。
- 取消/拒单/异常关闭写 `cancelReason/cancelledAt/refundNo`（取消原因可空，默认“用户主动取消/管理员取消订单”；拒单原因 1–200 必填；异常关闭 `cancelReason="异常关闭："+remark或异常原因`）。
- 评价：仅本人 COMPLETED 订单且一次；rating 1–5（否则 90002）；`content≤500`；`tags` 最多 5 个、每个 ≤20 字、不能含英文逗号，存 CSV、返回数组；重复 90000、非 COMPLETED 90001；商家评分/摘要动态聚合（不落冗余字段）。
- 取整：距离/坐标 2 位 HALF_UP；能量/电量 1 位 HALF_UP；金额 2 位 HALF_UP；时间统一 `Asia/Shanghai`、`yyyy-MM-dd HH:mm:ss`。

---

## 10. 与契约的关系、偏差与已知限制

- 接口/字段/状态/错误码以契约 v1.2（含 CHG-001～CHG-004）为准；实现口径与 `docs/变更说明.md` **CHG-002/CHG-003** 一致（10002/70006/40016、候选与耗电、60004 data、三线日志事件名、缓存边界、D-07 PUT 仅 APPROVED、D-11 软删除边界、看板固定项/排序、追踪 phase/traveled/ETA 等）。
- **无未实现的契约接口**：A-01～I-01 全部 71 个 handler 已实现；无 TODO/伪代码。
- 实现补充（不改变契约语义）：
  1. `PUT /admin/drones/{id}`、`PUT /admin/nests/{id}`、`PUT /merchant/profile`、`PUT /addresses/{id}`、`PUT /merchant/categories/{id}`、`PUT /merchant/dishes/{id}` 采用**部分更新**（仅非空字段校验后更新；菜品编辑无论是否传字段都强制 PENDING+OFF_SALE）；
  2. 60004 的 `data` 在 CHG-003 约定字段（`candidate/reasons`）之外**平铺 CandidateVO 字段**（兼容 e2e 的 `data.eligible===false`）；
  3. D-11 仅剩软删除菜品时迁移到同店其他分类后删除，无其他分类返回 40007；
  4. 列表默认排序（契约未规定）：订单 `created_at↓,id↓`；待派 `ready_at↑,id↑`（≤100）；进行中 `assigned_at↑`；管理员商家/菜品、商家菜品 `id↓`；评价 `created_at↓,id↓`；机队/机巢 `id↑`；
  5. `MerchantVO.dishCount`=可售数（未删除+APPROVED+ON_SALE）；`CategoryVO.dishCount` 公开菜单=可售数、商家管理=未删除数；`rating`/`averageRating` 2 位；`ratingDistribution` 5→1；`NestVO.availableDroneCount`=该巢 STANDBY 数（机巢停用时 0）；
  6. `REOPEN` 后保留 `exceptionAt`（按契约只清 `exceptionReason`/`exceptionRecoverable`）；`CLOSE` 保留 `exceptionReason` 并置 `exceptionRecoverable=0`；
  7. 未知 JSON 字段被忽略（利于前端演进）；请求类型不匹配 → 400/10006；
  8. 接口错误响应不包含 `error` 字段（仅 `code/message/data/timestamp`）；节流/限流未实现（演示范围外）。
- 已知限制（与契约总纲一致，如实声明）：
  - 不做自动定时推进、顺路合并、已派单改派；不做真实支付/退款、真实地图/定位/飞控/遥测、消息推送、多租户、微服务、K8s；
  - 演示支付/退款/轨迹/电量/位置全部为模拟数据；配送费固定 0.00；
  - 订单号序列在单 JVM 内同步生成（单实例演示）；多实例需依赖唯一约束重试或外部序列；
  - Redis 仅作为缓存/实时投影/短锁，MySQL 是唯一事实源；`pending`/`active` 等列表不做缓存；
  - 未引入 OpenAPI/Swagger UI；接口文档以契约 + 本 README 为准；
  - 未做压测/多实例/故障注入（Redis 宕机、并发抢机已做功能级真实测试）；
  - 本机环境：Java 无法写 `~/.m2` 与 `%TEMP%`、WSL Redis 会空闲停止、seed 看板固定值依赖当天生成 seed（见 `TEST_RESULTS.md` §1/§6）。
- 测试与真实结果：**44/44 通过**（最终 20:45:58 jar；含 Redis 降级快速失败用例）；lead E2E 首轮 40/41 运行于 20:33:20 前置包（唯一失败项为脚本候选期望错误，lead 已确认并修正）；修正后的 41 项由 lead 用最终 jar 重跑；详见 [`TEST_RESULTS.md`](TEST_RESULTS.md)。
- 联调中真实发现并修复的 3 个问题见 `TEST_RESULTS.md` §4：BUG-001 `energy_per_100_units` 字段映射、BUG-002 并发抢机死锁、BUG-003 Redis 不可达时订单详情每次等待超时 ≈2.4s（`RedisAvailabilityGuard` 退避后首次 217ms/后续 51–64ms）。

---

## 11. 验证脚本与证据

| 命令 / 文件 | 说明 |
|---|---|
| `scripts\backend-test.ps1 [-Clean] [-TestPattern ...]` | 用 JDK17 + 本地仓库运行 `mvn test`（winggo_test；自动建表/seed）；`-Clean` 先 clean 再建 `target\tmp` |
| `scripts\backend-run.ps1 [-Port 8081]` | 构建（如缺 jar）并启动（本机演示默认值；JWT secret 可用 env 覆盖） |
| `node scripts\lead-e2e.mjs --reset` | lead 独立端到端验收（公开 HTTP 契约 + 直连 mysql 重置）；建议在无其它写入时执行 |
| `python scripts/oracle_dispatch.py` | 独立派单 oracle（直接读 winggo 的 READY 订单，按契约 §3.3 计算候选/排序） |
| `scripts\reset-demo-db.ps1` | 重建 winggo 演示库（schema+seed） |
| `TEST_RESULTS.md` | 真实命令、时间、44 tests 分布、缺陷修复记录（BUG-001/002/003）、E2E 结果与已知限制 |
| `target/logs/*.log` | 真实运行日志（`package-v2.log` 最终 44 tests 构建、`test-guard.log`、`v2-degraded-18082.log`、`package-final.log` 43 tests 前次构建、lead-e2e-run1.log 等；`target/` 已被 .gitignore 排除） |

> 提交/归档时请排除 `winggo-server/.m2repo/`（143.5 MB 构建缓存）、`winggo-server/target/`、`*.log` 与 `*.pid`（`.gitignore` 已覆盖）。`target/winggo-server.jar` 为可复现构建产物，可按需随交付提供或由 `mvn package` 重新生成。
