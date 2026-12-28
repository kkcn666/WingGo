## 结构迁移版本

# 翼递WingGo无人机外卖配送平台

## v1.1.0　自动配送与商家实拍图

[下载发布包](https://github.com/kkcn666/WingGo/releases/tag/v1.1.0) · [部署与升级说明](docs/09_v1.1.0.md)

默认启用教学模拟，出餐后自动派单、起飞、降落、返航和充电。首次升级先核对待派任务。手动演示可设置 `WINGGO_AUTO_FLIGHT=false` 后重启后端。商家可以在菜品管理中上传实拍图。

## 翼小递客服（FR-11）

在工作台和点餐端，点击耳麦角色打开对话，拖动可换位置。「历史」里可以重置、隐藏或清理记录。普通启动只需本地查询服务。AI 功能默认关闭。

已配置演示环境的 Windows 电脑上，更新后先重新构建后端，再关闭旧进程并双击 [启动WingGo智能客服.cmd](启动WingGo智能客服.cmd)。按提示隐藏输入新密钥，也可以提前设置用户环境变量 DEEPSEEK_API_KEY。登录并打开翼小递，点击顶部「开启 AI」确认后才会向第三方发送问题，可能产生费用。日常业务查询优先使用本地数据。密钥不要填到聊天、前端或代码中。

详见 [翼小递功能、接口、增量建表与验收记录](docs/08_翼小递客服.md) 和 [后端环境变量示例](winggo-server/.env.example)。两套前端都依赖仓库根目录下的 winggo-assistant，构建时请保留同级目录结构。

## 电脑和手机使用同一套业务功能

在这台已配置演示数据库的 Windows 电脑上，在根目录运行 `powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\winggo-launcher.ps1 start`。打开 [消费者点餐](http://127.0.0.1:5174/login) 或 [商家与管理员工作台](http://127.0.0.1:5175/login)。两个登录页都能切换入口。商家与管理员用独立浏览器会话同时演示，避免同一工作台会话切换身份。

真机演示前先双击 `关闭WingGo.cmd`，用电脑和手机连接同一可信 Wi-Fi，再双击 `启动WingGo真机演示.cmd`。手机打开窗口显示的电脑局域网地址。5174 用于点餐，5175 用于工作台。请勿在手机上输入 127.0.0.1。该模式会把开发服务器及演示入口开放给同网设备，仅用于可信教学网络。结束后运行关闭脚本。切换网络模式后请重新登录。

双端验收材料位于本机的 `提交文件/双端验收`。

## 环境与启动
Java 17 或 21（目标 17），Maven 3.9，Node.js 24，MySQL Community 8.0，Redis 7.2，Nginx。使用独立教学环境，禁止接入生产数据。
1. 在空白 MySQL 实例依序导入 database/schema.sql、database/seed.sql。脚本会删除重建业务表，已有数据先备份。给应用账号授予 winggo 库所需权限。启动本机 Redis 7.2。
2. 设置环境变量 WINGGO_DB_USER、WINGGO_DB_PASSWORD、WINGGO_JWT_SECRET（至少32字节随机值）。默认地址 127.0.0.1，MySQL 3306、Redis 6379。可设置 WINGGO_DB_PORT 和 WINGGO_REDIS_PORT。
3. 源码根执行 mvn -DskipTests package，然后 java -jar winggo-server/system-provider/target/winggo-server.jar。可部署包直接执行 java -jar winggo-server.jar。默认 8080。访问 http://127.0.0.1:8080/api/v1/health 同时检查 database、redis。
4. 源码版进入 winggo-pc-web 和 winggo-mobile-web 各运行 npm ci、npm run dev。分别访问 5173 和 5174。若使用 scripts/backend-run.ps1，其演示默认端口是8081、数据库3307，须相应设置 VITE_API_TARGET。-SkipBuild 仅复用新模块产物。
5. 生产构建在两个前端目录分别 npm run build。工作台的 dist 内容放入 www，点餐平台的 dist 内容放入 www/m。可部署包已包含 www。将 www 放入 /var/www/winggo/，按 deploy/nginx.conf 配置站点并检查 nginx -t。入口为 / 与 /m/，反代 /api/，默认上游8080。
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

# 翼递WingGo无人机外卖配送平台

> 面向校园/园区的「无人机外卖」教学原型：消费者在移动 H5 点餐下单，商家在 PC 工作台接单出餐，平台管理员在 PC 调度中心做**可解释派单**、**手动五段推进**与**异常闭环**，并用模拟航迹/电量/看板和 Redis 实时缓存把全链路串起来。
> 纯软件原型：**不连接真实无人机、不做真实支付/退款、不接地图/短信/云服务**；所有飞行轨迹、位置、电量、支付均为教学模拟。
> 版本 v1.0.0 · 契约 v1.2（CHG-001～005） · 文档/验收日期：2026-12-20（Asia/Shanghai）

**亮点**：硬条件过滤 + 「最近距离 → 同距高电量 → id」可解释排序（无候选返回 7 架逐机原因与阈值） · Redis 短锁 + DB 条件更新 + 生成列唯一索引的派单并发/幂等 · 集中式状态机（`allowedEvents` 驱动前端按钮） · 16 点模拟航线与逐段扣电（oracle 独立核对） · 异常登记/恢复/关闭 · 商家入驻/菜品审核 · 5 图 ECharts 看板 · Redis 故障快速降级不阻断主链路 · 真实双端浏览器验收与 Nginx 部署验证。

---

## 1. 目录结构

```
winggo/
├─ README.md                     # 本文件（启动/演示/测试/FAQ）
├─ database/
│  ├─ schema.sql                 # MySQL 8 DDL（14 表，可重复执行；创建/使用 winggo 库）
│  └─ seed.sql                   # 演示 seed（17 单 / 3 评价 / 8 任务 / 7 机 / 3 巢 / 5 用户 / 14 菜；时间相对 NOW()）
├─ winggo-server/                # Java 17 + Spring Boot 3 后端（Maven）
│  ├─ pom.xml · src/main · src/test · target/winggo-server.jar（构建产物，不入 git）
│  ├─ README.md · TEST_RESULTS.md
├─ winggo-pc-web/                # PC：Vue 3 + Vite + TS + Element Plus（ADMIN + MERCHANT）
│  ├─ src/ · public/ · scripts/ · qa/ · BUILD_RESULTS.md · README.md · dist/（构建产物，不入 git）
├─ winggo-mobile-web/            # 移动 H5：Vue 3 + Vite + TS + Vant 4（CUSTOMER）
│  ├─ src/ · tests/ · scripts/ · qa-artifacts/（mock 样例 / real 真实联调）· BUILD_RESULTS.md · README.md · dist/
├─ deploy/
│  ├─ nginx.conf                 # 标准单 server：PC `/` + 移动 `/m/` + `/api/` 反代 127.0.0.1:8080
│  ├─ README.md                  # 部署布局、缓存/MIME/fallback、WSL 验证方法与限制
│  └─ verify-nginx-wsl.sh        # WSL 临时实例（8088）验证脚本，不改系统 nginx
├─ scripts/
│  ├─ verify-e2e.mjs             # ★ QA 独立接口/主链路验收（51 项，含 oracle 逐机核对；可 --reset/--cleanup）
│  ├─ smoke-ui.mjs               # ★ QA 真实浏览器双端验收（PC 1440 + 移动 375，经 Nginx 生产构建；真实写库）
│  ├─ smoke-nginx.mjs            # ★ Nginx 路由/缓存/MIME/gzip/反代 13 项冒烟
│  ├─ lead-e2e.mjs               # lead 独立 E2E（41 项，--reset）
│  ├─ oracle_dispatch.py         # 独立派单判定 oracle（直读 MySQL 按契约 §3.3 重算）
│  ├─ reset-demo-db.ps1          # 重建 winggo 演示库（schema+seed；UTF-8 BOM）
│  ├─ backend-run.ps1 · backend-test.ps1   # 后端启动（8081）/ 测试（winggo_test，JDK17+内置 Maven）
│  ├─ generate_seed.py · generate_placeholders.py
│  └─ logs/                      # QA 真实执行日志与 JSON 摘要（*.log 被 .gitignore 忽略）
├─ docs/
│  ├─ 00_项目总纲与工作协议.md · 01_可行性分析报告.md · 02_需求规格说明书.md
│  ├─ 03_概要设计说明书.md · 04_详细设计说明书.md
│  ├─ 05_测试大纲.md · 06_测试报告.md · 配置项清单.md       # ← QA/交付
│  ├─ 接口与数据契约.md（v1.2）· 变更说明.md（CHG-001～005）
│  ├─ screenshots/               # 真实浏览器验收截图（2026-12-20，Playwright + 真实后端）
│  ├─ diagrams/ · prompt_sources/
└─ .gitignore                    # 忽略 node_modules/ dist/ target/ *.jar .m2repo/ *.log *.pid 等
```

> `.gitignore` 已排除依赖与构建产物（`node_modules/`、`dist/`、`target/`、`*.jar`、`.m2repo/`）及临时日志；交付时不要把 `.m2repo`/`target` 打包进版本库。

## 2. 技术栈与已验证版本

| 层 | 选型 / 已验证版本 |
|---|---|
| 后端 | Java **17**（OpenJDK 17.0.21.1）· Spring Boot **3.2.12** · MyBatis-Plus **3.5.7** · Spring Validation · Spring Data Redis（Lettuce）· jjwt **0.12.6**（HS256）· spring-security-crypto（BCrypt）· Lombok · Maven **3.9.9** |
| 数据库 / 缓存 | MySQL **8.0.44**（本机 3307）· Redis **8.0.2**（WSL Debian，127.0.0.1:6379；兼容 7.2+ 协议） |
| PC 端 | Vue **3.5.48** · Vite **6.4.6** · TypeScript **5.7.3** · vue-tsc **2.2.12** · Element Plus **2.14.10** · Pinia **3.0.4** · Vue Router **4.6.5** · Axios **1.22.0** · ECharts **5.6.0** |
| 移动 H5 | Vue **3.5.48** · Vite **7.3.8** · TypeScript **5.9.3** · vue-tsc **3.4.3** · Vant **4.10.2** · Pinia **3.0.4** · Vue Router **4.6.5** · Axios **1.22.0** · Vitest **3.2.7** + jsdom **26.1.0** + @vue/test-utils **2.4.6** |
| 部署 / 验收 | Nginx **1.26.3**（WSL）· Chrome **158.0.8127.108** + Playwright-core **1.66.1**（headless）· Node **v24.14.0** / npm **11.9.0** |
| 辅助 | Python（`oracle_dispatch.py` / `generate_seed.py`）；本机为 `D:\Anaconda\python.exe`（PATH 中的 `python`） |

完整版本、哈希与配置默认值见 [`docs/配置项清单.md`](docs/配置项清单.md)。

## 3. 环境要求

- **JDK 17**、**Maven 3.9+**（或使用本机已备好的 `tools/jdk17`、`tools/maven`，脚本默认路径，见 §5）
- **Node.js ≥ 20.19**（验证 24.14.0）、npm 11
- **MySQL 8.0**（本机演示端口 3307；默认配置 3306）
- **Redis 7.2+**（本机 8.0.2，端口 6379；WSL 中运行，需保持可达）
- 可选：**Nginx 1.26**（生产部署 / 本机 8088 临时验证）、Chrome（浏览器验收）
- 无外网依赖：前端图片全部本地 SVG，无 CDN/地图/字体外链。

## 4. 数据库初始化（MySQL 8）

演示库 `winggo`（17 单）+ 测试库 `winggo_test`。演示账号/口令均为**本机演示值**；生产必须替换。

```powershell
# 本机演示（MySQL 127.0.0.1:3307，账号 winggo / 口令 WingGoDb@2026；如端口不同用 WINGGO_DB_* 覆盖）
# 1) 一次性建账号/授权（若库用户尚未创建；库 winggo 由 schema.sql 自动 CREATE DATABASE）
$mysql = 'C:\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe'
& $mysql --host=127.0.0.1 --port=3307 --user=root --password='<root口令>' -e "CREATE DATABASE IF NOT EXISTS winggo_test CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci; CREATE USER IF NOT EXISTS 'winggo'@'%' IDENTIFIED BY 'WingGoDb@2026'; GRANT ALL PRIVILEGES ON winggo.* TO 'winggo'@'%'; GRANT ALL PRIVILEGES ON winggo_test.* TO 'winggo'@'%'; FLUSH PRIVILEGES;"

# 2) 重建演示库（schema + seed）
$root = 'C:\Users\32049\Documents\deepseek-harness\default-workspace\winggo'   # 改成你的仓库路径
& $mysql --host=127.0.0.1 --port=3307 --user=winggo --password='WingGoDb@2026' --default-character-set=utf8mb4 -e "source $($root.Replace('\','/'))/database/schema.sql"
& $mysql --host=127.0.0.1 --port=3307 --user=winggo --password='WingGoDb@2026' --default-character-set=utf8mb4 -e "source $($root.Replace('\','/'))/database/seed.sql"
```

更省事（本机演示默认 3307/winggo）：

```powershell
# 方式 A：只重建 schema+seed（不自动清 Redis）
powershell.exe -NoProfile -ExecutionPolicy Bypass -File scripts\reset-demo-db.ps1
# 方式 B：重建 schema+seed + 清空 Redis winggo:* + 等待 health.redis=UP（推荐，QA 脚本内部同款）
node scripts\verify-e2e.mjs --reset-only
```

- 默认 `application.yml` 读 **3306**（`WINGGO_DB_PORT`）。本机演示脚本（`backend-run.ps1`/`backend-test.ps1`/reset/verify）默认 **3307**；其他环境用 `WINGGO_DB_*` / `WINGGO_TEST_DB_*` 覆盖。
- `seed.sql` 时间相对执行时刻（`NOW()`），看板「今日订单 9 / 今日交易额 437.00 / 平均配送 13.9 分」等基线在**当天**执行时成立；跨午夜请重新执行 seed（或 `verify-e2e --reset`）。
- `mvn test` 只使用 `winggo_test`（`DatabaseFixture` 硬校验库名），并默认用 Redis 逻辑库 **15**；不会碰演示库 `winggo` 与 DB0。

## 5. 启动后端（8081 本机演示；默认 8080）

> 本机 **8080 被其他程序占用**，演示统一用 **8081**；默认 `application.yml` 的 `server.port` 仍为 8080。

### 方式 A（本机推荐，脚本自动设置 JDK/Maven/TEMP 与演示默认值）

```powershell
# 可选：不使用脚本内置本地演示 JWT 密钥时注入自己的（生产必须注入 ≥32 字节随机值）
$env:WINGGO_JWT_SECRET = '<至少32字节的随机密钥>'
powershell.exe -NoProfile -ExecutionPolicy Bypass -File scripts\backend-run.ps1 -Port 8081
# 如需离线/跳过构建：-SkipBuild；脚本在 target\winggo-server.jar 不存在时才会 mvn -DskipTests package
```

`scripts/backend-run.ps1` 设置：`JAVA_HOME=<workspace>\tools\jdk17\jdk-17.0.21.1+2`；`WINGGO_DB_HOST=127.0.0.1`、`WINGGO_DB_PORT=3307`、`WINGGO_DB_NAME=winggo`、`WINGGO_DB_USER=winggo`、`WINGGO_DB_PASSWORD=WingGoDb@2026`；`WINGGO_REDIS_HOST=127.0.0.1`、`WINGGO_REDIS_PORT=6379`；`WINGGO_JWT_EXPIRE_MINUTES=720`；`WINGGO_TOMCAT_BASEDIR=<server>\target\tomcat`。**`WINGGO_JWT_SECRET` 未设置时仅本地回退演示串并打印 WARNING**；生产必须自行注入。

### 方式 B（通用：自行构建并 `java -jar`）

```powershell
# 在 winggo-server 目录（构建；本机无全局 mvn 时用 scripts\backend-test.ps1 里的 JDK/Maven 路径）
cd winggo-server
$env:JAVA_HOME = '<JDK17路径>'; $env:Path = "$env:JAVA_HOME\bin;$env:Path"
mvn -B -ntp "-Dmaven.repo.local=winggo-server\.m2repo" -DskipTests package   # 或在仓库根用绝对路径
# 运行（工作目录 winggo-server，使默认 ./target/tomcat 可用；或设置 WINGGO_TOMCAT_BASEDIR）
$env:WINGGO_JWT_SECRET = '<至少32字节随机密钥>'
$env:WINGGO_DB_PORT = '3307'; $env:WINGGO_DB_PASSWORD = 'WingGoDb@2026'
& "$env:JAVA_HOME\bin\java.exe" -Dfile.encoding=UTF-8 -Duser.timezone=Asia/Shanghai -jar target\winggo-server.jar --server.port=8081
```

- 最终可执行 jar：`winggo-server/target/winggo-server.jar`（40,213,467 B，SHA-256 `9E8E7FB6BEEA28DBE8033E193176FE5296FC88D12CE52E51083F1BF2971D8F47`，20:45:58）。
- 全部环境变量与默认值见 [`docs/配置项清单.md`](docs/配置项清单.md) §3（`WINGGO_DB_*`、`WINGGO_REDIS_*`、`WINGGO_JWT_SECRET`、`WINGGO_JWT_EXPIRE_MINUTES`、`WINGGO_REDIS_FAILURE_BACKOFF_MS`、`WINGGO_SERVER_PORT`、`WINGGO_TOMCAT_BASEDIR` 等）。
- 健康检查：`GET http://127.0.0.1:8081/api/v1/health` → `{"code":0,"data":{"service":"winggo-server","status":"UP","database":"UP","redis":"UP",...}}`。Redis 不可用时仍 HTTP 200/UP，`redis` 为 `DOWN`/`DEGRADED`（降级不阻断主链路）。

## 6. 启动 PC / 移动端（开发与构建）

> Windows PowerShell 若 `npm.ps1` 被执行策略拦截，请用 `npm.cmd` 或 `node.exe "C:\Program Files\nodejs\node_modules\npm\bin\npm-cli.js" <script>`。

```powershell
# PC（开发者 5173；代理 /api → VITE_API_TARGET）
cd winggo-pc-web
npm install                              # 或 npm ci
$env:VITE_API_TARGET = 'http://127.0.0.1:8081'
npm run dev                              # http://localhost:5173
npm run build                            # vue-tsc + tsc + vite build → dist/（真实通过，见 §9）
# npm run preview                        # 仅静态预览 4173（没有 /api 代理，不能联调）

# 移动 H5（开发 5174）
cd ..\winggo-mobile-web
npm install
$env:VITE_API_TARGET = 'http://127.0.0.1:8081'
npm run dev                              # http://127.0.0.1:5174/   （开发 base=/）
npm run build                            # 生产构建 base=/m/ → dist/（入口 /m/assets/...）
npm run test                             # Vitest 53/53
# npm run preview                        # 仅静态预览 4174（无 /api 代理）
```

- PC 构建入口 `npm run build` = `node scripts/build.mjs`：依次 `vue-tsc --noEmit`、`tsc --noEmit -p tsconfig.node.json`、`vite build`；仅把 `TEMP/TMP` 隔离到工程内 `.tmp-build/` 规避本机 esbuild 清理 `%TEMP%` 的权限问题，不跳过类型检查。普通环境可用 `npm run build:raw`。
- 移动端 `npm run build` = `vue-tsc --noEmit && tsc -p tsconfig.node.json --noEmit && vite build`；`vite.config.ts` 在 production 下 `base='/m/'`。
- **生产部署（推荐 / 真实验收用）**：见 [`deploy/README.md`](deploy/README.md) —— Nginx 单 server 同时托管 PC `/`、移动 `/m/`、反代 `/api/` → `127.0.0.1:8080`（本机可临时改 8081）。
  本机验证（WSL nginx 1.26.3，临时 8088，无需 root）：

  ```powershell
  wsl -d Debian -- bash /mnt/c/Users/32049/Documents/deepseek-harness/default-workspace/winggo/deploy/verify-nginx-wsl.sh start
  # 浏览器打开 http://127.0.0.1:8088/ （PC） 与 http://127.0.0.1:8088/m/ （移动）
  node scripts/smoke-nginx.mjs --base http://127.0.0.1:8088       # 13/13
  wsl -d Debian -- bash /mnt/c/Users/32049/Documents/deepseek-harness/default-workspace/winggo/deploy/verify-nginx-wsl.sh stop
  ```

## 7. 演示账号与路由

**演示账号（统一口令 `WingGo@2026`；仅本机演示，生产必须替换）**

| 账号 | 手机号 | 角色 | 登录端 | 说明 |
|---|---|---|---|---|
| `admin` | 13900000000 | ADMIN 平台管理员 | PC | 运营概览 / 商家审核 / 菜品审核 / 订单总览 / 调度中心 / 机队与机巢 / 数据看板 |
| `merchant1` | 13900000001 | MERCHANT（已通过） | PC | 云栈轻食·东区店：接单工作台 / 菜品管理 / 店铺信息 |
| `merchant2` | 13900000002 | MERCHANT（待审核） | PC | 巷口热卤·西区店：仅可查看店铺信息；审核通过后可经营 |
| `customer1` | 13800000001 | CUSTOMER（林小满） | 移动 H5 | 主演示消费者（seed 8 单） |
| `customer2` | 13800000002 | CUSTOMER（陈一航） | 移动 H5 | 第二消费者（数据隔离演示） |

**PC 路由**（`winggo-pc-web`，登录 `/login`，未登录→`/login?redirect=...`；根路径按角色重定向）
- ADMIN：`/admin/overview` 运营概览 · `/admin/merchants` 商家审核 · `/admin/dishes` 菜品审核 · `/admin/orders` 订单总览 · `/admin/dispatch` **调度中心** · `/admin/fleet` 机队与机巢 · `/admin/dashboard` 数据看板
- MERCHANT：`/merchant/workbench` 接单工作台 · `/merchant/dishes` 菜品管理 · `/merchant/shop` 店铺信息
- 其他：`/login`；`/:pathMatch(.*)*` 404。CUSTOMER 不可登录 PC；MERCHANT 只能访问 `/merchant/*`；待审核商家仅 `/merchant/shop`。

**移动 H5 路由**（`winggo-mobile-web`，生产前缀 `/m/`，如 `/m/home`；开发时为 `/home`）
- `/login` · `/register` · `/home` 首页 · `/dish/:id` 菜品详情 · `/cart` 购物车 · `/checkout` 结算 · `/orders` 我的订单 · `/orders/:id` 订单追踪 · `/review/:orderId` 评价 · `/profile` 我的 · `/address` 地址管理 · `/merchant-apply` 商家入驻（可选，CUSTOMER）
- 底部 Tab：首页 / 订单 / 我的；未登录访问受保护页 → `/login?redirect=...`，登录后回原页。

## 8. API 概览与健康检查

- **Base**：开发 `http://127.0.0.1:5173/api/v1`（Vite 代理）、生产同源 `/api/v1`；直连后端 `http://127.0.0.1:8081/api/v1`（后端 `context-path=/api` + 控制器 `/v1/...`）。
- **无 OpenAPI / Swagger**：未引入 springdoc（契约允许）；接口说明以 [`docs/接口与数据契约.md`](docs/接口与数据契约.md) 为准（A-01～I-01 共 71 个业务接口 handler，`controller/` 下 18 个业务 Controller；另有 `common/ApiErrorController` 统一 `/error` 兜底）。本 README 不提供在线 Swagger 地址。
- **统一响应**：成功 `{code:0,message:"success",data,timestamp}`；失败 HTTP 400/401/403/404/405/409/500 + `{code,message,data?,timestamp}`（`data` 如派单无候选的 `DispatchFailureVO`）。错误码分段：10xxx 通用、20xxx 认证、30xxx 权限、40xxx 商家菜品、41xxx 地址、50xxx 订单、60xxx 派单、70xxx 机队、80xxx 配送、90xxx 评价。
- **鉴权**：`Authorization: Bearer <JWT>`（HS256）。未登录 401/20000；无效 token 401/20001；角色不符 403/30002；数据越权 403/30001。消费者/商家/管理员按角色与归属隔离。
- **主要分组**：`/health`；`/auth/*`（register/login/me/password/logout）；`/addresses`；`/public/merchants|dishes`；`/merchant-applications`；`/merchant/*`（profile/categories/dishes/orders/reviews）；`/admin/merchants|dishes|orders|nests|drones|reviews|dashboard/overview|dispatch/*`；`/orders`（创建/列表/详情/追踪/取消/确认/评价）。

```powershell
Invoke-RestMethod http://127.0.0.1:8081/api/v1/health
$login = Invoke-RestMethod -Method Post -Uri http://127.0.0.1:8081/api/v1/auth/login -ContentType 'application/json' -Body '{"account":"admin","password":"WingGo@2026"}'
$h = @{ Authorization = "Bearer $($login.data.token)" }
(Invoke-RestMethod -Uri 'http://127.0.0.1:8081/api/v1/admin/dashboard/overview' -Headers $h).data.overview   # 17 单 / 今日 9 / 完成率 35.3% / ¥437.00 / 13.9 分（干净 seed）
```

可运行脚本就是最完整的接口示例：`node scripts/lead-e2e.mjs --reset`（lead 41 项）、`node scripts/verify-e2e.mjs --reset --cleanup`（QA 51 项）。

## 9. 真实测试与验收结果（2026-12-20，QA 独立执行）

| 验证 | 命令 | 真实结果 | 证据 |
|---|---|---|---|
| 后端 `mvn test` | `powershell.exe -NoProfile -ExecutionPolicy Bypass -File scripts\backend-test.ps1`（不 `-Clean`，避免删运行中 jar） | **44 tests / 0 failures / 0 errors / 0 skipped**；`BUILD SUCCESS`，45.4s，20:49:27 | `scripts/logs/qa-mvn-test.log`；`winggo-server/target/surefire-reports/` |
| PC 构建 | `cd winggo-pc-web; npm run build` | **exit 0**：`vue-tsc`+`tsc` 0 error，`✓ built in 9.93s`，dist 68 文件 3,124,309 B | `scripts/logs/qa-pc-build.log` |
| 移动构建 + 单测 | `cd winggo-mobile-web; npm run build; npm run test` | **build exit 0**（1.86s，78 文件 626,206 B）；**Vitest 4 files / 53 tests passed** | `scripts/logs/qa-mobile-build.log`、`qa-mobile-test.log` |
| QA 独立接口 E2E | `node scripts/verify-e2e.mjs --reset --json=scripts/logs/verify-e2e-result.json` | **51/51 PASS，0 failed**（3.1s，20:53:46）；含 oracle 逐机一致、全链路电量/轨迹、异常/审核/机队/看板对 DB | `scripts/logs/qa-verify-e2e.log`、`verify-e2e-result.json` |
| lead 独立 E2E（lead 执行） | `node scripts/lead-e2e.mjs --reset` | **41/41 PASS，0 failed**（最终 jar；lead 执行，非 QA 执行） | `winggo_runtime/lead-e2e-final.log` |
| Nginx 部署 | `deploy/verify-nginx-wsl.sh start` + `node scripts/smoke-nginx.mjs --base http://127.0.0.1:8088` | **13/13 PASS**（nginx 1.26.3 临时实例；标准配置 `nginx -t` 通过） | `scripts/logs/qa-nginx-smoke.log`、`nginx-smoke-result.json`；`deploy/README.md` |
| 真实浏览器双端 UI | `node scripts/smoke-ui.mjs --reset`（需先起 8088 nginx） | **20/20 步 PASS**（详见下方与 `docs/06_测试报告.md`）；0 pageerror、0 console error、0 4xx/5xx；17 张采集、保留 15 张代表截图 | `scripts/logs/qa-ui-smoke.log`、`ui-smoke-result.json`、`docs/screenshots/` |
| 回归（修复后） | 以上全量重跑 | 全绿；无未关闭产品 BUG（BUG-001/002/003 由后端测试记录并已修复） | `winggo-server/TEST_RESULTS.md`、`docs/06_测试报告.md` |

**真实浏览器双端验收覆盖**（`scripts/smoke-ui.mjs`，生产构建 + Nginx 8088 + 真实后端 8081，无任何 API 拦截）：移动 customer1 登录→首页→黑椒牛肉卷饼加购→购物车→结算（默认地址+备注）→真实下单 #18 → PC merchant1 工作台接单（二次确认）→上报出餐→移动端 2s 轮询自动变「等待无人机派单」→ PC admin 运营概览→订单总览→调度中心候选（7 架/3 架满足，展开 7 架原因）→自动派单 DRN-001→「装餐完成·起飞」→移动端看到「无人机配送中」+ 航线/航迹/图例→轨迹抽屉（2s 轮询/56%/9 航点）→「开始降落」→「确认送达」→移动端「确认收货」→5 星+3 标签+文字评价→订单详情 5.0→ PC「确认返航到位」→「充电完成·恢复待命」→ 异常闭环（登记→恢复→再登记→关闭取消+模拟退款）→ 商家审核通过 merchant2 → 菜品审核通过「酸梅汤」→ 机队 → 看板 5 图（18 单/完成 7/取消 3/异常 1）。

**未执行 / 待人工验收**（不夸大）：真机 iOS/Android（仅 Chrome 桌面内核 375×812 视口模拟）、Firefox/Safari 兼容、完整无障碍/读屏、压力/高并发压测（仅 2 并发级别后端测试）、多实例部署/分布式序列、HTTPS/公网云主机 Nginx、Windows 原生 Nginx 部署、全量人工 768–1199 视觉走查。详见 `docs/06_测试报告.md` §7。

## 10. 演示脚本（3 分钟 PC + 3 分钟移动 / 双端 6 分钟）

> 前置：`node scripts/verify-e2e.mjs --reset-only` 恢复干净 seed（17 单）；8081 健康 UP/UP/UP；Nginx 8088 已启动（`deploy/verify-nginx-wsl.sh start`）。用浏览器分别打开 PC `http://127.0.0.1:8088/`、移动 `http://127.0.0.1:8088/m/`。也可用开发端口 5173/5174（`VITE_API_TARGET=http://127.0.0.1:8081`）。

**A. PC 端 3 分钟（管理员 / 商家）**
1. **登录与概览**（0:00–0:20）：`/login` 点「平台管理员」→ 进入工作台 → 运营概览：待派 4、进行中 2、异常 1；今日 9 单 / ¥437.00 / 完成率 35.3% / 平均 13.9 分；待审核商家 1、菜品 6。
2. **调度中心·可解释派单**（0:20–1:10）：左侧「调度中心」→ 选待派订单（如 `WG202612200003`，650g）→ 候选：7 架 / 2 架满足（DRN-001 → DRN-002），展开「未通过硬条件的候选」看 DRN-003 电量不足 / DRN-005 状态非待命 / DRN-007 机巢已停用 → 自动派单（或选候选机「人工派单」二次确认）→ 用「装餐完成·起飞 → 到达上空·开始降落 → 确认送达 → 确认返航到位 → 充电完成·恢复待命」逐段推进（每步二次确认）；看地图轨迹 5→9→11→16 点、电量 92→74.45→72.95→57.35→100%；打开「轨迹与时间线」抽屉看 2 秒轮询。
3. **异常**（1:10–1:40）：选一笔待派订单 →「登记异常」填原因 → 异常队列中「恢复为待派单」→ 重新出现候选；再次「登记异常」→「关闭异常并取消订单」→ 展示已取消与模拟退款编号。
4. **审核 / 机队 / 看板**（1:40–2:40）：「商家审核」打开巷口热卤·西区店 → 选「通过入驻申请」填意见 → 提交；「菜品审核」审核「酸梅汤」；「机队与机巢」看 3 巢/7 机、切换无人机页签；「数据看板」5 张图 + 手动刷新。
5. **商家工作台**（2:40–3:00）：退出 → 登录 `merchant1`（或另开无痕窗口）：接单工作台有 `WG202612200001` 待接单 → 接单 → 备餐中 → 上报出餐 → 待派送；菜品管理 / 店铺信息（评分 4.3/3 条评价）。

**B. 移动端 3 分钟（消费者 customer1）**
1. 打开 `/m/` → 登录 `customer1`（一键填入）→ 首页 7 菜 / 1 商家 → 搜索「卷饼」（3 条）/ 分类「鲜榨饮品」。
2. 「黑椒牛肉卷饼」→ 加购 1 份 → 购物车 → 结算（默认地址「东区 3 号学生公寓 412 室」，可切换地址/备注）→ 提交 → 下单成功，订单追踪「等待商家接单」（模拟支付，¥22.50）。
3. 另开 PC 端用 `merchant1` 接单→出餐 → 手机不刷新，2 秒内变「等待无人机派单」；PC 管理员自动派单并「装餐完成·起飞」→ 手机变「无人机配送中」，地图显示完整航线/已走路迹/当前位置/图例与电量；「开始降落」→「确认送达」→ 手机「无人机返航中」→「确认收货」→「去评价」→ 5 星 + 标签 + 文字 → 已评价（详情 5.0）。
4. 其他：订单列表 全部/进行中/已完成/已取消/异常 筛选；个人中心→地址管理（新增/设默认/编辑/删除）；个人中心→商家入驻申请（可选，提交后待审核）；`customer2` 登录看不到 `customer1` 的订单（数据隔离）。
5. 收尾：`node scripts/verify-e2e.mjs --reset-only` 恢复 17 单干净 seed + 清 Redis。

> 分端详细演示脚本：PC 见 [`winggo-pc-web/README.md`](winggo-pc-web/README.md) §6；移动见 [`winggo-mobile-web/README.md`](winggo-mobile-web/README.md)。双端全自动等价流程：`node scripts/smoke-ui.mjs --reset`（真实写库，结束后务必重置）。

## 11. 已实现 / 未实现与限制

**已实现（与契约 v1.2 对齐，71 个接口 handler）**
- FR-01 公开菜单/搜索/分类、购物车（单商家、本地持久化）、结算、服务端重算金额/重量快照、`requestId` 幂等、模拟支付
- FR-02 商家接单/拒单（必填原因）/上报出餐、本店隔离、状态非法拒绝
- FR-03 候选 7 机逐机判定（状态/机巢/电量/载重）、排序与原因、无候选 60000 + 全部解释、自动/人工派单、幂等、Redis 短锁 + DB 条件更新 + 唯一索引并发保护
- FR-04 六态链路（LOADING→DELIVERING→LANDING→RETURNING→CHARGING→COMPLETED）、`allowedEvents` 驱动推进、16 点模拟轨迹、逐段扣电、订单时间线、双端 2 秒轮询与终态停止、SVG 沙盘与轨迹抽屉
- FR-05 确认收货（仅本人 DELIVERED）、评价（仅 COMPLETED 一次、1–5 星、标签/文字）、商家评价摘要、公开评分同步
- FR-06 机巢/无人机 CRUD、容量/唯一/引用保护、运行态字段保护（70015）、启停与机队实时卡片
- FR-07 看板 5 指标 + 5 图（状态环图/7 日趋势/机队状态/平均电量仪表/商家 Top5）+ 热销菜品 Top5，空库 0/空数组，30s 缓存并随状态/审核/机队变更失效
- FR-08 JWT + BCrypt、角色与数据隔离（401/403/30001/30002）、手机号脱敏、注册/登录/改密、地址 CRUD/默认/上限/归属
- FR-09 商家入驻申请/审核/通过升级、菜品审核/驳回原因/编辑重置待审/上下架/软删除/分类 CRUD
- FR-10 取消（未起飞可取消并释放无人机/任务；起飞后 50006）、拒单、无候选、非法状态、异常登记/恢复（READY/LOADING）/关闭（空中异常只可关闭）、模拟退款编号
- 可靠性：Redis Cache-Aside、失效后回填、派单锁降级、Redis 故障快速退避（BUG-003 修复）、健康检查不因 Redis 失败而 500
- 工程：README/契约/变更说明/测试大纲/测试报告/配置项清单/部署配置；三套真实构建；44 后端测试、53 移动单测、51 QA E2E、41 lead E2E、13 Nginx、20 步真实浏览器验收（15 张代表截图）

**未实现（契约允许，如实标注）**
- 自动定时推进、顺路合并、已派单后的改派（改派仅支持 READY 阶段人工选机）
- 真实支付/退款渠道、真实无人机/遥测/飞控/空域、真实地图 SDK、真实短信、文件/图片上传（菜品/店铺图为本地 SVG 占位）
- 优惠券/会员/积分/推荐算法/多租户/骑手端/小程序/原生 App/微服务/K8s
- OpenAPI / Swagger UI；多实例订单号分布式序列、多实例派单锁压测、主从/备份/监控告警
- 真机移动端/跨浏览器/无障碍完整审计/压测（见 §9 未执行清单）

**已知限制 / 注意**
- 单实例演示：订单号 `WG+yyyyMMdd+4位` 由 JVM 锁 + 当日最大号 +1 + 唯一约束生成；多实例需外部序列/冲突重试（未做）。
- 种子基线（今日 9 单、¥437.00、13.9 分、待派 4 等）依赖 seed 在当天执行；跨午夜请重跑 seed。
- 看板/订单详情/无人机实时有 Redis 短缓存（30s/30s/120s），状态变更会失效；若外部直接改库，需等 TTL 或清 `winggo:*`。
- 看板「今日交易额/完成率」等口径按契约 v1.1/v1.2（排除取消/异常等），以接口返回为准。
- 模拟边界：所有轨迹/电量/ETA/支付/退款均为演示数据；界面显著标注「教学模拟」。
- 本机 8080 被 Steam 占用；演示用 8081，Nginx 标准配置默认上游 8080，需按 deploy/README 改一行或用 8080。
- 本机 window 环境：`%TEMP%`/用户 `.m2` 写权限受限（已由脚本/构建包装器规避）；Git 位于 WSL，已提交 `2e0461d`（基线）→ `d25c6b4`（文档）→ `5d47be9`（后端）→ `0e44206`（PC）→ `66267b3`（移动）→ `cefedbd`（QA/交付），最终报告提交见 `git log`；WSL Redis 会随 WSL 空闲断开（见 FAQ）。

## 12. 常见问题（FAQ）

| 问题 | 处理 |
|---|---|
| **WSL Redis 6379 从 Windows 不可达 / `health.redis=DOWN`** | WSL 空闲会停；先在后台保持存活：`wsl -d Debian -- sh -lc "redis-cli ping; exec sleep 86400"`（另开一个终端/后台作业）。等 1–5 秒 `health.redis` 回到 `UP`；Redis 不可用期间后端仍可降级查库（`verify-e2e` 的 TC-01 要求 redis=UP，会自动等待最多 15s）。避免在跑 E2E 前用 `wsl redis-cli` 清键（可能抖动转发）——用 `node scripts/verify-e2e.mjs --reset-only`（TCP 直连清 `winggo:*`）。 |
| **Windows 8080 被占用（本机是 Steam）** | 后端 `scripts\backend-run.ps1 -Port 8081`（或 `--server.port=8081`）；PC/移动 dev：`$env:VITE_API_TARGET='http://127.0.0.1:8081'`；Nginx：把 `deploy/nginx.conf` 的 `proxy_pass http://127.0.0.1:8080;` 改成 8081（仅此一行）。 |
| **`npm.ps1` 无法加载 / 被执行策略阻止** | 用 `npm.cmd run build`，或 `node "C:\Program Files\nodejs\node_modules\npm\bin\npm-cli.js" run build`；`.ps1` 用 `powershell.exe -NoProfile -ExecutionPolicy Bypass -File ...`。 |
| **PC `npm run build` 报 esbuild `Access is denied`（`%TEMP%`）** | 已内置 `scripts/build.mjs` 将 TEMP/TMP 指向 `.tmp-build/`；直接 `npm run build` 即可；普通环境可用 `npm run build:raw`。 |
| **`reset-demo-db.ps1` 在旧 PowerShell 乱码/语法错** | 文件已带 UTF-8 BOM，用 `powershell.exe -NoProfile -ExecutionPolicy Bypass -File scripts\reset-demo-db.ps1`；或 `node scripts\verify-e2e.mjs --reset-only`（同时清 Redis，推荐）。 |
| **`mvn clean` / 重新 package 时 jar 被占用** | 8081 运行中锁定 `target\winggo-server.jar`：先停 java 再构建；或 `-Dwinggo.jar.name=winggo-server-v2` 生成新名（见 TEST_RESULTS）。**不要**在 8081 运行时跑 `scripts\backend-test.ps1 -Clean`。 |
| **前端 4173/4174 preview 打开后接口 404** | `vite preview` 是纯静态预览，没有 `/api` 代理；联调用 `npm run dev` + `VITE_API_TARGET=8081`，或本机 Nginx 8088（`deploy/README.md`）。 |
| **`backend-test.ps1 -Clean` 之后 8081 挂了/ jar 没了** | `-Clean` 会删 `target/`；先停后端或改用不带 `-Clean` 的 `mvn test`；重建：`scripts\backend-run.ps1 -Port 8081`（缺 jar 会自动 package）或 `mvn -DskipTests package`。 |
| **看板/概览数字与数据库暂时不一致** | 看板 30s Redis 缓存（状态/审核/机队变更会失效；外部直接改库不会）；点「刷新」或等 TTL，或 `verify-e2e --reset-only` 清 `winggo:*`。 |
| **跨午夜后看板「今日」不对** | seed 时间是相对 `NOW()` 的；重跑 `node scripts\verify-e2e.mjs --reset-only` 后再验收。 |
| **`verify-e2e` 报 TC-01 redis=DOWN 或连接 6379 ECONNREFUSED** | 见第一条：确保 WSL 存活、`Test-NetConnection 127.0.0.1 -Port 6379` 通、`/api/v1/health` 的 redis=UP 再跑；`--reset` 会把演示库重建。 |
| **8088 Nginx 起不来 / 502** | 先确认 8081 后端健康；`deploy/verify-nginx-wsl.sh start` 会自动用 WSL 默认网关 :8081 作为上游（WSL2 NAT 下 `127.0.0.1` 是 WSL 自己）；查看 `/tmp/winggo-nginx-verify/error.log`；停止：`... verify-nginx-wsl.sh stop`。系统 80 端口默认 nginx 不受影响。 |
| **为什么 Git 命令在 PowerShell 里找不到** | Windows PATH 无 git，但 WSL Debian 已安装；用 `wsl.exe -e bash -lc "cd /mnt/c/.../winggo && git log --oneline"` 查看提交。仓库提交：`2e0461d` 基线、`d25c6b4` 文档、`5d47be9` 后端、`0e44206` PC、`66267b3` 移动、`cefedbd` QA/交付；二进制另以 jar SHA-256、dist 哈希与构建时间标识。 |
| **JDK/Maven 不在 PATH** | 设置 `WINGGO_JDK_HOME`、`WINGGO_MVN_CMD` 指向本机安装；脚本默认使用 `<workspace>\tools\jdk17\jdk-17.0.21.1+2`、`<workspace>\tools\maven\apache-maven-3.9.9\bin\mvn.cmd`，本地仓库 `winggo-server\.m2repo`。 |
| **seed 口令/演示账号** | 统一 `WingGo@2026`；账号 `admin`、`merchant1`、`merchant2`、`customer1`、`customer2`。手机号登录可用 `13800000001`（customer1）等。 |

## 13. 测试命令速查

```powershell
# 0) 干净 seed + 清 Redis（跑验收前/后都执行）
node scripts\verify-e2e.mjs --reset-only

# 1) 后端测试（winggo_test；不使用 -Clean 时不会删 target/）
powershell.exe -NoProfile -ExecutionPolicy Bypass -File scripts\backend-test.ps1

# 2) 前端构建 / 移动单测
cd winggo-pc-web; npm run build
cd ..\winggo-mobile-web; npm run build; npm run test; cd ..

# 3) QA 独立接口 E2E（51 项；--cleanup 在结束时恢复 seed+清 Redis，--json 保存结果）
node scripts\verify-e2e.mjs --reset --cleanup --json=scripts/logs/verify-e2e-result.json
#    对照 lead 独立 E2E（41 项）
node scripts\lead-e2e.mjs --reset
#    独立派单 oracle（只读 MySQL 重算）
python scripts\oracle_dispatch.py

# 4) Nginx（先起 8088）与浏览器双端验收（会真实写库；结束时 --reset-only 恢复）
wsl -d Debian -- bash /mnt/c/Users/32049/Documents/deepseek-harness/default-workspace/winggo/deploy/verify-nginx-wsl.sh start
node scripts\smoke-nginx.mjs --base http://127.0.0.1:8088
node scripts\smoke-ui.mjs --reset
wsl -d Debian -- bash /mnt/c/Users/32049/Documents/deepseek-harness/default-workspace/winggo/deploy/verify-nginx-wsl.sh stop
node scripts\verify-e2e.mjs --reset-only      # 收尾：恢复干净 seed + 清 Redis

# 5) 健康检查
Invoke-RestMethod http://127.0.0.1:8081/api/v1/health
```

> `verify-e2e.mjs` 会真实写演示库并在结束时用 `--cleanup` 恢复 seed；`smoke-ui.mjs` 同样真实写库，跑完请 `verify-e2e.mjs --reset-only`。`scripts/logs/` 留存每次真实执行的日志与 JSON 摘要。

## 14. 文档索引

| 文档 | 内容 |
|---|---|
| [`docs/00_项目总纲与工作协议.md`](docs/00_项目总纲与工作协议.md) | 冻结口径、角色、FR-01～FR-10、状态机与 Redis 约定 |
| [`docs/01_可行性分析报告.md`](docs/01_可行性分析报告.md) · [`02_需求规格说明书.md`](docs/02_需求规格说明书.md) · [`03_概要设计说明书.md`](docs/03_概要设计说明书.md) · [`04_详细设计说明书.md`](docs/04_详细设计说明书.md) | 可行性、需求、概要/详细设计（含追溯、表结构、状态机、接口） |
| [`docs/接口与数据契约.md`](docs/接口与数据契约.md) | v1.2 接口/字段/错误码/状态迁移/校验规则（A-01～I-01） |
| [`docs/变更说明.md`](docs/变更说明.md) | CHG-001～CHG-005 口径澄清与实现边界 |
| [`docs/05_测试大纲.md`](docs/05_测试大纲.md) | 测试范围/策略/环境/用例（TC，含实际结果）/追溯/缺陷分级 |
| [`docs/06_测试报告.md`](docs/06_测试报告.md) | 真实环境、命令、统计、缺陷、典型记录、回归、未执行风险与结论 |
| [`docs/配置项清单.md`](docs/配置项清单.md) | 版本、端口、环境变量默认值、构建产物 SHA/大小、演示账号、脱敏说明 |
| [`deploy/README.md`](deploy/README.md) | Nginx 目录布局、配置说明、WSL 验证结果与限制 |
| [`docs/screenshots/`](docs/screenshots/) | 2026-12-20 真实浏览器验收截图（PC 1440 + 移动 375） |
| [`winggo-pc-web/README.md`](winggo-pc-web/README.md) · [`winggo-mobile-web/README.md`](winggo-mobile-web/README.md) · [`winggo-server/README.md`](winggo-server/README.md) | 各端工程说明、路由/API/演示脚本/构建记录 |
| `winggo-server/TEST_RESULTS.md` · `winggo-pc-web/BUILD_RESULTS.md` · `winggo-mobile-web/BUILD_RESULTS.md` | 各 owner 的真实测试/构建记录（BUG-001/002/003、只读联调、移动真实联调 12/12） |
| [`docs/screenshots/README.md`](docs/screenshots/README.md) | 截图清单、拍摄环境、对应验收步骤与限制（真实截图，无 mock） |
