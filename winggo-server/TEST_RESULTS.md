# 翼递 WingGo · 后端测试结果（真实执行记录）

> 记录时间：2026-12-20 20:20–20:50（Asia/Shanghai；含 20:40 后真实联调性能问题的修复 BUG-003）  
> 执行人：backend（翼递 WingGo 后端负责人）  
> 对应任务：task-3（winggo-server 后端实现与真实自动化测试）  
> 结论：**最终 `mvn package`（含 44 个自动化测试）真实通过：44 tests / 0 failures / 0 errors / 0 skipped**；最终 jar 为 `winggo-server/target/winggo-server.jar`（20:45:58，40,213,467 B，SHA-256 `9E8E7FB6BEEA28DBE8033E193176FE5296FC88D12CE52E51083F1BF2971D8F47`）。lead 独立 E2E 首轮运行于 20:33:20 前置包：**40/41** 通过，唯一失败项经 lead 裁定为脚本候选期望写错（非后端缺陷，已由 lead 修正脚本）；**修正后的 41 项由 lead 用最终 jar 重跑**。  
> 本文件只记录真实执行过的命令与输出；未执行项在“未验证/待验证”中明示。

---

## 1. 执行环境

| 项目 | 值 |
|---|---|
| 日期 / 时区 | 2026-12-20，Asia/Shanghai（系统时区 +08:00） |
| 操作系统 | Windows 11（PowerShell；JDK 使用 Windows 版） |
| JDK | OpenJDK 17.0.21.1 LTS（Microsoft build，`tools/jdk17/jdk-17.0.21.1+2`，`JAVA_HOME` 指向它） |
| Maven | Apache Maven 3.9.9（`tools/maven/apache-maven-3.9.9/bin/mvn.cmd`） |
| Spring Boot | 3.2.12（`spring-boot-starter-parent`） |
| 持久层 | MyBatis-Plus 3.5.7（`mybatis-plus-spring-boot3-starter`） |
| JWT / 加密 | jjwt 0.12.6（api/impl/jackson）；spring-security-crypto 6.2.8（BCrypt） |
| MySQL | 8.0.44，`127.0.0.1:3307`，用户 `winggo`；演示库 `winggo`，测试库 `winggo_test`（`winggo_runtime/mysql`，`default-time-zone=+08:00`） |
| Redis | Redis 8.0.2（WSL Debian，`127.0.0.1:6379`，无密码）；降级测试用未监听端口 `6399` |
| Node（E2E 脚本） | v24.14.0（`scripts/lead-e2e.mjs`、`scripts/oracle_dispatch.py` 使用 `D:\Anaconda\python.exe`） |
| 后端端口 | 8081（最终由 backend 用标准 jar 启动：PID 149704，20:47:17 起；`--server.port=8081`，演示库 `winggo`、Redis DB 0） |
| 测试 Redis | 测试 profile 独占逻辑库 15（`WINGGO_TEST_REDIS_DATABASE=15`），与 8081 演示实例（DB 0）隔离；降级测试覆盖为不可达端口 6399 |
| Git | 本机无 `git` 命令，无法记录 commit；以 jar SHA-256 与源码统计作为构建标识 |

### 本机环境限制与处理（均为环境问题，不是业务代码问题）

1. **用户目录写权限受限**：本机 Java 进程无法创建 `C:\Users\32049\.m2\repository\...` 与 `C:\Users\32049\AppData\Local\Temp\...`（`AccessDeniedException`）。
   - Maven 本地仓库改到项目内 `winggo-server/.m2repo`（`-Dmaven.repo.local=...`，143.5 MB / 3336 files，已写入 `.gitignore`，不提交、不归档）；
   - Tomcat 工作目录显式配置 `server.tomcat.basedir=${WINGGO_TOMCAT_BASEDIR:./target/tomcat}`；
   - surefire `argLine` 增加 `-Djava.io.tmpdir=${project.build.directory}`；`scripts/backend-test.ps1` 再把 `TEMP/TMP` 指到 `target/tmp` 并预先创建目录。
   - 该处理让“裸 `mvn test`”在本机也能运行（仅有 surefire 临时目录回退告警，不影响测试结果）；正常机器无需这些设置。
2. **WSL Redis 随 WSL 空闲停止**：WSL 发行版空闲后 `127.0.0.1:6379` 从 Windows 侧不可达（`Test-NetConnection` 为 False），但健康检查仍返回 200/UP（redis=DOWN，降级设计正确）。跑测试前用 `wsl -d Debian -- sh -lc "redis-cli ping; exec sleep 86400"` 保持 WSL 存活；Redis 不可用场景由 `RedisDegradationIntegrationTest` 单独验证（真实连 6399 失败）。**该环境现象也是 BUG-003 的根因**（20:41 联调时 Redis 再次停止 → 旧实现订单详情每次 2×1.2s 超时 ≈2.4s）；修复后 Redis 不可达时仅首个请求等 ≤~0.5s，随后由 `RedisAvailabilityGuard` 快速跳过 Redis 直接查库。
3. **`scripts/reset-demo-db.ps1` 在 Windows PowerShell 5.1 下因 UTF-8 无 BOM 中文解析失败**（`Missing closing '}'`）——已告知 lead，lead 已补 UTF-8 BOM。我重置演示库时改用 mysql 客户端直接 `source database/schema.sql` + `source database/seed.sql`（与脚本等价）。
4. **Maven 依赖首次下载较慢**：`dependency:go-offline` 耗时 13 分 19 秒（网络较慢，共约 133 MB），之后全部使用 `-o` 离线构建。

---

## 2. 最终构建与测试命令（可复现）

> 前置：MySQL 3307、Redis 6379 已启动（WSL 保持存活）；`winggo_test` 数据库已存在（表由测试自动重建）；`winggo` 演示库不被 `mvn test` 访问。
> 本机执行时先设置：
> ```powershell
> $env:JAVA_HOME='C:\Users\32049\Documents\deepseek-harness\default-workspace\tools\jdk17\jdk-17.0.21.1+2'
> $env:Path="$env:JAVA_HOME\bin;$env:Path"
> $mvn='C:\Users\32049\Documents\deepseek-harness\default-workspace\tools\maven\apache-maven-3.9.9\bin\mvn.cmd'
> $repo='C:\Users\32049\Documents\deepseek-harness\default-workspace\winggo\winggo-server\.m2repo'
> ```
> 也可直接执行封装脚本（自动设置 JDK17、Maven、TMP、测试库默认值）：`powershell -ExecutionPolicy Bypass -File scripts\backend-test.ps1 -Clean`

### 2.1 clean + package（两次真实执行：20:33 首次全绿 43 tests → 20:45 最终 44 tests）

**A. 20:32–20:33 首次 clean + package（43 tests，jar 20:33:20，后被 BUG-003 修复版取代）**

命令（`workdir=winggo-server`）：

```powershell
& $mvn -B -ntp -o "-Dmaven.repo.local=$repo" clean
# → BUILD SUCCESS（0.777 s，删除 target/）
New-Item -ItemType Directory -Force -Path target\tmp | Out-Null
$env:TEMP=(Join-Path (Get-Location) 'target\tmp'); $env:TMP=$env:TEMP
& $mvn -B -ntp -o "-Dmaven.repo.local=$repo" package
```

真实结果（日志：`winggo-server/target/logs/package-final.log`）：

```
[INFO] Tests run: 43, Failures: 0, Errors: 0, Skipped: 0
[INFO] --- jar:3.3.0:jar (default-jar) @ winggo-server ---
[INFO] Building jar: ...\winggo-server\target\winggo-server.jar
[INFO] --- spring-boot:3.2.12:repackage (repackage) @ winggo-server ---
[INFO] Replacing main artifact ...\winggo-server.jar with repackaged archive, adding nested dependencies in BOOT-INF/.
[INFO] BUILD SUCCESS
[INFO] Total time:  01:04 min
[INFO] Finished at: 2026-12-20T20:33:20+08:00
```

**B. 20:45 最终构建（BUG-003 修复后，44 tests，jar 20:45:58）**

当时 8081 仍被 mobile-frontend 的旧进程占用，`target/winggo-server.jar` 被 JVM 锁定无法原地覆盖，故用 pom 新增的 `winggo.jar.name` 属性输出到另一文件名（未影响标准名 jar；旧进程释放后已用相同字节替换为标准 jar）：

```powershell
& $mvn -B -ntp -o "-Dmaven.repo.local=$repo" "-Dwinggo.jar.name=winggo-server-v2" package
```

真实结果（日志：`winggo-server/target/logs/package-v2.log`）：

```
[INFO] Tests run: 44, Failures: 0, Errors: 0, Skipped: 0
[INFO] --- jar:3.3.0:jar (default-jar) @ winggo-server ---
[INFO] Building jar: ...\winggo-server\target\winggo-server-v2.jar
[INFO] --- spring-boot:3.2.12:repackage (repackage) @ winggo-server ---
[INFO] Replacing main artifact ...\winggo-server-v2.jar with repackaged archive, adding nested dependencies in BOOT-INF/.
[INFO] BUILD SUCCESS
[INFO] Total time:  54.445 s
[INFO] Finished at: 2026-12-20T20:45:58+08:00
```

随后（旧 8081 释放后）`Copy-Item target\winggo-server-v2.jar target\winggo-server.jar`，两者 SHA-256 完全一致（`9E8E…D8F47`）；20:47:17 用标准 jar 在 8081 重启（PID 149704），`health=UP/UP/UP`、演示库干净 seed。另：`winggo-server-v2.jar` 保留为同内容备份。

### 2.2 全量 `mvn test`（clean 之前的一次完整运行）

命令：`& $mvn -B -ntp -o "-Dmaven.repo.local=$repo" test`  
真实结果（日志：`winggo-server/target/logs/test-full.log`）：

```
[INFO] Tests run: 43, Failures: 0, Errors: 0, Skipped: 0
[INFO] BUILD SUCCESS
[INFO] Total time:  51.369 s
[INFO] Finished at: 2026-12-20T20:32:02+08:00
```

### 2.3 最终产物（20:45:58 最终 jar）

| 项目 | 值 |
|---|---|
| 可执行 jar（标准名） | `winggo-server/target/winggo-server.jar`（标准名；由 v2 同字节复制，20:45:58 构建） |
| 大小 / 生成时间 | **40,213,467 bytes**；2026-12-20 20:45:58 |
| SHA-256 | `9E8E7FB6BEEA28DBE8033E193176FE5296FC88D12CE52E51083F1BF2971D8F47`（与 `winggo-server-v2.jar` 相同） |
| 被取代的前置 jar | 20:33:20 版：40,210,217 B，SHA-256 `59BC6C59F87E8004B2B5591D60A6427BC988FCB490DD8224995FCC71EB45B8A6`（含 BUG-001/002 修复，但无 BUG-003；已由最终 jar 覆盖） |
| 主源码 | 128 个 `.java`，10,680 行（`src/main/java`，含中文 Javadoc；新增 `RedisAvailabilityGuard`） |
| 测试源码 | 8 个 `.java`，2,994 行（`src/test/java`） |
| 接口处理器 | 71 个业务接口映射（`controller/` 包 18 个 Controller；另有 `common/ApiErrorController` 提供统一 `/error` 兜底），对应契约 A-01～I-01 全部接口 |
| 测试配置 | `src/test/resources/application-test.yml`（JWT 独立测试密钥、`winggo_test`、Redis 逻辑库 15） |
| 运行配置 | `src/main/resources/application.yml`、`application-local.yml.example` |
| 最终 8081 实例 | PID 149704，20:47:17 启动；`--server.port=8081`、`winggo` 演示库、Redis DB 0；health=UP/UP/UP |

---

## 3. 自动化测试分布（来自 `target/surefire-reports/TEST-*.xml`，最终一次 20:45:58 构建运行：**44 tests**）

| 测试类 | 数量 | 失败 | 错误 | 跳过 | 耗时(s) | 覆盖重点 |
|---|---:|---:|---:|---:|---:|---|
| `AuthPermissionIntegrationTest` | 10 | 0 | 0 | 0 | 17.945 | 健康检查、登录/手机号登录、注册校验与唯一、改密、401/403/404/405/400、待审核商家限制、订单/地址越权、地址 CRUD/默认/上限、停用账号 |
| `MerchantDishOrderIntegrationTest` | 9 | 0 | 0 | 0 | 8.821 | 公开菜单过滤、入驻申请/驳回/重提/通过升级/店名冲突、分类 CRUD、菜品审核/上架/编辑重置/软删/越权、下单重算与快照/幂等/单号、下单校验、商家履约、确认收货/评价/摘要/管理员评价、订单列表/筛选/日期/队列/统计 |
| `DispatchDeliveryIntegrationTest` | 12 | 0 | 0 | 0 | 11.326 | 候选 7 机逐机判定与排序、无候选 60000、人工选机 60004/60006、自动/人工派单与幂等、非法推进/重复、全链路 5 事件（电量 77.9/76.4/65.7/100、轨迹 5/9/11/16、三线日志）、取消释放、起飞后禁取消、READY/LOADING/DELIVERING/LANDING 异常及 REOPEN/CLOSE、同单并发、两单抢同一机并发 |
| `FleetDashboardIntegrationTest` | 6 | 0 | 0 | 0 | 6.321 | 看板 seed 精确值（17/9/6/2/1、35.3%、437.00、13.9 分、7/5/65.3/1、9 项/6 项分布、趋势、Top 仅有效订单）、空库看板、缓存命中/TTL/失效、机巢 CRUD/唯一/删除保护/容量、无人机 CRUD/容量/运行态保护/70015/70012、列表筛选、`drone:realtime` 缓存 |
| `RedisDegradationIntegrationTest` | **3** | 0 | 0 | 0 | 3.647 | 独立上下文 Redis 指向 6399（真实不可达）：健康检查 200/UP/DB UP/Redis DOWN；登录、看板、详情、追踪、无人机详情、自动派单（无锁降级）、幂等、推进、下单、商家接单/出餐、看板重算全部成功；**新增 `degradedReadsFailFastAfterFailure`：一次失败后 3s 退避窗口内 8 次订单详情跳过 Redis，总耗时 <2.5s（实测远低）** |
| `RouteBuilderUnitTest` | 4 | 0 | 0 | 0 | 0.005 | 16 点路线与 seed 轨迹逐点一致、能量/距离/需电量与 oracle 对齐（42.70/45.80/34.30/51.60/60.00）、扣电边界（92→74.4→72.9→57.3，clamp）、`OrderRules` |
| **合计** | **44** | **0** | **0** | **0** | **48.07** | 最终构建总耗时 54.445 s（`mvn package`，20:45:58）；另一次 20:33:20 的 43-test 全绿运行见 §2.1A |

说明：
- 集成测试通过**真实 HTTP**（随机端口 + `java.net.http.HttpClient`）访问运行中的 Spring Boot 应用，使用真实 MySQL `winggo_test` 与真实 Redis 逻辑库 **15**（降级类指向 6399）。
- 每个测试方法前由 `DatabaseFixture` 用 `../database/schema.sql` + `../database/seed.sql` 重建 `winggo_test`（自动建表/载入；改写 `USE` 为当前库，**硬校验 catalog 必须等于 `winggo_test`，否则抛错**），并清理测试 Redis 库的 `winggo:*` 键；不触碰 `winggo` 演示库。
- **测试 Redis 隔离**：20:43 全量运行曾出现 `orderValidation` 偶发读到演示实例写入的 `winggo:order:detail:18`（merchantId=1）；根因是测试与 8081 演示实例共用 Redis DB0（同一套 `winggo:*` 键），并非订单逻辑错误。此后 `application-test.yml` 使用 `WINGGO_TEST_REDIS_DATABASE=15`（`backend-test.ps1` 同步默认 15），全量 44/44 稳定通过。
- 跨午夜运行提示：`seed.sql` 的时间相对 `NOW()`，看板“今日 9 单/437.00”等固定断言要求 seed 在同一天内生成运行（本次 20:3x–20:4x 运行满足）。若在 00:00 附近重跑，请先重新执行 seed 或按契约口径动态计算。

### 3.1 测试方法清单（surefire 实际记录）

- `AuthPermissionIntegrationTest`：`loginAndMe`、`healthOk`、`addressCrudAndDefaultRules`、`disabledAccountCannotLogin`、`unauthorizedAndRoleForbidden`、`orderAndAddressOwnership`、`addressLimitAndFirstDefault`、`registerValidationAndDuplicates`、`changePassword`、`pendingMerchantRestrictions`
- `MerchantDishOrderIntegrationTest`：`orderValidation`、`merchantAuditAndReapply`、`merchantOrderFlow`、`orderListFiltersAndQueues`、`categoryCrudAndOwnership`、`orderCreateRecomputeSnapshotAndIdempotency`、`confirmAndReviewFlow`、`dishLifecycleAuditAndOwnership`、`publicMenuFilters`
- `DispatchDeliveryIntegrationTest`：`candidateFilteringSortingAndReasons`、`cancelAssignedReleasesResources`、`exceptionAssignedReopenAndDeliveringClose`、`concurrentTwoOrdersSameDrone`、`noCandidateAndManualAssignValidation`、`concurrentSameOrderDispatch`、`exceptionReadyReopenAndClose`、`autoDispatchIdempotentAndCacheEviction`、`advanceInvalidAndRepeated`、`cancelNotAllowedAfterStart`、`manualAssignEligibleAndIdempotent`、`fullLifecycleBatteryTraceLogs`
- `FleetDashboardIntegrationTest`：`dashboardEmptyDatabase`、`droneCrudRuntimeProtection`、`nestCrudUniquenessAndDeleteGuards`、`dashboardSeedMatchesContract`、`dashboardCacheAndInvalidation`、`droneListDetailAndRealtimeCache`
- `RedisDegradationIntegrationTest`：`coreFlowsWorkWithoutRedis`、`healthStillUpWhenRedisDown`、`degradedReadsFailFastAfterFailure`
- `RouteBuilderUnitTest`：`energyMatchesOracle`、`buildRouteMatchesSeed`、`orderRules`、`batteryDeduction`

### 3.2 契约 §8 必测场景 → 测试映射

| 契约 §8 场景 | 对应测试（真实通过） |
|---|---|
| 健康检查 + MySQL | `healthOk`、`healthStillUpWhenRedisDown` |
| 登录 / 401 / 403 | `loginAndMe`、`unauthorizedAndRoleForbidden`、`pendingMerchantRestrictions`、`disabledAccountCannotLogin`、`changePassword` |
| 下单重算、快照、requestId 幂等、单号序列 | `orderCreateRecomputeSnapshotAndIdempotency`、`orderValidation` |
| 非法状态（接单/出餐/确认/取消/推进/重复） | `merchantOrderFlow`、`advanceInvalidAndRepeated`、`cancelNotAllowedAfterStart`、`confirmAndReviewFlow` |
| 重复评价 / 未完成评价 / 评分校验 | `confirmAndReviewFlow` |
| 越权（订单/地址/菜品/分类/商家） | `orderAndAddressOwnership`、`addressCrudAndDefaultRules`、`dishLifecycleAuditAndOwnership`、`categoryCrudAndOwnership`、`merchantOrderFlow`、`pendingMerchantRestrictions` |
| 机巢/无人机 CRUD 与运行态保护 | `nestCrudUniquenessAndDeleteGuards`、`droneCrudRuntimeProtection`、`droneListDetailAndRealtimeCache` |
| 候选过滤/排序/原因、无候选 | `candidateFilteringSortingAndReasons`、`noCandidateAndManualAssignValidation` |
| 自动/人工派单、重复与并发 | `autoDispatchIdempotentAndCacheEviction`、`manualAssignEligibleAndIdempotent`、`concurrentSameOrderDispatch`、`concurrentTwoOrdersSameDrone` |
| 全链路推进、电量、轨迹、三线日志 | `fullLifecycleBatteryTraceLogs`、`advanceInvalidAndRepeated`、`buildRouteMatchesSeed`、`energyMatchesOracle`、`batteryDeduction` |
| 取消释放（未起飞可取消，起飞后 50006） | `cancelAssignedReleasesResources`、`cancelNotAllowedAfterStart` |
| 异常登记/恢复/关闭（READY、LOADING、DELIVERING、LANDING） | `exceptionReadyReopenAndClose`、`exceptionAssignedReopenAndDeliveringClose` |
| 看板空/正常/精确 seed 口径 | `dashboardEmptyDatabase`、`dashboardSeedMatchesContract`、`dashboardCacheAndInvalidation` |
| 看板/订单/无人机缓存 TTL 与失效 | `dashboardCacheAndInvalidation`、`autoDispatchIdempotentAndCacheEviction`、`droneListDetailAndRealtimeCache` |
| Redis 降级 | `RedisDegradationIntegrationTest`（3 个，真实不可达端口 6399；含 `degradedReadsFailFastAfterFailure` 退避快速失败） |
| 分页/枚举/统一错误结构 | `unauthorizedAndRoleForbidden` 及所有 `fail(...)` 断言（HTTP 状态 + code≠0 + message + 无堆栈） |
| 商家入驻/重提/审核、菜品审核/重提审 | `merchantAuditAndReapply`、`dishLifecycleAuditAndOwnership`、`publicMenuFilters` |

---

## 4. 测试过程中真实发现并修复的问题

### BUG-001（已修复）Drone 字段映射错误导致所有无人机查询 500

- 现象：`GET /orders/{id}/tracking` 返回 `500/10004`；日志根因 `java.sql.SQLSyntaxErrorException: Unknown column 'energy_per100_units' in 'field list'`（Drone 实体字段 `energyPer100Units` 被 MyBatis-Plus 驼峰转成 `energy_per100_units`，DDL 实际列为 `energy_per_100_units`）。
- 来源：`AuthPermissionIntegrationTest.orderAndAddressOwnership`（tracking 500）与 mobile-frontend 真联调回报；定位时用独立 jar 复现并读服务端堆栈。
- 修复：`Drone.energyPer100Units` 增加 `@TableField("energy_per_100_units")`（`src/main/java/com/winggo/entity/Drone.java`）。
- 回归：`AuthPermissionIntegrationTest`、`DispatchDeliveryIntegrationTest`、`FleetDashboardIntegrationTest`、`RedisDegradationIntegrationTest` 全部通过；lead e2e 中所有无人机/轨迹/看板项通过。该修复进入 20:33:20 前置包及 20:45:58 最终 jar。

### BUG-002（已修复）两订单并发抢同一架机时 InnoDB 死锁 → 500

- 现象：`concurrentTwoOrdersSameDrone` 首轮出现 `HTTP 500 / 10004`；服务端为 `DeadlockLoserDataAccessException ... Deadlock found when trying to get lock`，发生在 `DroneMapper.update`。
- 根因：派单事务先 `INSERT delivery_task`（外键检查对 `drone` 行加共享锁），再 `UPDATE drone ... WHERE status='STANDBY'` 升级排他锁；两个订单并发抢同一架机时互相等待对方释放共享锁 → InnoDB 死锁回滚，异常未转换 → 500。
- 修复（`DeliveryFlowService.doDispatch`）：
  1. 调整事务内顺序：`UPDATE orders READY→ASSIGNED` → **先** `UPDATE drone STANDBY→LOADING`（先取得无人机行排他锁，载重累加）→ `INSERT delivery_task` → 条件回填 `current_task_id`（`WHERE status='LOADING' AND current_task_id IS NULL`）；
  2. `autoDispatch/assignDispatch` 捕获 `ConcurrencyFailureException` 并转为 `409/60003`（派单并发冲突），数据库死锁/锁等待不再 500。
- 回归：`concurrentTwoOrdersSameDrone`（停用西区机巢，仅 DRN-001 可选，订单 3/4 并发）整轮通过，最终全量运行通过；`concurrentSameOrderDispatch` 通过（同一订单并发仅 1 个新任务，另一请求幂等或 60002/60003）；全链路、取消、异常测试通过。

### BUG-003（已修复）Redis 不可达时 `GET /orders/{id}` 每次 ≈2.4s（真实联调发现，性能类）

- 现象（mobile-frontend 报告）：8081 上 `GET /orders/18`、`/orders/8` 持续约 **2420ms**（3 次 2429/2428/2423ms），`/orders/{id}/tracking` 仅 7–10ms、订单列表 10ms、地址/认证/公开接口 3–5ms；移动端轮询被拖到 ~4.4s。用户在 `backend-run-2.log` 也未见业务异常。
- 定位（**不是 OrderService/N+1/锁等待**）：mobile 启动的 8081 日志 `winggo-mobile-web/qa-artifacts/backend-run-2.log` 在 **20:41:03–20:41:13** 连续出现 `CacheService - Redis 读取失败，降级查库 key=winggo:order:detail:18：Redis command timed out` 与 `Redis 写入失败，已忽略 key=winggo:order:detail:18：Redis command timed out`；当时 WSL Redis 再次空闲停止，`/health` 的 redis 字段为 DOWN。旧实现每次订单详情 = 读缓存等满 **1.2s** + 回填写再等满 **1.2s** ≈ **2.4s**；tracking 不读 Redis → 7–10ms；看板/无人机详情也走缓存 → 当时同样 ~2.5s。Redis 恢复后旧 8081 的 `GET /orders/8` 回落到 ~145ms（复测）。
- 修复：
  1. 新增 `RedisAvailabilityGuard`（`winggo.cache.redis-failure-backoff-ms`，默认 3000ms）：任一 Redis 调用失败即进入退避窗口，窗口内缓存读=未命中、写/失效=跳过、派单锁=降级放行，**直接查库**不再逐请求等超时；窗口结束自动重试；任一调用成功（含 `/health` 真实探测）即恢复并调用 `CacheService.flushCachesOnRecovery()` 清理降级期间可能遗留的 `order:detail / drone:realtime / dashboard` 旧缓存（避免跳过的失效造成陈旧读）；
  2. Redis 超时 `1200ms→500ms`、`connect-timeout 600→300ms`；
  3. `/health` 仍始终真实探测 Redis（不受退避窗口限制），及时报告 `redis=DOWN/UP`。
- 实测（最终 jar 起在 18082，`WINGGO_REDIS_PORT=6399` 真实不可达；日志 `target/logs/v2-degraded-18082.log`）：`health redis=DOWN`；`GET /orders/8` 第 1 次 **217ms**，后续 **56/64/63/51/53ms**；tracking 76ms；修复前同场景 ≈2.4s/次。新增回归测试 `degradedReadsFailFastAfterFailure`（Redis 不可达时 8 次订单详情 <2.5s；`RedisDegradationIntegrationTest` 3/3 通过）。
- 附带发现（测试隔离，非产品缺陷）：测试与 8081 演示实例共用 Redis DB0，同一套 `winggo:order:detail:{id}` 键互串 → 20:43 全量测试中 `orderValidation` 偶发读到演示实例写入的 `order:detail:18`（merchantId=1）。修复：`application-test.yml` 使用 `WINGGO_TEST_REDIS_DATABASE=15` 独占逻辑库，`backend-test.ps1` 默认同值；生产单库无影响；之后全量 44/44 稳定通过。

### 环境问题与测试修正（非产品缺陷）

- `%TEMP%` / `.m2` 写权限 → 见 §1；修复后 `mvn package` 成功。
- 测试断言初期若干笔误（均按契约/公式逐项核对后修正，未放宽标准）：如订单 4 的电量应按其自身坐标（机巢 1→取餐 260,430→收货 320,760）计算为 **77.9/76.4/65.7**（不是订单 3 的 74.4/72.9/57.3）；DRN-001 对订单 3 的 `outboundDistance=624.06`；`dish5` 有效销量 4 份（与 dish1/dish7 并列，按金额 208>107.2>48 排）；停用机巢 3 只有 1 架无人机；`queryForMap` 的 TINYINT(1) 返回 Boolean（测试辅助 `intOf` 处理）；新增测试数据后的统计/总数期望需 +N；`auditLabel/statusLabel` 应断言中文标签；`/admin/dashboard` 空库测试需保留 admin 账号以通过鉴权；分页/日期/评价条数的算术笔误等。
- 这些修正全部有据可查（各轮 `target/logs/test-*.log` 保留；最终 `package-v2.log` 为 44/44 全绿运行，`package-final.log` 为 43/43 全绿运行）。

---

## 5. Lead 独立 E2E 验收脚本（真实执行）

脚本：`scripts/lead-e2e.mjs`（lead 维护，不依赖后端代码，走公开 HTTP 契约 + 直接 mysql 重置 `winggo` 演示库）。  
执行命令（本次运行环境：8081 由 mobile-frontend 于 20:33:26 启动、使用 **20:33:20 前置 jar**，PID 117264；该 jar 含 BUG-001/002 修复但不含 BUG-003。最终 jar 20:45:58 的 41 项复跑由 lead 执行）：

```powershell
node scripts/lead-e2e.mjs --reset
# API_BASE=http://127.0.0.1:8081/api/v1
```

真实结果（日志：`winggo-server/target/logs/lead-e2e-run1.log`）：

```
════════════════════════════════════════════════════════════
RESULT: 40/41 checks passed, 1 failed
FAILED CHECKS:
 - [4. 派单：候选解释、自动派单与幂等] 候选列表解释完整：DRN-001 最近、DRN-002 次之；低电量/轻载/状态/停用机巢原因可读
   Error: 值不相等：actual=3 expected=2 | ... lead-e2e.mjs:230:3
```

其余 40 项全部通过：健康检查、演示账号登录/角色、401/403/30001/40001、公开菜单、地址隔离、下单重算与幂等、商家接单/出餐、自动派单与幂等、初始/全链路追踪与电量、确认收货、评价与商家摘要、无候选 60000、人工选机 60004、取消释放 DRN-001、READY/LOADING/DELIVERING 异常与恢复/再派/关闭、seed 订单 11 恢复、商家审核与菜品审核、机巢/无人机 CRUD 与运行态保护、看板动态、筛选与最终一致性。

### 失败项裁定（已由 lead 确认并修正脚本，非后端缺陷）

- `mainOrder` 为「黑椒牛肉卷饼 ×1」= **520g**；DRN-004 的 `maxPayload=600g`、`battery=86%`、机巢 2 启用、STANDBY，按契约 §3.3 公式 `required=45.8% ≤ 86%`、`0+520 ≤ 600` → **eligible**。
- 排序：`DRN-001(148.66, 92%)` → `DRN-004(595.40, 86%)` → `DRN-002(595.40, 55%)`（同距电量高优先）→ `eligibleCount=3`。
- 独立 oracle 复核（用 API 新建一笔 520g、收货 700,610 的 READY 订单后运行 `python scripts/oracle_dispatch.py`，真实输出）：

```
== READY 订单 18 WG202612200010 | 重量 520g ==
  DRN-001: ELIGIBLE#1 | 到店 148.66 | 需 42.70%
  DRN-002: ELIGIBLE#3 | 到店 595.40 | 需 45.80%
  DRN-004: ELIGIBLE#2 | 到店 595.40 | 需 45.80%
  推荐：DRN-001 → DRN-004 → DRN-002
```

- lead 已回复确认该计算正确，并修正 `scripts/lead-e2e.mjs` 断言（`eligibleCount=3`、DRN-004 为 rank2、DRN-002 为 rank3）。
- **修正后的 E2E 41 项由 lead 用最终 jar 复跑**：首轮 40/41 运行于 20:33:20 前置包；其后 mobile 完成真实联调并释放 8081，backend 已替换标准 jar 并重启（见下）。lead 明确会用最终 jar 重跑 41 项并做浏览器验收。故当前 E2E 结论为：**首轮 40/41，唯一失败为脚本期望错误（lead 已裁定并修正），41/41 最终复跑待 lead 执行确认**。

### 8081 演示实例与演示库状态（最终，20:48 核对）

- mobile-frontend 已于 20:47 前停止其旧 8081（PID 117264，20:33:20 jar）与 5174 dev server，并释放端口；应 lead 指示，backend 用最终 v2 包替换标准 `target/winggo-server.jar`（两者 SHA-256 一致 `9E8E…D8F47`）。
- 20:47:17 用标准 jar 重启 8081（**PID 149704**；`WINGGO_REDIS_PORT=6379`、`WINGGO_DB_NAME=winggo`、`--server.port=8081`；日志 `target/logs/server-8081.log`、PID `target/server-8081.pid`）。
- `GET http://127.0.0.1:8081/api/v1/health` → HTTP 200，`status=UP / database=UP / redis=UP`。
- 演示库 `winggo` 为干净 seed：orders=17、delivery_task=8、review=3、READY=3,4,5,6、sys_user=5、consumer_address=5；Redis DB0 `winggo:*` 已清空（0 键）。
- 正常（Redis UP）时延复测：`GET /orders/8` 首次 131ms、后续 71ms/60ms；`tracking` 103ms；看板 `total=17, today=9, completed=6, turnover=437.00, averageDeliveryMinutes=13.9`。
- 备注：`mobile-frontend` 已按 lead 指示不再用旧包复跑；其真实联调主链路（下单→接单→出餐→派单→全链路推进→收货→评价→取消退款，及地址/菜单/追踪）在旧 jar（含 BUG-001/002 修复）+ Redis UP 时通过（其自述真实 E2E 12/12）。

---

## 6. 未验证 / 待验证 / 已知限制（不夸大）

| 项 | 状态 | 说明 |
|---|---|---|
| 修正断言后的 lead-e2e 41/41 | **待 lead 用最终 jar 复跑** | 首轮 40/41 跑于 20:33:20 前置包，唯一失败为脚本期望问题（lead 已裁定并修正 `lead-e2e.mjs`）；最终 jar 与干净 seed 已就绪（§5），由 lead 执行 |
| PC / 移动真实浏览器联调 | **mobile 主链路已真实联调（旧包+Redis UP）；PC/视觉待人工验收** | mobile-frontend 报告：登录→首页/菜单→加购→结算→下单→接单/出餐→派单→全链路推进→轮询→确认收货→评价→取消退款链路通过（12/12 真实 E2E，运行于 20:33:20 jar + Redis UP）；`AddressVO.isDefault` 1/0 已归一化；BUG-003 修复后的最终包由 44 tests 与 18082 降级实测覆盖，mobile 不再用旧包复跑。PC 端页面、375px、ECharts 视觉与最终包浏览器验收由 lead 执行 |
| Redis 不可用时的订单详情时延 | **已修复并实测（BUG-003）** | 旧实现 2×1.2s 超时 ≈2.4s/次；最终 jar：首次 217ms、后续 51–64ms（18082+6399 实测），`degradedReadsFailFastAfterFailure` 回归通过；恢复时清理旧缓存，`/health` 真实探测 |
| 自动定时推进 / 顺路合并 / 已派单改派 | **未实现（契约允许）** | 手动推进始终可用；人工选机仅适用于 READY 订单 |
| 多实例部署时订单号序列 | 未做分布式序列 | 单实例内用 JVM 锁 + 当日最大单号 +1（`WG+yyyyMMdd+4 位`）+ 唯一约束；多实例需依赖冲突重试/外部序列，演示为单实例 |
| 多实例派单锁 | 未验证 | Redis 锁 + 数据库条件更新/唯一索引在单实例真实并发测试通过；多实例依赖 Redis 共享锁与 DB 兜底，未压测 |
| Redis 宕机下的并发抢机 | 未单独压测 | Redis 宕机下单链路降级已验证（派单/推进/下单/看板/详情成功，且新增退避快速失败用例）；死锁修复与并发互斥测试是在 Redis 正常时执行（数据库条件更新兜底逻辑相同），未专门再跑“Redis down + 两单并发”组合 |
| Redis 恢复瞬间的缓存清理 | 逻辑已实现、未做故障注入专项测试 | `RedisAvailabilityGuard.recordSuccess()` 返回恢复标志 → `flushCachesOnRecovery()` 清 `order:detail/drone:realtime/dashboard` 键；单元/集成未模拟“降级期间跳过失效、恢复后防陈旧读”的完整时序，仅由 `RedisDegradation`（一直不可用）与正常缓存测试分别覆盖；TTL 30/120s 兜底 |
| 高并发 / 性能压测 | 未执行 | 仅 2 并发请求级别验证；无 JMeter/压测报告 |
| MySQL 主从/备份/生产安全 | 未做 | 演示原型，账号口令为本机演示值；生产需注入 `WINGGO_JWT_SECRET` 等环境变量 |
| OpenAPI / Swagger UI | 未引入 | 契约文档 `docs/接口与数据契约.md` 作为接口说明；未引 springdoc |
| 文件/图片上传 | 未实现（契约无此接口） | 菜品/商家图片为本地占位路径 `/images/*.svg`，前端静态目录提供 |
| 真实支付/退款 | 不做（模拟） | `payStatus=SIMULATED_PAID`、`paymentNo=PAY-...`、`refundNo=REFUND-...` 仅演示编号 |
| 跨午夜 seed 固定断言 | 需注意 | 看板 `todayOrders=9` 等依赖 seed 生成当天（见 §3 说明）；建议重新 seed 后验收 |
| `D-11` 仅剩软删除菜品 | 已实现边界策略 | 有未删除菜品 → 40007；仅有软删除菜品时迁移到同店其他分类后删除，无其他分类 → 40007（CHG-003 已记录） |
| 未知 JSON 字段 | 忽略 | 档案编辑夹带 `status/battery/currentLoad/currentTaskId` 等不会生效（H-10 运行态保护，测试已覆盖）；类型不匹配 → 400/10006 |

---

## 7. 证据文件索引

| 文件 | 说明 |
|---|---|
| `winggo-server/target/logs/package-v2.log` | **最终** `mvn package`（含 **44 tests**，20:45:58 构建）真实输出：`Tests run: 44, Failures: 0, Errors: 0, Skipped: 0`、BUILD SUCCESS |
| `winggo-server/target/logs/package-final.log` | 前次 `mvn package`（43 tests，20:33:20，含 BUG-001/002，不含 BUG-003）真实输出 |
| `winggo-server/target/logs/test-full.log` | 前次全量 `mvn test` 真实输出（43 tests，51.369 s） |
| `winggo-server/target/logs/test-guard.log` | BUG-003 修复期间 RedisDegradation(3)+FleetDashboard(6) 定向真实运行（9 tests 全过） |
| `winggo-server/target/logs/v2-degraded-18082.log` | 最终 jar 在 18082 + Redis 不可达 6399 的真实降级时延验证（首次 217ms、后续 51–64ms） |
| `winggo-server/target/logs/server-8081.log` / `server-8081.err` | 最终 8081 标准 jar 实例（PID 149704）运行日志 |
| `winggo-server/target/logs/test-*.log` | 分测试类运行日志（auth / merchant / dispatch / fleet / redis-down / unit） |
| `winggo-server/target/logs/lead-e2e-run1.log` | lead E2E 首轮真实输出（40/41 + 唯一失败项，运行于 20:33:20 前置包） |
| `winggo-server/target/surefire-reports/TEST-*.xml`、`*.txt` | 最终 surefire 原始报告（44 tests 数量/耗时/失败栈，当前即 20:45 构建） |
| `winggo-server/target/winggo-server.jar` | 最终可执行 jar（20:45:58，40,213,467 B，SHA-256 `9E8E…D8F47`；`winggo-server-v2.jar` 为同内容备份） |
| `winggo-server/TEST_RESULTS.md` | 本文件 |
| `docs/变更说明.md` CHG-002 / CHG-003 | 口径澄清与实现边界（`10002/70006`、候选/扣电/日志/缓存/排序等） |

> 说明：`winggo-server/target/**`、`.m2repo/**`、`*.log` 均在 `.gitignore`（含根 `.gitignore` 的 `*.log`/`target/`/`*.jar` 与 `winggo-server/.gitignore` 的 `.m2repo/`）中排除；交付时不应打包 `.m2repo` 与 `target`。证据日志被 `mvn clean` 清理后可重跑 `scripts/backend-test.ps1 -Clean` 复现（日志会重新生成）。
