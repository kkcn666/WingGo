# 翼递 WingGo · 消费者移动 H5（winggo-mobile-web）

> 校园低空外卖配送教学演示原型 · 消费者端
> Vue 3 + Vite + TypeScript + Vant 4 + Pinia + Vue Router + Axios

移动 H5 面向消费者：浏览已通过审核的商家与可售菜品、加购（单商家规则）、模拟支付下单、追踪无人机配送（SVG 模拟航线 + 2 秒轮询）、确认收货、取消、评价，以及地址管理、个人中心与商家入驻申请入口。

> **模拟边界**：本系统是课程教学演示原型。支付、退款、支付流水/退款编号、无人机、机巢、电量、位置、飞行轨迹、预计送达时间均为**模拟数据**；不连接真实无人机，不申请空域，不做真实飞控，不接真实支付/地图 SDK。所有接口调用均走 `src/api` 的真实后端接口，**应用源码不包含任何写死的 mock 数据**。

---

## 1. 快速开始

环境：Node.js ≥ 20.19（实测 Node v24.14.0 / npm 11.9.0）、现代浏览器（Chrome 158 实测；iOS Safari 待人工验收）、已启动的 winggo-server 后端。

```powershell
cd C:\Users\32049\Documents\deepseek-harness\default-workspace\winggo\winggo-mobile-web

# 本机 npm.ps1 被执行策略阻止：直接调用 npm-cli.js（或 npm.cmd）
& 'C:\Program Files\nodejs\node.exe' 'C:\Program Files\nodejs\node_modules\npm\bin\npm-cli.js' install

# 开发服务：默认代理 /api → http://localhost:8080
& 'C:\Program Files\nodejs\node.exe' 'C:\Program Files\nodejs\node_modules\npm\bin\npm-cli.js' run dev

# 本机 8080 被其他程序占用时（契约约定后端集成验证端口 8081）：
$env:VITE_API_TARGET = 'http://127.0.0.1:8081'
& 'C:\Program Files\nodejs\node.exe' 'C:\Program Files\nodejs\node_modules\npm\bin\npm-cli.js' run dev
```

- 开发地址：<http://127.0.0.1:5174/>（开发环境 `base = '/'`，`/api` 由 Vite 代理到 `VITE_API_TARGET || http://localhost:8080`）。
- 生产构建：`npm run build`（`vue-tsc --noEmit` → `tsc -p tsconfig.node.json --noEmit` → `vite build`）。
- 预览构建产物：`npm run preview` → <http://127.0.0.1:4174/m/>（生产 `base: '/m/'`）。
- 单元/组件测试：`npm run test`（Vitest + jsdom；53 个用例）。
- 自动化视觉/交互 QA：先启动开发服务，再 `node scripts/qa-visual.cjs`（Playwright + 本机 Chrome；**该脚本用 route 拦截返回契约形状的样例数据，仅用于视觉与前端行为验证，不是真实后端联调证据**；结果见 `qa-artifacts/mock/report.json`，截图见 `qa-artifacts/mock/`）。
- 真实后端联调 E2E：`node scripts/qa-real.cjs`（**不拦截任何 API**；需要 8081 后端、干净 seed、`health.redis=UP`；会真实下单/接单/派单/评价/取消/地址 CRUD/入驻申请/注册并写演示库，跑完请按 `BUILD_RESULTS.md` §5.2 用 `scripts/qa-clear-redis.cjs` + mysql `source schema.sql`/`seed.sql` 重置演示库）。
- 环境变量见 `.env.example`：`VITE_API_TARGET`（开发代理目标）、`VITE_API_BASE`（生产 API 基础路径，默认 `/api/v1`）。

### 演示账号

| 账号 | 密码 | 角色 | 移动端说明 |
|---|---|---|---|
| `customer1` | `WingGo@2026` | CUSTOMER | 登录页「一键填入」快速填充；也可用手机号 `13800000001` 登录 |
| `customer2` | `WingGo@2026` | CUSTOMER | 另一消费者（可注册新消费者账号） |
| `merchant1` / `merchant2` / `admin` | `WingGo@2026` | MERCHANT / ADMIN | **不能登录移动端**：登录时会提示并引导前往 PC 端工作台 |

### 生产部署要点（Nginx）

构建产物在 `dist/`，`index.html` 中资源前缀均为 `/m/`（如 `/m/assets/...`、`/m/favicon.svg`）；本地占位图会被复制到 `dist/images/`，页面按 `import.meta.env.BASE_URL` 解析为 `/m/images/...`（后端 seed 返回的 `/images/dish-01.svg` 等会被前端自动加上 `/m/` 前缀，无需改后端数据）。

Nginx 需要：

1. `/m/` 指向 `winggo-mobile-web/dist/`，并做 **history 回退**（刷新 `/m/orders/101` 等深层路由仍返回 `/m/index.html`）；
2. `/api/` 反代到 winggo-server（保留 `/api` 前缀，后端 context-path 为 `/api`）；
3. `try_files $uri $uri/ /m/index.html;` 需保证 `/m/assets/*` 与 `/m/images/*` 静态资源能直接命中。

完整示例以仓库根目录 `deploy/nginx.conf` 为准（由部署/测试负责人维护）。

---

## 2. 路由与页面

| 路由 | 名称 | 登录 | 底栏 | 页面与要点 |
|---|---|---|---|---|
| `/login` | 登录 | 游客 | — | 账号（用户名/手机号）+ 密码、密码显隐、演示账号一键填入、`redirect` 回原页；非消费者账号被拒绝并引导 PC 端 |
| `/register` | 注册 | 游客 | — | 用户名/昵称/手机号/密码/确认密码，实时密码规则提示，注册成功自动登录 |
| `/home` | 首页 | 公开 | ✓ | 品牌 Hero、搜索、商家切换、商家信息条、分类筛选、菜品卡片、快捷加购、错误/空/骨架态、下拉刷新、购物车角标（KeepAlive 保留返回状态） |
| `/dish/:id` | 菜品详情 | 公开 | — | 大图、名称、描述、商家、价格、重量、销量、数量步进器（1–99）、加入购物车；不可售/404 统一友好错误页 |
| `/cart` | 购物车 | ✓ | — | 单商家条、勾选/全选/半选、数量调整、删除、清空、金额小计、配送方式（无人机配送·模拟）、去结算 |
| `/checkout` | 确认订单 | ✓ | — | 地址选择/新增、商品清单、备注（≤200）、模拟支付说明、金额明细、防重提交、requestId、金额差异提示 |
| `/orders` | 我的订单 | ✓ | ✓ | 5 个状态 Tab、卡片、加载更多（10/页）、下拉刷新、进行中 2 秒轮询、切后台暂停、手动刷新 |
| `/orders/:id` | 订单追踪（详情） | ✓ | — | 状态 Hero + ETA + 航程环、7 步进度条、无人机状态/电量、SVG 模拟路线（航线/航迹/当前位置/图例/阶段文案）、时间线、商品/金额、配送/支付信息、确认收货/取消/去评价、2 秒轮询（隐藏暂停/恢复、终态停止）、已评价展示 |
| `/review/:orderId` | 评价订单 | ✓ | — | 1–5 星、快捷标签（最多 5 个）、文字（≤500）、防重复提交、已评价/不可评价/已提交成功态 |
| `/address` | 收货地址 | ✓ | — | 列表、新增、编辑、删除、设默认；楼栋点位选择 + 0–1000 坐标微调；最多 20 条 |
| `/profile` | 我的 | ✓ | ✓ | 昵称、脱敏手机号、角色、订单/地址/购物车/商家入驻入口、模拟说明、退出登录 |
| `/merchant-apply` | 商家入驻申请（可选增强） | ✓ | — | 申请表单；PENDING / APPROVED / REJECTED 状态；被驳回可修改重提；通过后引导前往 PC 端 |
| `/:pathMatch(.*)*` | 404 | 公开 | — | 「这片空域暂时没有航线」引导回首页 |

`/` 重定向到 `/home`。底部 Tabbar 仅在 `/home`、`/orders`、`/profile` 显示（首页、订单、我的）。

### 路由守卫（`src/router/index.ts`）

- `requiresAuth`：未登录 → `/login?redirect=<原 fullPath>`，登录后 `router.replace(redirect)` 回原页（`safeRedirect` 只接受站内路径，防开放重定向）。
- `guestOnly`：已登录消费者访问 `/login`、`/register` → 回 `redirect` 或 `/home`。
- 首次进入且本地有 token 时调用 `GET /auth/me` 校验并同步最新用户信息；非 CUSTOMER（商家/管理员）会被清理会话并带到 `/login?notice=role`，登录页提示前往 PC 端。
- Axios 拦截器：请求自动附带 `Authorization: Bearer <token>`；业务码 `20000/20001/20002` 或受保护接口 HTTP 401 → 清本地会话、Pinia 重置、带 `redirect` 跳登录（登录接口的 20003「账号或密码错误」不触发全局登出）；其它错误统一转为 `ApiError(message)`，页面以 Toast / 内联错误展示后端真实原因。

---

## 3. 关键实现说明

### 3.1 目录结构

```
winggo-mobile-web/
├─ public/images/            # 本地菜品 / 商家占位 SVG（dish-01..14、merchant-01..02）
├─ public/favicon.svg
├─ src/
│  ├─ api/                   # 所有真实接口：http.ts（Axios 实例/拦截器/ApiError）、auth/public/addresses/orders/merchantApplications
│  ├─ types/api.ts           # 契约 v1.1 DTO 与枚举的 TS 类型
│  ├─ stores/                # auth.ts（登录态）、cart.ts（购物车 Pinia + localStorage）
│  ├─ composables/           # usePoller.ts（可见性感知轮询）、useCartActions.ts（单商家加购确认）、useBack.ts
│  ├─ components/            # DeliveryMap（SVG 路线）、DroneStatusCard、OrderStepper、OrderTimeline、ReviewCard、StarRating、
│  │                         # AddressFormPopup、AddressPickerSheet、LocationPicker、CancelOrderSheet、DishCard、OrderCard、
│  │                         # BottomSheet、BottomTabbar、PageHeader、EmptyState、SafeImage、PriceText、CheckBox、QuantityStepper 等
│  ├─ views/                 # 12 个页面（见路由表）
│  ├─ utils/                 # format / orderStatus / route / requestId / validation / image / redirect / clipboard / review / campusSpots
│  ├─ styles/                # tokens（设计令牌 + Vant 主题变量）、base、vant 覆盖、auth
│  ├─ router/index.ts
│  ├─ App.vue / main.ts
│  └─ components.d.ts        # unplugin-vue-components 生成的 Vant 组件类型声明（随源码提交，保证干净克隆可先 type-check）
├─ tests/                    # Vitest：cart / orderStatus / utils / components（53 用例）
├─ scripts/qa-visual.cjs     # Playwright 视觉与交互 QA（样例数据拦截；仅 QA）
├─ scripts/qa-real.cjs       # 真实后端联调 E2E（无拦截；会写演示库，结束后重置）
├─ scripts/qa-clear-redis.cjs# 收尾：TCP 直连清 Redis winggo:*（避免 WSL 转发问题）
├─ qa-artifacts/mock/        # 样例数据 QA 的 45 张截图与 report.json（非真实联调证据）
├─ qa-artifacts/real/        # 真实后端联调 24 张截图与 report.json（12/12 步）
├─ qa-artifacts/logs/        # 最终 install/type-check/build/test/QA 原始日志
├─ BUILD_RESULTS.md          # 真实构建 / 测试 / 联调记录
└─ README.md
```

### 3.2 首页（商家 / 分类 / 搜索）

- 数据：`GET /public/merchants` → 对每个 APPROVED 商家并行 `GET /public/merchants/{id}/menu`（`Promise.allSettled`，部分失败不拖垮全页，顶部提示可重试）。
- 搜索与筛选全部基于**已加载的真实菜单**在前端即时计算（关键词匹配菜品名/描述/分类/商家名；商家与分类可叠加）。
- 分类：「全部商家」时聚合各商家分类名去重；选定商家时只显示该店分类。切换商家自动回到「全部」分类。
- 菜品卡片：本地图（`SafeImage` 失败/空时渐变占位 + 图标）、名称、描述、重量、销量、商家（全部商家视图）、价格、快捷加购 `+` 与进入详情。整卡可点（stretched link），加购按钮独立可点。
- 骨架屏 / 错误态（展示后端 message + 重试）/ 空态（搜索无结果、分类无菜品、无商家）/ 下拉刷新。
- KeepAlive 仅缓存 `HomeView`：从菜品详情返回时保留筛选与滚动；重新激活且数据超过 30s 时静默刷新。
- 购物车悬浮按钮仅在购物车有商品时出现，带数量角标（>99 显示 99+）。

### 3.3 购物车（Pinia + localStorage）

- 文件：`src/stores/cart.ts`，localStorage key `winggo_mobile_cart_v1`（`{version: 1, items}`）；每次变更同步写入。
- 单商家规则：`addItem` 遇到其它商家返回 `{ok:false, reason:'conflict'}`，不修改原购物车；UI（`useCartActions.addDishToCart`）弹 Vant Dialog「切换商家？清空并添加」，确认后传 `replace:true` 清空再加。
- 每个菜品最多 99 份；重复加购合并数量并刷新菜单快照（名称/价格/图片）；金额用**整数分**累加避免浮点误差。
- 支持逐项勾选、全选/半选（`indeterminate`）、数量调整（1–99）、删除、清空；仅 `selected` 商品参与结算与小计；未勾选商品留在购物车。
- 读取持久化数据时清洗：非法项丢弃、数量夹取 1–99、重复合并、**混入其它商家残留只保留第一个商家**；损坏 JSON 回退为空车。
- 购物车在退出登录后保留本机（本地购物车语义，退出确认弹窗已说明）。

### 3.4 结算与 `requestId`

- 结算页逻辑：只取 `cart.selectedItems`；无已选商品显示空态引导返回购物车/首页。
- 地址：进入时 `GET /addresses`，保留本会话已选地址（sessionStorage `winggo_checkout_address_v1`），失效则优先 `isDefault` 再第一条；支持底部弹层切换、新增地址（`AddressFormPopup` 内嵌，保存后自动选中并刷新列表）、前往 `/address` 管理（返回后重新加载并保留选择）。
- 备注 ≤200；支付方式固定「模拟支付（演示）」，明确提示不会真实扣款；提交后订单置 `payStatus=SIMULATED_PAID`。
- **防重**：`submitting` 状态锁 + 按钮 loading/禁用；请求期间再次触发直接 return。
- **`requestId`**（`src/utils/requestId.ts`）：进入提交时按「结算意图签名」= `{items:[{dishId,quantity}], addressId, remark}` 生成/复用（sessionStorage `winggo_checkout_request_v1`，长度 ≤64：`wg-<uuid>`，无 crypto 时降级为时间戳+随机）。同一意图（超时/网络失败/刷新后重试）复用同一 id → 后端幂等返回已创建订单，不重复建单；地址/备注/数量任一变化 → 新 id；成功后清除。不会在业务错误后立即换 id，保持重试幂等。
- **金额以后端为准**：前端用菜单快照算 `expected = selectedAmount`；创建成功后比较 `order.totalAmount` 与 `expected`，若差异 > 0.005 → 弹窗「金额已按服务端更新」，确认后跳详情并带 `adjusted=1`，详情页展示服务端金额；金额明细均来自返回的 `OrderDetailVO`。
- 成功：只移除本次提交（勾选）的 `dishIds`（未勾选商品保留）；`router.replace('/orders/{newId}?created=1')`，详情页显示成功条并停留可追踪。
- 失败：Toast 展示后端真实 `message`；`50005`（地址无效）自动刷新地址列表；`50003`（菜品不可售）等保留购物车与 requestId，供用户返回调整后重试。
- 新建订单跳转详情后，详情页返回按钮固定回 `/orders`（`backTo`），避免回到已清空的结算页。

### 3.5 订单列表（`/orders`）

- 5 个 Tab 映射：全部（无筛选）、进行中（`statusGroup=ACTIVE`）、已完成（`statusGroup=COMPLETED`）、已取消（`status=CANCELLED`）、异常（`status=EXCEPTION`）；不使用 `CLOSED` 以免把「已取消 / 异常」混在一个 Tab。当前 Tab 存 sessionStorage `winggo_orders_tab_v1`，从详情返回时保留。
- 每页 10 条，`page/pages/total` 来自后端；「加载更多（还有 N 单）」，到底显示「已经到底啦 · 共 N 单」。
- 进行中轮询（`usePoller`，2s）：仅「全部 / 进行中」Tab 且当前列表中存在 active 状态订单（`WAIT_ACCEPT ~ DELIVERED`）时启用；重拉已加载的所有页合并并按 id 去重，保持已加载条数；切 Tab / 卸载 / 页面隐藏自动停止；恢复可见立即刷新；有失败时顶部提示「实时更新暂时中断，正在自动重试…」并可立即重试；「已完成 / 已取消 / 异常」Tab 不轮询。手动刷新按钮 + 下拉刷新。
- 卡片：商家、状态中文、封面图、菜品摘要、订单号、下单时间、无人机编号（若有）、金额、已评价/待确认收货等提示；快捷动作：「去评价」（COMPLETED 且未评价）与「查看追踪 / 查看详情」。

### 3.6 订单详情与配送追踪（`/orders/:id`，核心）

**数据**：每次刷新并行请求 `GET /orders/{id}` 与 `GET /orders/{id}/tracking`（`Promise.allSettled` 各自容错），使用请求序号丢弃过期响应；动作成功后以返回的 `OrderDetailVO` 立即更新，再补拉 tracking。`availableActions`、`timeline`、`review`、`items`、`drone/task` 均以后端为准；前端不自行推进状态。

**2 秒轮询**（`src/composables/usePoller.ts`）：
- `setTimeout` 串行链，不会请求叠加；每次完成后才安排下一次。
- **页面隐藏暂停**：监听 `visibilitychange`，`document.hidden` 时清定时器；恢复可见**立即**刷新一次并恢复 2s 节奏。
- **终态停止**：订单为 `COMPLETED` 或 `CANCELLED` 后不再轮询（若末次失败 / 追踪未成功，会继续重试直到补齐后停止）。
- **`EXCEPTION` 仍继续轮询**：契约允许管理员将可恢复异常恢复为 `READY` 或关闭为 `CANCELLED`，且追踪数据可能仍在变化（无人机安全返航）；`DELIVERED` 也继续轮询以看到无人机返航/充电。上述均属订单「尚未终态」。
- 动作进行中（`actionBusy`）暂停轮询并作废在途响应，避免旧状态覆盖确认收货/取消结果；组件卸载自动清理监听与定时器。
- 顶部同步状态：「每 2 秒自动刷新 / 刷新中断 · 正在重试 / 已停止自动刷新」+ 最近同步时间（本机时钟，仅展示）；失败时展示提示条与「立即重试」；手动刷新按钮不在自动轮询时转动。

**状态 Hero**：`getPhaseCopy(phase, orderStatus)` 生成文案（取消/异常/已完成优先按订单特殊状态；其余按 `tracking.phase`，如 `RETURNING` → 「无人机返航中」）。显示 `OrderStatusTag`、航程进度环（`progressPercent`）、`getEtaCopy`（去程「预计 HH:mm 送达」、返航「返回机巢」、充电「充电完成」，数值来自 `estimatedMinutesRemaining/estimatedArrivalAt`，EXCEPTION/CANCELLED 不显示 ETA）。颜色按状态色调区分（进行中青绿 / 取消灰 / 异常暖橙红 / 完成青绿）。

**7 步步骤条**：下单 → 接单 → 出餐 → 派单 → 配送 → 送达 → 完成。`buildOrderSteps(orderStatus, timeline)` 以**后端 timeline 中的到达状态 + 当前订单状态**计算 done/current/todo 与各步时间；取消/异常没有对应正常步骤时，按 timeline 已到达的最后一步高亮（如 ASSIGNED 后取消 → 高亮到「派单」）。CANCELLED 用灰色、EXCEPTION 用红色色调。

**无人机状态**：`DroneStatusCard` 展示编号、型号、状态、电量条（≥50 绿 / 25–49 琥珀 / <25 红，`role=meter`）、机巢、当前载重/最大载重、任务号与状态；无任务时显示待命占位。全部标注「模拟」。

**SVG 模拟路线**（`src/components/DeliveryMap.vue`，无地图 SDK / 无外网资源）：
- 固定 `viewBox 0 0 1000 1000` 的示意校园底图（区域、道路、建筑、低对比地名），仅作背景示意，**不是真实地理地图**。
- 完整航线 `route`（16 点，平滑虚线）、已走航迹 `traveled`（实线渐变）、当前位置 `currentPosition`（脉冲光晕 + 航向箭头，橙色）；取餐点 / 收货点 / 机巢标记与文字标签（取餐点/机巢标签在上、收货点标签在下，靠边自动夹取防溢出）。
- 顶部「航程 xx%」「模拟航线 / 待派单」；图例：取餐点、收货点、机巢、计划航线、已走航迹、当前位置；下方「当前阶段」文案 + `tracking.simulationNotice`。
- 无任务（`route=[]`）时显示地图占位：「等待派单后生成航线」。**不使用前端计时器伪造位置/轨迹**，所有图形只由 `tracking` 数据映射。
- 追踪请求失败且尚无 tracking 数据时，地图区域显示可重试的「追踪数据暂时不可用」；已有订单仍正常展示。

**时间线**：`OrderTimeline` 使用后端 `timeline`（最新置顶），事件中文（`ORDER_CREATED` 等映射，未知回退 `statusLabel`）、时间、备注（取消/异常原因）、操作角色；「最新」标记。

**动作（严格按状态机 / `availableActions`）**：
- 取消：仅当 `availableActions.cancel === true`（字段缺失时才按 `WAIT_ACCEPT/ACCEPTED/READY/ASSIGNED` 兜底）显示；底部弹层可选快捷原因 + 补充说明（≤200，选填）；成功后状态 `CANCELLED`、显示 `cancelReason` 与 `refundNo`，并停止轮询；失败展示后端原因并刷新真实状态（例如已进入配送中则取消按钮消失）。
- 确认收货：`DELIVERED` 且 `availableActions.confirmReceipt` 为真（缺失回退 DELIVERED）显示；Vant 确认弹窗 → `POST /orders/{id}/confirm` → `COMPLETED`，出现「去评价」并停止轮询；重复确认失败展示后端原因并刷新。
- 评价：`COMPLETED && !reviewed && !review` 显示「去评价」→ `/review/:orderId`；已评价时在详情展示 `ReviewCard`。
- 无可用动作时不显示底部操作栏；`page--bar` 仅在操作栏出现时增加底部安全留白。
- 订单信息区：商品清单/图片/单价/数量/小计、商品金额、配送费、实付金额、备注、取餐点/收货点/收货电话（本人订单按契约返回）与演示坐标；订单编号一键复制（`navigator.clipboard` 失败降级 `execCommand`）；模拟支付流水、支付时间、模拟退款编号、取消/异常原因；`EXCEPTION` 时展示异常原因（`exceptionRecoverable` 不直接展示，由平台处理）。

### 3.7 评价（`/review/:orderId`）

- 进入时 `GET /orders/{id}`：不存在/无权限 → 错误态；未 `COMPLETED` → 「暂不能评价」说明 + 查看订单详情；已有 `review` → 「该订单已评价」+ `ReviewCard` + 回详情/首页。
- 表单：1–5 星（默认 5 星、可点击修改、`role=radiogroup` 每颗星独立 44px+ 按钮与中文标签）、8 个快捷标签（最多 5 个，超限 Toast；每个 ≤20 字；可再次点击取消）、文字评价 ≤500（`review.content VARCHAR(500)` + 计数）、订单摘要与菜品缩略图。
- 提交：`submitting` 锁 + 按钮 loading/禁用；成功后展示「评价已提交，感谢你的反馈」+ `ReviewCard`；若后端返回 `90000 已评价` / `90001 仅已完成可评价` → Toast + 重新拉取订单以展示真实状态（已评价或不可评价），不会重复发送。
- 已评价/提交成功态按钮：查看订单详情、返回首页。

### 3.8 地址管理（`/address`）

- 列表（默认优先、后端顺序）、默认徽标/高亮、新增/编辑（底部弹层 `AddressFormPopup`）、删除（Vant 确认弹窗）、设为默认（`PUT /addresses/{id}/default`；本地同步默认标记并重排）；删除默认后按后端语义剩余第一条自动默认（本地乐观更新 + 静默刷新校准）。
- 字段：收货人（≤50）、手机号（11 位大陆手机号）、详细地址（≤255）、楼栋点位（8 个演示点位：东区宿舍、图书馆、教学楼、西区生活广场等）+ 归一化坐标 X/Y（0–1000，可手输微调）、设为默认开关。校验失败逐项内联提示；后端错误（如 41001 上限）直接展示 message。
- 最多 20 条：满 20 时禁用新增并提示；空态/加载/错误重试；坐标均为教学演示数据（非真实定位）。

### 3.9 个人中心与商家入驻

- 个人中心：昵称、`@username`、脱敏手机号（`maskedPhone`，缺失时前端兜底）、角色徽标；快捷入口（订单 / 地址 / 购物车 / 商家入驻申请）；模拟说明卡片（真实数据接口 + 模拟支付/无人机/轨迹/时间边界）；退出登录确认（清理本地会话并回登录页）；页面进入时 `GET /auth/me` 同步最新用户信息。
- 商家入驻（可选增强，D-01/D-02）：`GET /merchant-applications/mine` → 无申请显示表单；PENDING 显示审核中 + 刷新状态；REJECTED 显示驳回原因 + 「修改并重新提交」（同一记录重置 PENDING，符合 CHG-002）；APPROVED 显示通过并引导退出前往 PC 端登录；提交成功/`40002`（已有待审/已通过）/`40016`（店铺重名）等错误用后端 message 展示。
- 表单校验（前端提前拦截）：店铺名 1–80、联系人 1–50、联系电话 11 位手机号（假设：与平台手机号规则一致；schema 为 VARCHAR(20)）、取餐点地址 1–255、营业时间 1–80、简介 ≤255、坐标 0–1000；Logo 不填写，使用本地占位/后端为空。
- 角色升级处理：若入驻申请在 PC 端审核通过，用户角色变为 MERCHANT；个人中心刷新 `auth/me` 或下次路由守卫会清理移动端会话并跳登录页显示「仅支持消费者账号，请前往 PC 端」提示（登录页 `notice=role`）。

### 3.10 视觉与响应式

- 设计语言：「清爽青绿 + 暖橙」——主色 `#0E8C82` / 深青 `#064E49` / 暖橙 `#FF7A3D`；米白微绿底色、大圆角卡片、柔和阴影、胶囊标签、品牌纸飞机 Logo 与四旋翼插画；中文字体使用系统字体（无外链字体）。
- 移动优先：单列卡片；`#app` 最大宽 `430px` 居中（桌面两侧留白 + 柔和背景）；固定底栏/操作栏/弹层均限制在 `430px` 内并居中（`max-width: var(--wg-app-max)` + `left:50%` 或 Vant popup 左右 `auto margin`）。
- 底部 Tabbar：胶囊悬浮式（首页 / 订单 / 我的），带 `env(safe-area-inset-bottom)` 安全区；吸底操作栏（菜品加购、购物车结算、结算提交、订单操作、评价提交、地址新增、入驻提交）均留安全区；关闭页面时自动隐藏。
- 触控 ≥44px：图标按钮 44×44、步进器按钮 44×44、复选 44×44、快捷标签/分类/取消原因 44px 高、底部 Tab 50px、Dialog 按钮 52px；输入框 16px 字号防 iOS 聚焦放大。
- 无横向溢出：`html/body overflow-x: clip` + 各横向滚动条内部滚动（商家、分类）；关键页面经自动断言 `scrollWidth <= innerWidth`（375/430）。桌面 1280 下 `#app` 430px 居中经断言。
- 图片：仅本地 `public/images/*.svg`；`SafeImage` 懒加载淡入 + 加载失败/空值 CSS 渐变占位；不引用外网图片/地图/字体。Vant 图标字体为 Vant CSS 内嵌 data-URI woff2（无 CDN 依赖）。
- 可访问性：语义化标题/按钮；图标按钮 `aria-label`；步进器/复选框/单选/评分/进度/电量 `aria-*`；表单 `label for`、`aria-invalid`、错误 `role=alert`；焦点可见样式；`prefers-reduced-motion` 降级动画。
- Vant 4：`unplugin-vue-components` + `VantResolver` 按需自动引入组件与样式；函数式 Toast/Dialog 样式在 `main.ts` 显式引入；主题通过 CSS 变量覆盖（`src/styles/tokens.css`）。未使用不兼容组件；未使用 `van-empty` 默认外链图片（自绘 `EmptyState`）。

---

## 4. 与契约的对齐、假设与偏差

实现以 `docs/接口与数据契约.md` v1.1（含 CHG-002）为准。**未修改任何契约字段名、路径或响应结构**；以下为前端侧的取舍/假设，均如实列出：

1. **轮询终态**：`COMPLETED`、`CANCELLED` 停止；`EXCEPTION` 继续轮询（可恢复为 READY / 关闭为 CANCELLED，且无人机可能返航中），`DELIVERED` 也继续轮询以观察返航/充电。详情页每次轮询同时请求订单详情与 tracking（2 个 GET）；列表轮询仅重拉 `GET /orders` 已加载页。
2. **取消按钮**严格依据 `availableActions.cancel`；字段缺失时才按 `WAIT_ACCEPT/ACCEPTED/READY/ASSIGNED` 兜底。「确认收货」同理（缺失回退 DELIVERED）；「去评价」按 `COMPLETED && !reviewed && !order.review` 展示（与契约 §7.2 一致）。
3. **requestId**：契约未规定生成算法；前端用 `wg-<uuid>`（≤64），按结算意图签名复用；订单创建成功后清除；用于超时/重复点击/刷新重试的幂等防重。`requestId` 不包含在签名里的价格，价格变化时仍由服务端重算并提示。
4. **金额差异**：`GET /orders/{id}` 与创建返回均以服务端 `productAmount/totalAmount` 为准；仅当服务端 `totalAmount` 与前端提交前展示的选中商品快照合计不一致时弹窗提示，并携带 `adjusted=1` 展示。
5. **部分结算**：选择「全选/部分勾选」时仅提交选中商品，成功后只移除已结算商品；未勾选商品保留在购物车。若购物车中存在未勾选商品，「清空已结算购物车」并非整车清空。界面已明示「已选 N 件」。
6. **图片**：后端 seed 返回 `/images/...`；前端按 `BASE_URL` 加 `/m/` 前缀以命中本地 `public/images` 副本。若后端换了图片 URL 规则（如绝对路径或 `/uploads/...`），需要同步调整 `src/utils/image.ts` 或 Nginx 静态路径。外网 URL 会原样使用（当前数据源不使用）。
7. **仅消费者可登录移动端**：merchant/admin 账号登录时提示并清出会话；这与总纲「移动仅做消费者 H5」一致，但不是契约接口层的强制要求，属前端产品收敛。
8. **表单约束（前端提前校验）**：注册按契约（用户名 3–30 位字母数字下划线、11 位手机号、密码 8–32 位含字母数字）；地址收货人 ≤50 / 手机号 11 位 / 详情 ≤255（schema 长度）；评价文字 ≤500（schema `VARCHAR(500)`）；备注 ≤200；快捷标签 ≤5 个（每个预设 ≤20 字）；入驻 `contactPhone` 按 11 位手机号校验（假设），店铺名/联系人/地址/营业时间上限按 schema；若后端校验更宽松，以更严格的前端为准；若后端更严格，则展示后端 message。
9. **预计时间文案**：去程阶段展示「预计 HH:mm 送达 · 约 N 分钟」；返航展示「返回机巢」；充电展示「充电完成」；`EXCEPTION/CANCELLED` 不显示 ETA。数值全部来自 tracking，不在前端推算到达时间。
10. **可选增强**：`/merchant-apply` 使用 D-01/D-02（CHG-002 允许 REJECTED 重提、40016 重名）；未实现「我的评价」列表（契约没有消费者评价列表接口；评价在订单详情与评价页展示）；未实现修改密码、资料编辑（非 Prompt_11 必需）。
11. **`/orders/:id/tracking` 的 `phase` 与 `phaseLabel`**：完全使用后端返回值；`getPhaseCopy` 在订单 CANCELLED/EXCEPTION/COMPLETED 时优先展示订单级文案（避免如「已完成订单的 phase 仍为 RETURNING」引起歧义），同时保留 phase 用于 ETA 与地图阶段标签。
12. **模拟坐标**：`LocationPicker` 的 8 个点位与静态校园示意地名为教学演示数据；订单详情显示 `receiverX/Y`，地图仅映射 tracking 坐标；未使用真实地图/地理编码。
13. **订单列表 Tab**：未使用 `statusGroup=CLOSED`（该分组同时含 CANCELLED 与 EXCEPTION），改用精确 `status` 实现「已取消 / 异常」两个独立 Tab。
14. **异常订单持续轮询**与「终态停止」的边界见第 1 条；如测试口径要求 EXCEPTION 也视为终态，只需调整 `src/utils/orderStatus.ts` 的 `TERMINAL_ORDER_STATUSES` 与测试（当前按状态机可恢复性选择继续轮询）。
15. **`AddressVO.isDefault` 真实后端返回 1/0**：backend 按 `docs/04` 与 lead E2E 口径保持 number（1/0）；`src/api/addresses.ts` 在 API 边界统一 `Boolean(...)` 归一化为 boolean（兼容 1/0 与 true/false），请求侧传 boolean，后端两种都收。UI/Pinia 均按 boolean 使用；真实联调报告记录原始 `{value:1,type:"number"}`。契约 §5.2 未显式标 boolean，此处按 docs/04 为准并在前端兼容。
16. **轮询是串行的**：详情页每轮并行请求订单详情与 tracking，**两者都结束**后 2 秒再排下一轮（避免慢请求叠加）；后端健康时实测 tracking 约 2 秒一次（真实联调 `6→8 / 2.5s`）。若后端 `GET /orders/{id}` 变慢（本机曾因 Redis/WSL 转发中断耗 ~2.4s），总周期会被拉长——根因在后端/环境，已记录于 `BUILD_RESULTS.md` §5.1；Redis 恢复后 5–10ms 正常。列表轮询一次并行重拉已加载页，同样在完成后 2 秒再排下一轮。

---

## 5. 3 分钟演示路径（真实后端 + PC 端配合）

> 前提：MySQL/Redis 已启动、`winggo-server` 已启动（本机 8081）、移动端 dev 以 `VITE_API_TARGET=http://127.0.0.1:8081` 启动；PC 端（管理员/商家）可用另一个窗口登录。移动端只读展示订单状态，接单、出餐、派单、推进配送均在 PC 端或由管理员操作（这是角色边界，不是移动端缺陷）。演示前如需重置种子数据，用 mysql 直接 `source database/schema.sql` + `source database/seed.sql`（PS5.1 下 `reset-demo-db.ps1` 有编码问题，命令见 `BUILD_RESULTS.md` §5.2）；并确认 `health.redis=UP`。

1. **登录（0:00–0:20）**：打开移动端 `/login` → 点「一键填入」→ 登录 → 首页。展示品牌 Hero、商家、搜索/分类与菜品卡片（本地占位图）。
2. **点餐加购（0:20–0:55）**：点「香煎鸡胸能量碗」进入详情 → 调整数量（+）→ 加入购物车（角标更新）→ 打开购物车。可展示取消勾选/全选、数量调整与「无人机配送（模拟）」说明。切换另一商家加购会弹「切换商家？清空并添加」确认（单商家规则）。
3. **结算下单（0:55–1:20）**：去结算 → 确认/更换收货地址（或「新增地址」）→ 填备注 → 查看模拟支付与金额明细 → 提交订单（模拟支付）。展示防重 loading 与「下单成功 · 模拟支付已完成」条，进入订单追踪（待接单）。可在「我的 → 收货地址」展示新增/编辑/设默认/删除。
4. **看配送追踪（1:20–2:05）**：PC 端商家接单 → 出餐；管理员派单 → `START_DELIVERY` → `BEGIN_LANDING`。手机订单详情每 2 秒自动刷新：步骤条走到「配送/送达」、无人机编号/状态/电量变化、SVG 航线出现已走航迹与当前位置动点、时间线新增事件；切到 PC 后手机页面隐藏自动暂停（回到手机立即刷新）。可演示手动刷新与「最近同步」。真实联调实测：`route=16 / traveled=9 / 当前位置 {433.33,356.67} / 进度 56% / 电量 79.2%`（DRN-001）。
5. **送达 → 确认收货 → 评价（2:05–2:45）**：管理员 `CONFIRM_DELIVERED` → 手机状态「已送达 / 无人机返航中」，底部出现「确认收货」→ 确认 → 订单「已完成」并出现「去评价」→ 进入评价页，选 4–5 星、点选标签、写文字 → 提交 → 「已评价」成功态 → 查看订单详情（评价卡片）。
6. **取消 & 收尾（2:45–3:00）**：另下一单（或选一个 `WAIT_ACCEPT/ACCEPTED/READY` 的种子订单）→ 取消订单 → 选择原因 → 确认 → 「已取消」+ 模拟退款编号；进入「我的」展示脱敏手机号、角色、模拟说明、退出登录。可选：商家入驻申请入口。

> 若没有 PC 端配合，种子数据中已有处于不同状态的订单：customer1 有 `WAIT_ACCEPT #1`、`READY #3/#5`、`DELIVERED #8`（无人机充电中，可确认收货）、`EXCEPTION #11`、`COMPLETED #12(已评价)/#14/#16`，可直接在 `/orders` 打开查看。完整真实联调（下单→接单→出餐→派单→起飞→降落→送达→确认收货→评价；取消；地址 CRUD；入驻申请；注册）已由 `scripts/qa-real.cjs` 自动跑通 **12/12 步**，详见 `BUILD_RESULTS.md` §5。

---

## 6. 需人工在 375px 视口验收的检查点

自动化已在 Chrome 158 headless 验证（375×812@2x、430×932@2x、1280×900）：无横向溢出、本地图片加载、主要交互/轮询/路由守卫/单商家/requestId/防重/金额差异提示/地址 CRUD/入驻申请/评价防重；截图见 `qa-artifacts/mock/`。真实后端联调 12/12 步（`qa-artifacts/real/`，24 张截图）亦已自动通过。**以下仍需人工（真机 / 真浏览器）验收**：

- [ ] **真机安全区**：iPhone（带 Home Indicator / 刘海）Safari 下 Tabbar、吸底操作栏、弹层底部不被遮挡，`viewport-fit=cover` 生效；`env(safe-area-inset-bottom)` 正常。
- [ ] **iOS Safari 字体与输入**：输入框聚焦不触发页面缩放（字号 16px）；中文换行、价格数字字体、SVG 文字在 iOS 渲染正常；`position: fixed` 吸底栏在软键盘弹出时的表现可接受。
- [ ] **真实触摸**：商家/分类横向滑动顺滑且不带动整页横移；点按加购/步进器/复选/标签热区足够（≥44px）且无误触；长按不选中文本。
- [ ] **小屏 375×667**：地址弹层、取消弹层、评价页、订单追踪可滚动到所有内容，底部固定栏不遮挡最后一行；Hero 文案不被插画遮挡；键盘弹出时弹层滚动可用。
- [ ] **长文案压力**：较长店铺名/菜品名/地址/备注、极端价格（如 1234.50）与中文+数字混排不溢出；超长评价在已评价卡片换行正常。
- [ ] **真实图片失败兜底**：在浏览器 DevTools 中屏蔽 `/m/images/*` 或删除一张图，确认 `SafeImage` 显示渐变占位且布局不塌陷（自动测试覆盖了组件级 error 回退，未在真机断网下验收）。
- [ ] **生产部署 `/m/`**：Nginx 下直接访问 `/m/orders/101`、刷新 `/m/orders/101`、分享 `/m/dish/1` 均返回页面（history fallback）；`/m/assets/*`、`/m/images/*` 命中；`/api/` 代理正确；图片路径为 `/m/images/...`。
- [ ] **路由与历史**：手机浏览器返回键/手势在 首页 → 菜品 → 购物车 → 结算 → 订单详情 的返回符合预期；下单成功后按返回进入订单列表（非空结算页）。
- [ ] **弱网/断网**：首页、订单列表、订单详情、地址、评价在断网/超时下的错误提示、重试、保留旧数据提示符合预期；恢复网络后轮询自动恢复。
- [ ] **轮询实际观感**：订单配送中切后台 30 秒再回前台，数据立即刷新；页面进入 `COMPLETED/CANCELLED` 后不再闪烁/转圈；列表切换 Tab 不残留旧数据。
- [ ] **真实设备上的视口**：430px 大屏手机（Pro Max 等）排版无异常；桌面 1280/1440 下手机宽度居中、背景不突兀。
- [ ] **辅助功能**：VoiceOver/TalkBack 对图标按钮、评分、步进器、单选的朗读；键盘 Tab 焦点顺序与可见焦点；`prefers-reduced-motion` 下动画减弱。
- [ ] **真实后端复跑**：真实 E2E 已自动通过 12/12（见 `BUILD_RESULTS.md` §5）；答辩前建议按第 5 节再复跑一次 3 分钟路径，人工确认 `EXCEPTION`、`DELIVERED` 返航/充电、`ASSIGNED` 取消、金额差异（真实环境价格不变时不触发差异弹窗，差异场景由 mock QA 覆盖）等边界与显示一致。

---

## 7. 测试与质量记录

详见 [`BUILD_RESULTS.md`](BUILD_RESULTS.md)（真实命令、环境、输出、时间、限制）。摘要：

- `npm run type-check` / `npm run build`：通过（vue-tsc + vite build）。
- `npm run test`：Vitest 4 个文件 **53 个用例全部通过**（购物车 store/持久化清洗、金额、状态步骤条/文案/ETA、requestId、航线工具、校验、SafeImage/StarRating/CheckBox/PriceText/OrderStatusTag 组件）。
- `scripts/qa-visual.cjs`：Chrome headless，**24/24 步通过**，45 张截图；覆盖 375 首页/搜索分类/登录/商家切换/菜品/购物车/结算/订单追踪（含轮询、隐藏暂停、恢复、终态停止的请求计数断言）/评价防重/确认收货/取消/异常/订单列表轮询/地址 CRUD/个人中心/入驻申请/金额差异/退出/守卫 redirect/430px/1280 桌面居中/控制台零 pageerror。
  - 轮询断言实测：配送中 `before=2 → after=3`（2.5s 内）、电量显示 `71% → 70%`；隐藏期间计数 `3 → 3`，恢复可见后 `3 → 4`；ORDER `COMPLETED` 后 `settled=6 → afterStop=6`；订单列表「全部」`1 → 2`、「已完成」`1 → 1`。
  - 布局断言：全部主页面 `scrollWidth ≤ innerWidth`（375/430）；`#app` 宽 430、左右居中（1280 下 left=425, right=855）；图片加载失败数为 0；pageerror 0。
  - **重要**：该 QA 使用脚本内 route 拦截返回契约形状样例数据，用于视觉与前端交互验证，**不是真实后端联调**。真实后端联调结果见 `BUILD_RESULTS.md` 第 5 节。
- `qa-artifacts/mock/`：上述样例数据截图（45 张）与 `report.json`；**仅作视觉/行为证据，不代表真实后端数据**。
- `scripts/qa-real.cjs`：**真实后端联调（无任何拦截）12/12 步通过**，24 张真实截图（`qa-artifacts/real/`）、75 次真实 API；实测：真实订单 #18 `WG202612200010` 金额 53.6（26.8×2）、requestId `wg-...`、真实派单 DRN-001、tracking `route=16/traveled=9/进度 56%`、真实轮询 2.5s 内 `6→8`、hidden `8→8`、恢复 `8→9`、COMPLETED 后 `12→12`、评价 `id=4`（4 星+3 标签+文字）、取消 #19 得 `REFUND-20261220204328-9440`、地址 CRUD 后恢复 seed 默认 id1、入驻申请 `id=3 PENDING`、新注册 `qamobile01`（id=6）。完成后演示库与 Redis 已重置为干净 seed 并核验（`orders total=17`、customer1 8 单、地址 3 条默认 id1 等，见 `BUILD_RESULTS.md` §5.2）。

---

## 8. 已知限制（如实）

- 不包含真实支付/退款渠道、真实地图、真实无人机遥测；所有相关展示均为模拟。
- 没有 WebSocket/SSE 推送：状态刷新依赖 2 秒轮询（页面隐藏暂停），非实时推送。
- 无「我的评价」聚合列表、无优惠券/积分/会员、无资料编辑/修改密码、无 PWA/离线缓存；「我的评价」在订单详情与评价页可见。
- 不实现自动派单/自动推进（按总纲与契约，由 PC 管理端手动推进）；移动端不提供任何推进/审核按钮。
- 商家入驻为可选增强；实际审核在 PC 端进行，移动端只展示状态。
- 真实后端联调已执行并全部通过（`BUILD_RESULTS.md` §5）；真机 / iOS Safari / Nginx 生产部署 / 读屏等人工验收项见 README §6 与 `BUILD_RESULTS.md` §7。
