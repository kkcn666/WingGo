# 翼递 WingGo · 移动端真实构建 / 测试 / 联调记录（BUILD_RESULTS）

> 记录时间：2026-12-20（Asia/Shanghai）
> 工程：`winggo-mobile-web`（Vue 3 + Vite + TypeScript + Vant 4 + Pinia + Vue Router + Axios）
> 原则：以下全部为**真实执行**结果；未执行 / 未通过项明确标注，不把样例数据 QA 当作真实后端联调。

## 0. 结果速览

| 项目 | 结果 | 证据 |
|---|---|---|
| `npm install` | ✅ 完成（首次 224 包 + 新增 playwright-core 1 包；最终 `up to date`） | `qa-artifacts/logs/final-install.log`；第 2 节 |
| `npm run type-check` | ✅ 通过（exit 0，无 TS 报错） | `qa-artifacts/logs/final-type-check.log` |
| `npm run build` | ✅ 通过（exit 0；511 modules；2.23s；`base=/m/`） | `qa-artifacts/logs/final-build.log` |
| `npm run test` | ✅ **53 / 53** 通过（4 个文件） | `qa-artifacts/logs/final-test.log` |
| 自动化视觉/交互 QA（样例数据拦截，**非真实联调**） | ✅ **24 / 24 步**，45 张截图；Chrome 158 headless；375 / 430 / 1280 | `qa-artifacts/mock/report.json`、`qa-artifacts/mock/*.png`、`qa-artifacts/logs/final-qa-mock.log` |
| **真实后端联调**（8081 真实 winggo-server，**无任何拦截**） | ✅ **12 / 12 步**通过；24 张真实截图；真实创建订单 #18、取消 #19、评价 #4、入驻申请 #3、注册用户 #6；结束后已重置演示库与 Redis | 第 5 节；`qa-artifacts/real/report.json`、`qa-artifacts/real/*.png`、`qa-artifacts/logs/real-qa.log` |
| 真机 375px 人工验收 | ⏳ 待人工验收（Chrome 自动断言已过；真机 / iOS Safari 未做） | README §6 |

> **重要边界**：`scripts/qa-visual.cjs` 是 **QA 脚本**，通过 Playwright route 拦截返回契约形状的样例数据来验证页面视觉与前端交互；**应用源码不包含 mock 数据**。真实后端联调使用 `scripts/qa-real.cjs`，不拦截任何 API，所有数据写入真实 `winggo` 库，结果单独记录在第 5 节。
>
> 测试数说明：lead 消息里提到的「51 tests」是加入 `SafeImage` 组件回退测试前的旧数；最终真实执行是 **53 tests**（4 个文件：cart 13 / orderStatus 15 / utils 17 / components 8），见第 4 节与 `qa-artifacts/logs/final-test.log`。

## 1. 环境

| 项 | 值 |
|---|---|
| 时间 | 2026-12-20 20:1x–20:45（Asia/Shanghai） |
| OS / Shell | Microsoft Windows 11 家庭中文版 / Windows PowerShell 5.1 |
| Node / npm | `v24.14.0` / `11.9.0`（npm 通过 `node.exe .../npm/bin/npm-cli.js` 调用，npm.ps1 被执行策略阻止） |
| 浏览器（自动 QA） | Google Chrome `158.0.8127.108`（headless，Playwright-core `1.66.1`） |
| 构建工具 | Vite `7.3.8`、`@vitejs/plugin-vue 6.1.2`、TypeScript `5.9.3`、vue-tsc `3.4.3`、unplugin-vue-components `29.2.0` |
| 运行时依赖 | vue `3.5.48`、vue-router `4.6.5`、pinia `3.0.4`、vant `4.10.2`、axios `1.22.0` |
| 测试 | Vitest `3.2.7`、jsdom `26.1.0`、`@vue/test-utils 2.6.0` |
| 后端（真实联调用） | `winggo-server`（Spring Boot，`/api/v1`），**新包 20:33:20 生成的 `winggo-server.jar`**；本机 `http://127.0.0.1:8081`（8080 被其它程序占用），MySQL `127.0.0.1:3307/winggo`，Redis `127.0.0.1:6379` |
| 开发服务 | `http://127.0.0.1:5174`（Vite dev，`base='/'`，`/api` 代理；真实联调时 `VITE_API_TARGET=http://127.0.0.1:8081`） |

## 2. 依赖安装

命令（工作目录 `winggo-mobile-web`）：

```powershell
& 'C:\Program Files\nodejs\node.exe' 'C:\Program Files\nodejs\node_modules\npm\bin\npm-cli.js' install --no-audit --no-fund
```

- 首次安装：`added 224 packages in 1m`（exit code 0）。
- 首次安装有 npm 警告（非致命）：`EBADENGINE`（传递依赖 `nopt@10.0.1` / `abbrev@5.0.0` 要求 Node `^22.22.2 || ^24.15.0`，本机 `v24.14.0` 略低）；`deprecated whatwg-encoding`、`deprecated glob@13.0.7`。未影响安装、类型检查、构建、Vitest 与浏览器运行。
- 追加 QA 依赖：`playwright-core@^1.56.1`（解析为 1.66.1，`added 1 package in 3s`），仅用于 `scripts/qa-visual.cjs` / `scripts/qa-real.cjs`，不进入生产包。
- 最终 `npm install`：`up to date in 1s`。锁文件 `package-lock.json` 已生成。
- 依赖选择：Vite 7.x / Vue Router 4.x / Pinia 3.x / TS 5.9 均为稳定兼容线（未使用 Vite 8 / TS 7 / Vue Router 5 等更新主版本）。

## 3. 类型检查与生产构建

命令：

```powershell
& 'C:\Program Files\nodejs\node.exe' 'C:\Program Files\nodejs\node_modules\npm\bin\npm-cli.js' run type-check
& 'C:\Program Files\nodejs\node.exe' 'C:\Program Files\nodejs\node_modules\npm\bin\npm-cli.js' run build
```

`package.json` 脚本：
- `type-check`: `vue-tsc --noEmit && tsc -p tsconfig.node.json --noEmit`
- `build`: `vue-tsc --noEmit && tsc -p tsconfig.node.json --noEmit && vite build`

**真实结果（最终一次，exit code 0）：**

```
> winggo-mobile-web@1.0.0 type-check
> vue-tsc --noEmit && tsc -p tsconfig.node.json --noEmit
（无输出，exit 0）

> winggo-mobile-web@1.0.0 build
> vue-tsc --noEmit && tsc -p tsconfig.node.json --noEmit && vite build
vite v7.3.8 building client environment for production...
transforming...
✓ 511 modules transformed.
rendering chunks...
dist/index.html                                                           0.90 kB │ gzip:  0.58 kB
dist/assets/index-CrpPA81g.css                                           88.55 kB │ gzip: 38.90 kB
dist/assets/index-D0-xtiPb.js                                           193.24 kB │ gzip: 74.64 kB
dist/assets/OrderDetailView-B6nBLZqH.js                                  36.73 kB │ gzip: 12.99 kB
dist/assets/MerchantApplyView-hxtuMvpe.js                                16.47 kB │ gzip:  5.66 kB
dist/assets/CheckoutView-1_7HIKrj.js                                     14.18 kB │ gzip:  5.72 kB
dist/assets/HomeView-D9_U83kk.js                                         13.43 kB │ gzip:  5.45 kB
dist/assets/OrdersView-BnvunHlX.js                                       11.55 kB │ gzip:  4.72 kB
dist/assets/ReviewView-DrYaTPLp.js                                        9.17 kB │ gzip:  4.05 kB
dist/assets/RegisterView-Dbsf85c_.js                                      8.67 kB │ gzip:  3.44 kB
dist/assets/DishDetailView-CGYvErW3.js                                    7.23 kB │ gzip:  3.20 kB
dist/assets/CartView-0Z8UqFD9.js                                          6.99 kB │ gzip:  3.15 kB
dist/assets/ProfileView-CCkJdAjp.js                                       6.74 kB │ gzip:  3.03 kB
dist/assets/LoginView-vHwolF56.js                                         6.33 kB │ gzip:  2.89 kB
...（其余页面 chunk 省略）
✓ built in 2.23s
```

（完整输出见 `qa-artifacts/logs/final-build.log`。）

**产物核查：**
- `dist/index.html`：`<script src="/m/assets/index-D0-xtiPb.js">`、`<link rel="stylesheet" href="/m/assets/index-CrpPA81g.css">`、`favicon href="/m/favicon.svg"` → 生产 `base: '/m/'` 生效。
- `dist/images/` 共 **16** 个本地占位 SVG（`dish-01..14`、`merchant-01..02`），`dist/favicon.svg` 存在；`dist` 共 78 个文件、约 0.60 MB（未压缩）。
- 图标字体：Vant CSS 内为 base64 data-URI woff2（无外网 CDN）；构建产物与页面运行均未请求任何外网图片/字体/地图。
- 构建过程中修复过的真实问题（均修复后通过）：
  1. Axios 1.22 的 `get<unknown, T>` 返回 `AxiosResponseResult`，请求封装按业务 `T` 断言（运行期由响应拦截器解包 `data`）。
  2. `loadEnv` 需从 `vite` 引入、`defineConfig` 从 `vitest/config` 引入。
  3. `<script setup>` 不能 `export` 常量：`CAMPUS_SPOTS` 移至 `src/utils/campusSpots.ts`。
  4. 未使用变量（`isPending`）清理；测试环境关闭 Vant 样式自动引入（`VantResolver({ importStyle: mode !== 'test' })`）以避开 Node 直接加载 `.css`。

## 4. 单元 / 组件测试（Vitest）

命令：`npm run test`（`vitest run`）；环境 jsdom；配置见 `vite.config.ts` 的 `test` 字段。

**真实结果（最终一次，exit code 0）：**

```
 ✓ tests/orderStatus.spec.ts (15 tests) 7ms
 ✓ tests/utils.spec.ts (17 tests) 10ms
 ✓ tests/cart.spec.ts (13 tests) 14ms
 ✓ tests/components.spec.ts (8 tests) 46ms

 Test Files  4 passed (4)
      Tests  53 passed (53)
   Start at  20:44:26
   Duration  2.37s
```

覆盖摘要（均为断言，不是快照）：
- `tests/cart.spec.ts`（13）：同菜品合并、单商家 conflict 不改原车、`replace` 清空切换、99 上限夹取、整数分金额（0.1+0.2=0.3）、勾选/全选/半选、`selectedCount/selectedAmount`、`removeItems` 只移除已结算、重复加购刷新快照、localStorage 持久化与恢复、损坏 JSON 回退、清洗（丢弃非法项/合并重复/单商家只留第一个/数量夹取）、`clear` 后刷新；以及 `removeItem`、`setQuantity` 夹取等。
- `tests/orderStatus.spec.ts`（15）：进行中/终态口径、可取消兜底集合、中文标签与色调、时间线事件/角色/支付状态标签、`buildOrderSteps`（进行中/已完成/取消-出餐前/取消-已派单/异常/空 timeline 回退）、`getPhaseCopy`（取消/异常/完成/各阶段/返航）、`getEtaCopy`（去程/返航/充电/终态）、`isActionAllowed`（显式 false 优先、缺失回退）。
- `tests/utils.spec.ts`（17）：金额/千分位/重量/销量/评分/脱敏/时间格式化；用户名/手机号/密码/收货人/地址/坐标校验；`requestId` 生成（≤64、唯一）、同签名复用、签名变化换新、损坏缓存降级；16 点航线标记（kind 优先，0/4/10 回退为纯 `{x,y}`）；平滑路径、航向角度、坐标夹取；本地图片 `resolveImageUrl`；`safeRedirect` 安全跳转与 `queryString`。
- `tests/components.spec.ts`（8）：`StarRating`（5 颗按钮、点击 emit、只读 aria-label）、`CheckBox`（切换 emit、`mixed` 半选、禁用不触发）、`PriceText`（整数/小数拆分、aria-label、尺寸类）、`OrderStatusTag`（后端 label 优先、色调 class）、`SafeImage`（空 src 占位、error 回退 `is-failed`、正常加载 `is-loaded`）。

## 5. 真实后端联调（8081 真实 winggo-server，无任何 API 拦截）

脚本：`scripts/qa-real.cjs`（真实 Chrome 375×812、真实 Vite dev 代理、真实后端 8081；状态推进由脚本直接调用真实 merchant/admin 接口，模拟 PC 端操作；移动端只通过自己的 2 秒轮询感知变化）。
真实结果：**12 / 12 步通过**，24 张真实截图（`qa-artifacts/real/`），`report.json` 记录 75 次真实 API 调用、`pageErrors=0`、`consoleErrors=0`。最终一次运行日志：`qa-artifacts/logs/real-qa.log`。

### 5.1 联通过程中真实遇到并处理的问题（如实保留）

1. **旧 jar 500（非移动端问题，已由 backend 更新）**：20:26 首次用 20:21:30 的旧 `winggo-server.jar` 启动 8081；健康检查、登录、公开菜单、地址、`/auth/me` 正常，但 `GET /orders` 返回 `500 / code 10004`，服务端日志 `Unknown column 'energy_per100_units'`。`Drone.java` 20:22:10 已修复，属旧包；释放 8081 并通知 backend。backend 20:33:20 重新打包（40.2MB），新包就绪后修复。
2. **测试脚本自身 2 处修正**（非应用 bug）：
   - 真实搜索「卷饼」命中 3 条（黑椒牛肉卷饼、藤椒鸡丝卷饼，以及描述含「卷饼」的双人轻食拼盘）；脚本初版误写 2，已改为 3。
   - 地图 DOM 断言用 `.dmap__route/.dmap__traveled` 选择器，组件原路径未加 class；已在 `DeliveryMap.vue` 给两条 `<path>` 加上语义 class（同时在自动 mock QA 中可用），不改渲染逻辑。
3. **`GET /orders/{id}` 的 2.4s 延迟与 Redis/WSL 转发（环境问题，非移动端轮询 bug）**：
   - 联调中曾出现 `真实 tracking 轮询应增长（7 → 7）` 失败。排查：跟踪请求本身 7–10ms，但 `GET /orders/{id}` 固定 ~2420ms（直连 8081 与经 Vite 代理相同）；`/orders` 列表、`/addresses`、`/public/*` 均 3–10ms。移动端串行轮询（本轮订单详情+tracking 完成后再排下一轮）因此节拍被拉到 ~4.4s，2.5s 断言窗口内看不到新 tracking 请求。
   - 同时健康检查显示 `redis=DOWN`（Windows→WSL 6379 转发短暂中断，与当时使用 `wsl redis-cli` 清理键的操作相关；约 50s 后自动恢复 `redis=UP`）。Redis 恢复后复测：`GET /orders/18` 10/4/7ms、`/orders/8` 7/5/5ms、tracking 6–8ms、`GET /orders` 8–10ms。
   - Redis 为 UP 后，同一断言通过：2.5s 内 tracking 请求 `6 → 8`（真实 2s 节奏）；随后隐藏 2.5s `8 → 8`、恢复 1.1s 内 `8 → 9`；进入 `COMPLETED` 后 2.6s 内 `12 → 12` 停止。
   - 收尾清理改用 **TCP 直连 Redis 的 `scripts/qa-clear-redis.cjs`**（不经过 `wsl`），之后健康检查保持 `database=UP, redis=UP`。**教训/限制**：本机环境不要在用 `wsl redis-cli` 后立刻跑 E2E；等 `health.redis=UP` 再跑。应用侧轮询为串行（上一轮完成后 2s 再排下一轮，避免请求叠加）；后端健康时实测 tracking 间隔约 2s，若 `/orders/{id}` 变慢会自然拉长总周期。
   - 后端随后（20:45:58）提供 **v2 jar**（`winggo-server-v2.jar`，Redis 失败熔断退避 + Redis 超时 500ms / connect 300ms，44 tests 全绿）以消除 Redis 抖动时的 2.4s；按 lead 指示无需再用旧包复跑，移动端 12/12 证据来自 **20:33:20 jar + Redis UP**，v2 未由移动端复测（由 backend 44 tests 验证；标准 `winggo-server.jar` 由 backend 替换并重启 8081）。
4. **`AddressVO.isDefault` 为 1/0（后端按 docs/04 约定返回 number，非 boolean）**：
   - 实测 `GET /addresses`：`"isDefault":1`，`typeof` 为 `number`（新增/编辑/设默认后同）。
   - 与 backend 确认：`docs/04_详细设计说明书.md` 与 lead E2E 明确断言 1/0，**后端保持 1/0 不变**；`docs/03` 的“JSON boolean”表述已由 lead 裁定。
   - 移动端在 **`src/api/addresses.ts` 的 API 边界统一归一化** `isDefault: Boolean(raw.isDefault)`（同时兼容 1/0 与 true/false），UI 与 Pinia 全部按 boolean 使用；请求侧传 `true/false`，后端两种都收。`qa-artifacts/real/report.json` 记录了原始值 `{value:1,type:"number"}`，脚本中对直接真实 API 的断言按真值判断。
5. **`reset-demo-db.ps1` 在 PS5.1 有中文编码解析问题**（lead 已说明）：改用 `mysql.exe --default-character-set=utf8mb4 -e "source C:/.../schema.sql"` + seed 两条命令直接重置（均 exit 0）。
6. **收尾状态（按 lead 指示，20:46–20:47）**：停止我启动的旧 8081 后端（PID 117264）与 5174 dev，端口释放（核验无监听）；TCP 脚本清 Redis（0 键）；mysql 直查核验干净 seed：`orders_total=17`、`customer1_orders=8`、`customer1_addresses=3`（默认 id1 东区 3 号学生公寓 412 室）、`qamobile01` 0 行、`联调测试小店` 0 行、`reviews=3`（seed 自带）。backend 接手替换标准 jar 并重启 8081。

### 5.2 最终真实联调结果（12 / 12 步）

| 步骤 | 真实结果 |
|---|---|
| 1. 未登录 `/orders` → 登录 → 回原页 | 被守卫带至 `/login?redirect=%2Forders`；一键填入 `customer1` 登录成功；自动回 `/orders`，加载 customer1 真实 8 单；真实 JWT（3 段）写入 localStorage |
| 2. 首页 / 搜索 / 分类 | 真实 1 家已审核商家（云栈轻食·东区店）、7 道可售菜；图片 8 张全部加载、无横向溢出；搜「卷饼」3 条、分类「鲜榨饮品」2 条，清空回 7 条 |
| 3. 加购 + 结算 + 创建订单 | 详情加 2 份香煎鸡胸能量碗（26.8×2）；购物车 → 结算；切换地址到「图书馆南门 1 号取餐点」（addressId=2）；备注「真实联调：少辣，谢谢！」；提交 → **真实订单 #18 / `WG202612200010`**；`totalAmount=53.6 = productAmount=53.6`、`deliveryFee=0`、`payStatus=SIMULATED_PAID`、`paymentNo=PAY-20261220204257-0209`；请求体捕获 `requestId=wg-1543a307-abac-449e-8b04-5c343e9710d8`（≤64）；下单成功条 + 待接单 Hero；无金额差异（一致） |
| 4. 真实状态推进 + 追踪 | merchant1 `accept` → 页面轮询到「商家备餐中」；`ready` → 「等待无人机派单」；admin `auto` 派单成功（`idempotent=false`，**DRN-001**，`taskNo=DT202612202043033594`）→ 「无人机装载中」；`START_DELIVERY` → 「无人机配送中」：`route=16`、`traveled=9`、`currentPosition={x:433.33,y:356.67}`、`progressPercent=56`、`estimatedMinutesRemaining=7`、`droneStatus=DELIVERING`、`batteryPercent=79.2`；DOM：1 条完整航线、1 条航迹、1 个当前位置、3 个标记、6 项图例、取消按钮消失；`BEGIN_LANDING` → 「无人机降落中」；`CONFIRM_DELIVERED` → 订单 DELIVERED、无人机 RETURNING、Hero「无人机返航中」+「确认收货」按钮 |
| 4b. 真实 2 秒轮询 / 隐藏暂停 / 恢复 | 2.5s 内 tracking 请求 `6 → 8`；`document.hidden=true` 期间 2.5s `8 → 8`；恢复可见 1.1s 内 `8 → 9`（立即刷新） |
| 5. 确认收货 + 评价 + 终态停止 | 真实确认收货（Dialog）→ COMPLETED（`completedAt` 非空、`availableActions.review=true`），「去评价」出现；2.6s 内 tracking `12 → 12`（停止轮询）；评价提交：4 星 + 标签「餐品美味 / 无人机很酷 / 配送准时」+ 文字；真实 `ReviewVO id=4`；返回详情显示 4.0 评价卡片 |
| 6. 真实取消第二单 | 再下真实订单 #19（羽衣甘蓝青柠汁 ×1，¥12）；取消弹层选「临时有事，不想要了」→ `CANCELLED`、`cancelReason` 保留、`refundNo=REFUND-20261220204328-9440`、`cancelledAt=2026-12-20 20:43:28`；页面显示模拟退款编号 |
| 7. 订单列表 / Tab / 轮询 | 全部/进行中/已完成/已取消/异常筛选正确（已取消 = 新取消 #19；异常 = 种子 #11）；全部 Tab 有进行中订单：2.6s 内 list 请求 `2 → 3`；切「已完成」后 2.5s `4 → 4` 不轮询 |
| 8. 真实种子订单 #8 / #11 | #8：`DELIVERED` + task `CHARGING`（DRN-005 / 翼航 W2 / 电量 48%），Hero「已送达 / 无人机充电中」、ETA「预计 20:46 充电完成 · 约 3 分钟」、底部「确认收货」；#11：EXCEPTION Hero「订单异常处理中」、步骤条红色、无取消按钮 |
| 9. 真实地址 CRUD | 新增「联调测试 / 13800000009 / 北门驿站（520,130）」→ 4 条；设为默认后直接真实 API `isDefault` 为 1（归一化后 UI 正确）；编辑为「联调测试地址 2 号」；删除（Dialog）→ 3 条，删除后 `1:D,5:-,2:-`（后端恢复默认 id1，与 seed 一致） |
| 10. 个人中心 + 入驻申请 | 真实 `林小满`、`138****0001`、`消费者`、模拟说明；真实提交入驻申请 → `id=3 / 联调测试小店 / PENDING`（`GET /merchant-applications/mine` 验证）；退出登录清 token 回 `/login` |
| 11. 真实注册 | 新上下文注册 `qamobile01 / 联调小翼 / 13800000099` → 自动登录进首页；真实 `GET /auth/me` 返回 `id=6, role=CUSTOMER, maskedPhone=138****0099` |
| 12. 控制台 | `pageErrors=0`、`consoleErrors=0` |

**真实截图（24 张，`qa-artifacts/real/`，375×812@2x）**：
`01-home-375`、`02-dish-detail-375`、`03-cart-375`、`04-checkout-375`、`05-order-created-375`、`06-order-delivering-top-375`、`06-order-map-375`、`06-order-delivered-375`、`06-order-completed-375`、`07-review-form-375`、`07-review-done-375`、`07-order-reviewed-375`、`08-cancel-sheet-375`、`08-order-cancelled-375`、`09-orders-all-375`、`09-orders-completed-375`、`10-address-list-375`、`10-address-form-375`、`11-profile-375`、`11-merchant-apply-form-375`、`11-merchant-apply-pending-375`、`12-order8-delivered-charging-375`、`12-order11-exception-375`、`13-register-success-375`。

**联调结束后清理演示库（20:44，真实执行并核验）**：
1. `node scripts/qa-clear-redis.cjs`（TCP 直连）删除 `winggo:*` 键 2 个；`mysql.exe -e "source database/schema.sql"`（exit 0）；`source database/seed.sql`（exit 0）；再次 TCP 清理（0 个键）。
2. 核验：`GET /health` → `status=UP, database=UP, redis=UP`；`customer1` 订单 `total=8`，ids `1:WAIT_ACCEPT 5:READY 3:READY 8:DELIVERED 11:EXCEPTION 12:COMPLETED 14:COMPLETED 16:COMPLETED`；地址 `1:D,5:-,2:-`；`GET /orders/18` → 404/50000；`/merchant-applications/mine` → null；`qamobile01` 登录 → 20003（新注册用户已清除）。演示库恢复为干净 seed。
3. 未修改 `winggo-server` 源码 / `database` 文件；仅通过测试脚本写库并在结束后重置。

## 6. 自动化视觉 / 交互 QA（样例数据拦截；非真实联调）

命令（先启动 `npm run dev` 于 5174）：

```powershell
& 'C:\Program Files\nodejs\node.exe' '.\scripts\qa-visual.cjs'
```

真实结果（最终代码复跑）：**24 / 24 步通过**，45 张截图；`pageErrors=0`、`consoleErrors=0`；报告 `qa-artifacts/mock/report.json`，截图 `qa-artifacts/mock/`，日志 `qa-artifacts/logs/final-qa-mock.log`。

> 性质说明：脚本用 Playwright `context.route('**/api/v1/**')` 返回**仅存在于 QA 脚本中的契约样例数据**（2 商家 / 12 菜品 / 11 订单 / 3 地址 / 登录顾客等），在真实 Chrome 中验证视觉与前端交互；**不修改应用代码、不进入构建产物**，不能作为真实后端联调或真实数据正确性的证据。真实联调见第 5 节。

覆盖步骤（24 步）：
1. 公开首页：商家（全部 + 2 家）、分类、12 道菜、图片 14 张全部加载、无横向溢出；
2. 首页搜索「卷饼」→ 3 条、清空、分类「鲜榨饮品」→ 2 条、切换「全部」、无结果空态 + 清空筛选回 12 条；
3. 登录页：一键填入 `customer1 / WingGo@2026` → 提交 → 首页显示头像；
4. 首页切换商家 → 快捷加购 → 角标 1；再切另一商家加购 → 弹「切换商家？清空并添加」→ 确认后清空并角标 1；
5. 菜品详情：数量 1→2、加入（购物车总件数变 3）、进入购物车；全选反选禁用/启用、去结算；
6. 结算：地址弹层选择第 2 条、备注、提交；校验创建 payload：`items=[{dishId:1,quantity:3}]`、`addressId=2`、`remark=少辣，谢谢！`、`requestId=wg-...`（≤64）、仅 1 次 POST；下单成功条出现；结算后购物车清空；
7. 订单追踪（DELIVERING）：SVG 航线/航迹/标记/图例/阶段文案；**2.5s 内轮询计数 2→3**、电量显示 `71% → 70%`；进入 COMPLETED 后标题「订单已完成」+「去评价」，轮询停止（`6 → 6`）；
8. 隐藏暂停：`document.hidden=true` 后 `3 → 3`（2.5s 无新请求）；恢复可见后 0.9s 内 `3 → 4`；
9. 评价：4 星 + 2 标签 + 文字；提交中按钮禁用，`element.click()` 二次触发仍只发出 **1 次** POST；已评价成功态；返回订单详情展示评价卡片；
10. DELIVERED 订单确认收货（Dialog）→ COMPLETED → 出现去评价（confirm 1 次）；
11. WAIT_ACCEPT 订单取消：取消弹层 → CANCELLED + 模拟退款编号（cancel 1 次）；EXCEPTION 订单详情 Hero「订单异常处理中」/红色步骤条；
12. 订单列表：全部 Tab 有进行中订单 → 2.5s 内 list 调用 `1 → 2`；切「已完成」后 2.4s 内 `3 → 3` 不轮询；已取消 Tab 筛选正确；
13. 地址 CRUD：新增（楼栋点位 + 表单）、设默认、编辑、删除（Dialog）；总数 2 → 3 → 2；
14. 个人中心：林小满、`138****0001`、消费者、模拟说明；入驻申请提交 → PENDING；返回个人中心；
15. 注册页截图/无溢出；404 页截图/无溢出；退出登录清 localStorage token；未登录访问 `/orders` → `/login?redirect=%2Forders`；
16. 服务端金额差异：mock 创建时金额 +2.20 → 「金额已按服务端更新」弹窗，确认后跳 `/orders/202?created=1&adjusted=1`，成功条「下单成功 · 金额已按服务端更新」，实付 = 服务端 29.00；
17. 结算页「新增地址」全链路：地址弹层 → 新增表单 → 保存 → 自动选中新地址；
18. 新上下文：未登录访问 `/orders` → 一键填入登录 → 自动回 `/orders`；
19. 430×932：`innerWidth=430, scrollWidth=430, appWidth=430`；1280×900：`appWidth=430, appLeft=425, appRight=855`（居中）；
20. 控制台：`pageErrors=0`、`consoleErrors=0`。

关键断言实测值（`qa-artifacts/mock/report.json.checks`）：

| 检查 | 实测 |
|---|---|
| 375 各主页面横向溢出 | `home-375 / login-375 / home-auth-375 / dish-375 / cart-375 / checkout-375 / order-created-375 / order-delivering-375 / review-375 / review-done-375 / order-exception-375 / orders-375 / address-375 / profile-375 / merchant-apply-375 / register-375 / not-found-375` 全部 `scrollWidth === innerWidth`（375） |
| 图片加载 | 首页 14 张、订单列表 10 张、订单详情 2 张均无失败；空 src/加载失败回退由 `SafeImage` 组件测试覆盖 |
| 2 秒轮询 | `polling.before=2 → after=3`；`batteryBefore=71% → batteryAfter=70%` |
| 隐藏暂停 / 恢复 | `hiddenStart=3, hiddenEnd=3, visibleAgain=4` |
| 终态停止 | `terminalStop.settled=6, afterStop=6`（2.6s 无新请求） |
| 列表轮询 | `ordersListPolling.allBefore=1 → allAfter=2`；`completedC1=3 → completedC2=3` |
| 防重复 | 评价点击后 120ms 内按钮 disabled，再次 `click()` 后仍只 +1 次 |
| 桌面居中 / 430 宽 | `desktop1280: appWidth=430, appLeft=425, appRight=855`；`wide430: 430/430/430` |
| 控制台 | `steps=24/24`；`pageErrors=0`；`consoleErrors=0` |

**局限**：样例数据不是真实 seed（用于覆盖切换商家/搜索/空态等场景）；headless Chrome 桌面内核模拟 375×812 mobile 视口，不等于真机 iOS Safari/Android；未对屏幕阅读器、真实软键盘、真实弱网做自动化。

## 7. 未执行 / 待人工验收

- **真机 375px 人工验收**：iPhone / Android 真机的安全区、软键盘、Safari 字体与触摸滚动、系统返回手势等（清单见 README §6）——**未执行，待人工**。
- **Nginx 生产部署 `/m/` 实测**（history fallback、深层路由刷新、/m/images 访问）——由部署/测试负责人验收；当前只验证 `dist/index.html` 资源前缀与 `dist/images` 存在、Vite 预览配置，未在 Nginx 下实测。
- **辅助功能**（VoiceOver/TalkBack）——未做真实读屏验收。
- 浏览器兼容：仅 Chrome 158；未在 Firefox/Safari 实测。
- 压测/并发/大量数据（>100 订单、超长文案）未做性能验收。
- 真实后端仅覆盖 customer1/customer2 相关消费者流程与种子 #8/#11 查看、单次真实下单→全链路→评价、取消、地址 CRUD、入驻申请、注册；未做多用户并发抢单等后端专项（由后端/测试负责人覆盖）。

## 8. 处理过的问题 / 备注

- 旧 jar `GET /orders` 500（`energy_per100_units`）——旧包问题；backend 20:33:20 新包后恢复。
- `AddressVO.isDefault` 返回 1/0 → 移动端 API 边界归一化为 boolean（`src/api/addresses.ts`）；后端按 docs/04 保持 1/0；详见 5.1-4。
- Redis / WSL 转发短暂 DOWN 时 `GET /orders/{id}` 约 2.4s，使真实 2 秒轮询节拍被拉长；Redis 恢复后 `/orders/{id}` 5–10ms，轮询 `6→8 / 2.5s` 断言通过。收尾清理改用 TCP 脚本 `scripts/qa-clear-redis.cjs`，不再通过 `wsl redis-cli` 影响转发。详见 5.1-3。
- 后端 v2（20:45:58）以 Redis 熔断退避 + 500ms 超时根治该 2.4s；移动端 12/12 证据来自 20:33:20 jar + Redis UP，v2 未由移动端复测（lead 指示无需旧包重跑；由 backend 44 tests 验证）。
- 首页购物车 FAB 原为常显会遮挡首个菜品加购按钮 → 改为**有商品时才显示**（保留角标与进入购物车能力）；截图复核通过。
- 菜品详情大图原为固定 286px 高 `object-fit: cover`，占位图文字被裁切 → 改为 `aspect-ratio: 640/420` 完整展示占位图。
- 地图标签重叠：取餐点/机巢标签默认置上、收货点标签置下，靠边自动夹取；真实联调截图 `06-order-map-375.png` 复核。
- 返航/充电阶段 ETA 原「（约 N 分钟）」在窄屏折行 → 统一为「预计 HH:mm 返回机巢 · 约 N 分钟」，并更新单测。
- 个人中心入口文案、入驻表单占位符等在 375 下截断 → 缩短文案。
- 构建/测试产物清理：中间尝试日志已清理；最终日志见 `qa-artifacts/logs/`；`qa-artifacts/mock` 与 `qa-artifacts/real` 均无 failure 残留。

## 9. 产物与复现

```
winggo-mobile-web/
├─ dist/                          # 生产构建（base=/m/；index.html、assets/、images/、favicon.svg）
├─ qa-artifacts/
│  ├─ logs/final-install.log      # 最终 npm install
│  ├─ logs/final-type-check.log   # 类型检查（空输出=通过）
│  ├─ logs/final-build.log        # 完整构建输出
│  ├─ logs/final-test.log         # Vitest 53/53
│  ├─ logs/final-qa-mock.log      # 24/24 步 QA 日志（样例数据拦截）
│  ├─ logs/real-qa.log            # 12/12 步真实后端联调日志（无拦截）
│  ├─ logs/backend-run-1-oldjar.log / backend-run-2-newjar.log  # 两次后端启动日志（旧包 500 / Redis 超时排查证据）
│  ├─ logs/dev-server.log         # Vite dev 启动日志
│  ├─ mock/report.json + *.png    # 样例数据 QA（24 步、45 图）
│  ├─ real/report.json + *.png    # 真实后端联调（12 步、24 图、75 次真实 API）
│  └─ （tmp/tomcat 运行时临时目录已删除；.gitignore 已忽略）
├─ scripts/qa-visual.cjs          # 视觉/交互 QA（样例数据拦截；仅 QA）
├─ scripts/qa-real.cjs            # 真实后端联调 E2E（无拦截；会写演示库）
├─ scripts/qa-clear-redis.cjs     # 收尾：TCP 清理 Redis winggo:*（避免 wsl 转发问题）
├─ tests/*.spec.ts                # Vitest 53 用例
├─ BUILD_RESULTS.md               # 本文件
└─ README.md
```

复现命令：

```powershell
cd C:\Users\32049\Documents\deepseek-harness\default-workspace\winggo\winggo-mobile-web
$node = 'C:\Program Files\nodejs\node.exe'; $npm = 'C:\Program Files\nodejs\node_modules\npm\bin\npm-cli.js'
& $node $npm ci            # 或 npm install（package-lock.json 已提交）
& $node $npm run type-check
& $node $npm run build
& $node $npm run test

# 视觉/交互 QA（另开终端保持 dev 运行；需本机 Chrome；拦截 API，不依赖后端）
$env:VITE_API_TARGET = 'http://127.0.0.1:8081'
& $node $npm run dev
& $node .\scripts\qa-visual.cjs

# 真实后端联调（需要 8081 后端、干净 seed、health redis=UP；会真实写库）
& $node .\scripts\qa-real.cjs
# 结束后清理演示库：
& $node .\scripts\qa-clear-redis.cjs
& 'C:\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe' --host=127.0.0.1 --port=3307 --user=winggo --password='WingGoDb@2026' --default-character-set=utf8mb4 -e "source C:/Users/32049/Documents/deepseek-harness/default-workspace/winggo/database/schema.sql"
& 'C:\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe' --host=127.0.0.1 --port=3307 --user=winggo --password='WingGoDb@2026' --default-character-set=utf8mb4 -e "source C:/Users/32049/Documents/deepseek-harness/default-workspace/winggo/database/seed.sql"
```
