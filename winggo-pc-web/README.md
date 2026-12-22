# 翼递 WingGo · PC 端（管理员 + 商家工作台）

> Vue 3 + Vite + TypeScript + Element Plus + Pinia + Vue Router + Axios + ECharts  
> 低空校园外卖配送调度平台 —— 管理员运营审核 / 可解释派单 / 模拟航线追踪 / 机队机巢 / 数据看板，以及商家接单与菜品工作台。

本工程是翼递 WingGo 的 PC 端唯一工程（管理员与商家共用一套布局，按角色显示菜单）。所有页面数据均来自契约接口（`/api/v1`），**应用代码内没有任何写死的 mock 数据**；数据为空时展示 0 / 空态，接口失败时展示错误态与重试。

---

## 1. 快速开始

环境：Node.js 24（已验证 v24.14.0）、npm 11（已验证 11.9.0）。Windows PowerShell 下 `npm.ps1` 可能被执行策略阻止，请使用 `npm.cmd`：

```powershell
cd winggo-pc-web
& 'C:\Program Files\nodejs\npm.cmd' install
& 'C:\Program Files\nodejs\npm.cmd' run dev          # http://localhost:5173
& 'C:\Program Files\nodejs\npm.cmd' run build        # vue-tsc + tsc + vite build → dist/
& 'C:\Program Files\nodejs\npm.cmd' run preview      # 预览 dist/，http://localhost:4173
```

> 构建入口 `scripts/build.mjs` 依次执行 `vue-tsc --noEmit -p tsconfig.json`、`tsc --noEmit -p tsconfig.node.json`、`vite build`，并把 `TEMP/TMP` 隔离到工程内 `.tmp-build/`（本机系统 `%TEMP%` 下 esbuild 清理临时文件会偶发 `Access is denied`，属环境问题）；原始命令保留为 `npm run build:raw`。真实执行记录见 [`BUILD_RESULTS.md`](./BUILD_RESULTS.md)。

### 后端地址与代理

| 变量 | 默认 | 说明 |
|---|---|---|
| `VITE_API_BASE` | `/api/v1` | 所有请求统一前缀（见 `.env.development` / `.env.production`） |
| `VITE_API_TARGET` | `http://localhost:8080` | 仅开发环境：Vite 把 `/api` 代理到该地址；可用进程环境变量覆盖 |

本机 8080 被其他程序占用时，可把后端运行在 8081 并覆盖代理目标：

```powershell
$env:VITE_API_TARGET = 'http://localhost:8081'
& 'C:\Program Files\nodejs\npm.cmd' run dev
```

也可以复制 `.env.example` 为 `.env.development.local` 写入 `VITE_API_TARGET=http://localhost:8081`（`*.local` 已被 `.gitignore` 忽略）。

生产部署：`npm run build` 后将 `dist/` 交给 Nginx，`/api` 反向代理到后端，history 路由 fallback 到 `index.html`（`deploy/nginx.conf` 由部署负责人维护）。

### 演示账号（来自契约 §1 / 后端 seed，未编造额外账号）

| 账号 | 角色 | 说明 |
|---|---|---|
| `admin` | 平台管理员 | 全部管理端路由 |
| `merchant1` | 商家（已通过） | 云栈轻食·东区店；接单工作台 / 菜品管理 / 店铺信息 |
| `merchant2` | 商家（待审核） | 巷口热卤·西区店；仅可查看店铺信息与审核状态 |

统一口令：`WingGo@2026`。登录页可点击任一演示账号一键填入；账号也支持手机号登录。  
消费者账号（如 `customer1`）在 PC 登录会被引导至移动端 H5（`/m/`），不会写入登录态。

---

## 2. 路由与页面清单（契约 §7.1）

| 角色 | 路径 | 页面 | 关键能力 |
|---|---|---|---|
| 公开 | `/login` | 登录 | 演示账号一键填入、错误内联提示、消费者引导 `/m/`、登录后按角色与 `redirect` 跳转 |
| ADMIN | `/admin/overview` | 运营概览 | 问候 Hero、今日 4 项 KPI（今日订单 / 今日模拟交易额 / 完成率 / 平均配送时长）、实时待派队列、待办事项、机队概况 |
| ADMIN | `/admin/merchants` | 商家审核 | 状态概览四卡、关键字/状态筛选、分页、申请详情抽屉、通过 / 驳回（驳回必填意见）、已审核只读 |
| ADMIN | `/admin/dishes` | 菜品审核 | 状态概览、关键字/商家/审核状态/上下架筛选、分页、菜品图片与详情抽屉、通过 / 驳回（驳回自动下架） |
| ADMIN | `/admin/orders` | 订单总览（只读） | 订单号/状态/日期筛选、分页表格、订单详情抽屉（明细/金额/地址/时间线/配送信息）、轨迹追踪抽屉 |
| ADMIN | `/admin/dispatch` | **调度中心** | 三队列（待派 / 进行中 / 异常）、候选解释、自动派单、人工选机、SVG 模拟地图、`allowedEvents` 手动推进、异常登记/恢复/关闭、2 秒追踪、2.5 秒机队、5 秒队列/候选轮询、机队状态面板 |
| ADMIN | `/admin/fleet` | 机队与机巢 | 机巢 / 无人机双页签；分页筛选；新增 / 编辑弹窗；0–1000 坐标拾取；机巢启停；删除确认；引用冲突展示后端原因 |
| ADMIN | `/admin/dashboard` | 数据看板 | 5 张指标卡 + 5 个真实聚合图表（趋势柱线、状态环图、机队状态柱、平均电量仪表、商家 Top5 横向柱）+ 热销菜品 Top5；手动刷新；空态/加载态 |
| MERCHANT | `/merchant/workbench` | 接单工作台 | 状态 Tab + 订单号搜索；接单 / 拒单（必填原因）/ 上报出餐；订单卡片、明细抽屉；每 20 秒静默刷新 |
| MERCHANT | `/merchant/dishes` | 菜品管理 | 分类新增/编辑/删除与筛选；菜品卡片（状态/审核状态/驳回原因）；新增/编辑；上下架；删除；本地图片选择器与失败兜底 |
| MERCHANT | `/merchant/shop` | 店铺信息 | 店铺资料查看/编辑、Logo 选择、取餐点坐标拾取、审核状态横幅、评价摘要（平均分/星级分布）、最近 5 条评价 |
| 任意 | `/:pathMatch(.*)*` | 404 | 品牌化 404 页与返回工作台入口 |

角色守卫（`src/router/index.ts`）：

- 未登录访问内部页 → `/login?redirect=...`，登录后回到原页（仅接受同角色前缀的站内路径）；
- `CUSTOMER` 不可进入 PC；`MERCHANT` 只能访问 `/merchant/*`；`ADMIN` 只能访问 `/admin/*`；
- 待审核 / 已驳回商家只能访问 `/merchant/shop`，访问工作台会被重定向并提示；审核通过后自动解锁；
- 过期 / 无效 Token（HTTP 401 + 20000/20001/20002）→ 清理本地会话并跳转登录（`登录状态已失效`）；
- 根路径 `/` 重定向 `/login`，已登录的非消费者访问 `/login` 会被送回各自工作台。

---

## 3. 核心页面说明

### 3.1 调度中心（`/admin/dispatch`）

- **三队列**：待派来自 `GET /admin/dispatch/pending`；进行中来自 `GET /admin/dispatch/active`；异常来自 `GET /admin/orders?status=EXCEPTION&size=100`（契约没有专门的异常队列接口，这里严格复用 G-01 的 `status` 精确过滤，不新增字段）。队列每 5 秒静默刷新，支持手动刷新与「刷新全部」。
- **候选解释**：选中 READY 订单即调用 `GET /admin/dispatch/orders/{id}/candidates`。默认展示满足全部硬条件的候选（含推荐排名 `rank`）；「展开未通过硬条件的候选」可查看所有候选的 `reasons` 与完整判定明细；若 `eligibleCount=0` 自动展开全部（无可用候选不会展示假成功）。阈值区展示本次派单的 `energyPer100Units`、起飞/降落耗电、安全余量、充电目标；`需求电量 = 去程耗电 + 返程耗电 + 安全余量`。
- **自动派单**：调用 `POST .../auto`；成功显示无人机与任务号并切换到进行中；若后端返回 409 / 60000，读取 `data`（`DispatchFailureVO`）弹出「无法自动派单」解释弹窗（逐机 `reasons` + 阈值 + eligibleCount），**不修改任何前端状态，不显示假成功**；幂等返回会明确提示。
- **人工选机**：只能选择 `eligible=true` 的候选；点击「人工派单」→ 二次确认（展示机巢、到店距离、当前电量、需求电量、订单重量、载重余量）→ `POST .../assign`。409 / 60004 展示后端 message 并刷新候选。
- **SVG 模拟地图**（`src/components/RouteMap.vue`）：原生 SVG，不接地图 SDK / 不申请 Key、不引用外网资源。以归一化坐标 0–1000 直映 1000×1000 画布；示意底图含道路/建筑/绿地/指北针；展示机巢（启用/停用/候选高亮）、取餐点、收货点、完整 16 点航线（虚线）、已走路迹（渐变实线）、无人机当前位置与脉冲环；待派阶段展示候选机巢→取餐点→收货点示意连线；地图文案明确标注「教学模拟 · 非真实地理信息」。
- **手动推进**：按钮**严格来自** `tracking.allowedEvents`（经 `ADVANCE_EVENT_ORDER` 固定顺序展示），覆盖 `START_DELIVERY / BEGIN_LANDING / CONFIRM_DELIVERED / CONFIRM_RETURNED / COMPLETE_CHARGING`；每次点击二次确认 → `POST /admin/orders/{id}/delivery/advance` → 成功后同时刷新详情、追踪、队列、机队；失败展示后端错误并刷新（并发冲突 80002 后动作列表会自动校正）。前端从不自行拼接或修改状态。
- **异常处理**：仅当 `availableActions.exception=true`（或兜底状态 READY/ASSIGNED/DELIVERING）显示「登记异常」；弹窗按当前阶段解释影响、必填 1–200 字原因、提供快捷原因 → `POST .../exception`。异常订单根据 `availableActions.resolveException` 显示「恢复为待派单（REOPEN）」与「关闭异常并取消订单（CLOSE）」，二次确认后调用 `/exception/resolve`；恢复后回到待派队列并自动加载候选，关闭后保留只读详情。
- **追踪抽屉**（`src/components/TrackingDrawer.vue`）：地图 + 进度条 + 阶段 + ETA + 无人机（电量/载重/机巢/当前位置）+ 配送任务 + 状态时间线 + 模拟声明。每 2 秒轮询 `GET /orders/{id}` 与 `GET /orders/{id}/tracking`，到 `COMPLETED / CANCELLED / EXCEPTION` 自动停止；关闭 / 切换订单 / 卸载时清理定时器与请求序号。
- **机队实时状态**（`src/components/dispatch/FleetBoard.vue`）：全部无人机卡片（编号、型号、状态、电量、机巢、当前任务、载重），状态筛选、每 2.5 秒轮询、可点击执行中的无人机定位到对应订单。
- **轮询与并发**：追踪 2 秒、机队 2.5 秒、队列/候选 5 秒（`visibilitychange` 隐藏时暂停、恢复时立即拉取并重启）；切换订单使用请求序号 + `AbortController` 丢弃过期响应；组件卸载时停止全部定时器、移除监听、取消在途请求。

### 3.2 数据看板（`/admin/dashboard`）

全部数字来自 `GET /admin/dashboard/overview`，无写死示例：

1. **近 7 日订单趋势**：ECharts 柱状（订单数）+ 折线（完成数），按上海自然日，后端缺失补 0；
2. **订单状态分布**：环形图 + HTML 图例（数量与占比），中心显示订单总数；
3. **机队状态分布**：柱状图（STANDBY/LOADING/DELIVERING/LANDING/RETURNING/CHARGING）；
4. **机队平均电量**：仪表盘 + 机队摘要（总数 / 待命 / 低电量 / 平均电量）；
5. **商家订单 Top 5**：横向柱状图（悬停显示有效金额，仅有效订单口径）；
6. 附带 **热销菜品 Top 5** 榜单（销量条 + 金额，仅有效订单明细）。

指标卡：订单总数、今日订单、订单完成率、今日模拟交易额、平均配送时长。  
空库时每张图展示空态（KPI 为 0，不显示假数据）；首次加载展示骨架；请求失败展示错误态与重试；手动刷新带 loading；`EChart.vue` 内建 `ResizeObserver` + window resize 自适应，卸载时 `disconnect + removeEventListener + dispose`。

### 3.3 商家工作台

- **接单工作台**：仅本店订单（后端按登录商家隔离）；Tabs：全部 / 待接单 / 备餐中 / 待派送 / 已派单 / 配送中 / 已送达 / 已完成 / 已取消 / 异常（用精确 `status`，不依赖未明确的 `statusGroup` 支持）；订单卡片展示顾客、地址、商品摘要、金额、重量、等待/备餐时长；`WAIT_ACCEPT` 可接单 / 拒单（拒单弹窗必填 1–200 字原因 + 快捷原因），`ACCEPTED` 可上报出餐；按钮 loading + 全局 busy 防重复；操作后刷新统计与列表，若明细抽屉打开则同步 `reload()`；每 20 秒静默刷新。
- **菜品管理**：左侧分类（新增/编辑/删除/点击筛选；有菜品不可删 → 展示后端 40007 原因）；右侧卡片网格（分页 12/24/48、关键字/分类/上下架/审核状态筛选）；卡片直接显示审核状态、驳回原因与「待审核 / 已通过未上架」提示；新增/编辑弹窗含本地 14 张示例图选择与自定义 URL（`SmartImage` 加载失败回退占位图）；上下架与删除均二次确认；编辑保存后按契约重置为 `PENDING + OFF_SALE`（界面明示）。
- **店铺信息**：已通过商家可编辑全部资料与取餐点坐标（`CoordPicker` 0–1000 点击/拖动/方向键拾取）；保存后同步顶部商家名（不改变审核状态、不退出登录）；显示评价摘要（平均分、总数、5→1 星分布）与最近 5 条评价。待审核 / 已驳回商家只展示审核状态横幅、店铺资料（只读，不请求评价接口），审核通过（profile 返回最新状态 / 重新登录）后自动解锁。

---

## 4. 工程结构

```
winggo-pc-web/
├─ public/images/            # 本地占位图（dish-01..14、merchant-01/02、placeholder-dish/shop；不引用外网）
├─ src/
│  ├─ api/                   # 请求层：http.ts（axios 实例/拦截/解包/ApiError/silent）、types.ts（契约 DTO）、auth/admin/merchant/orders.ts、index.ts
│  ├─ components/            # BrandMark / StatusTag / SmartImage / EmptyState / ErrorState / PageHeader / StatCard / PaginationBar / EChart /
│  │                         # OrderTimeline / RouteMap / CoordPicker / AuditDecisionPanel / OrderDetailDrawer / TrackingDrawer
│  │  └─ dispatch/           # DispatchQueue / CandidateList / FleetBoard
│  ├─ layouts/AppLayout.vue  # 深蓝侧栏 + 顶栏（面包屑、上海时钟、用户菜单）；768–1199 自动折叠为图标栏，<768 抽屉导航
│  ├─ router/                # 路由、角色守卫、菜单配置（menu.ts）
│  ├─ stores/                # auth（token/user 持久化 + /auth/me 校验）、ui（侧栏折叠）
│  ├─ styles/                # tokens.css 设计令牌 / base.css 全局工具与动效 / element.css Element Plus 重塑
│  ├─ utils/                 # constants（枚举中文/色调/推进事件元数据）、format（上海时间/金额/重量/等待）、access、session
│  ├─ views/                 # LoginView、NotFoundView、admin/*（7 页）、merchant/*（3 页）
│  ├─ App.vue / main.ts      # Element Plus 中文 locale、401 处理器、全局错误兜底
├─ .env.development / .env.production / .env.example
├─ index.html                # 首屏加载动画 + 品牌 favicon
├─ vite.config.ts            # /api 代理（VITE_API_TARGET）、vendor 分包（vue/element/echarts）
├─ tsconfig.json / tsconfig.node.json / env.d.ts
├─ BUILD_RESULTS.md          # 真实构建与自检结果（命令、环境、输出摘要、限制）
└─ README.md
```

### API 层约定（`src/api/http.ts`）

- Axios 实例：`baseURL = VITE_API_BASE || '/api/v1'`，超时 20s；请求拦截器读取本地 Token 附加 `Authorization: Bearer <token>`；
- 响应拦截器：HTTP 2xx 且统一 `Result.code === 0` → 由 `request` 封装解包 `data`；`code !== 0` → 抛出 `ApiError(message, { status, code, data })`；
- 错误：`401` 且 `code ∈ {20000,20001,20002}` → 清会话 + 跳转登录（防重复提示）；登录接口自身的 `401/20003` 不作为会话失效处理，登录页内联展示「账号或密码错误」；`403/400/409/5xx/网络/超时` 统一中文提示（优先使用后端 `message`）；
- `silent: true`：由页面自行渲染内联错误/专属弹窗（登录、轮询、无候选解释、审核表单等）时跳过全局 Toast；`signal` 用于取消过期请求；
- 所有接口路径与 DTO 字段集中在 `src/api/*.ts` / `types.ts`，视图层不直接拼 URL；
- 所有状态经 `StatusTag` + `src/utils/constants.ts` 映射为中文与统一色调，不裸露英文枚举；金额 `¥` 千分位两位小数；时间按 `Asia/Shanghai` 解析格式化（即使浏览器时区不同也正确）。

### 体验与可访问性

- 设计语言：深蓝（#0a213b / #06182c）+ 青绿（#0d9488 / #14b8a6）+ 冰蓝底（#f2f6fa）；大圆角卡片、轻阴影、统一图标、`tabular-nums` 数字；自绘折纸机翼品牌标识、雷达航线 Hero、模拟地图。
- 响应式：≥1440 调度中心三栏 / 1200–1439 两栏 + 侧栏面板下移 / 1024 左右两栏 → 单栏 / <768 抽屉导航；README 所列页面在 1440、1024、768 宽度下均无横向溢出（见 QA）。
- 加载 / 空 / 错误 / 重试 / 防重复提交 / loading 按钮在全部列表、抽屉、弹窗中实现；图片 `SmartImage` 先回退本地占位图，再失败则 CSS 占位。
- 动效遵循 `prefers-reduced-motion`；弹窗支持 Esc 关闭（提交中禁止关闭）；键盘可操作候选卡片（Enter/Space）、坐标拾取器（方向键，Shift 加速）。
- 数字与时间统一 `format*` 工具，等待时长每 30 秒刷新一次。

---

## 5. 与契约的对齐说明 / 实现边界

1. **无 mock**：应用代码内没有写死的演示数据；所有列表、详情、图表均经 `src/api` 请求真实接口。当前仓库不包含任何本地假数据服务。
2. **状态与动作**：状态中文映射严格按契约 §2；配送推进按钮只使用 `tracking.allowedEvents`；异常恢复/关闭只用 `availableActions.resolveException`；`availableActions.exception` 优先；派单只使用 G-05/G-06。
3. **审核意见**：按契约 D-05 / D-20 —— 驳回必填 1–200 字，通过选填；通过结果、驳回原因与已审核只读态均在抽屉中呈现。
4. **异常队列数据来源**：契约没有专门的异常队列接口，调度中心用 `GET /admin/orders?status=EXCEPTION&size=100` 复用 G-01；未新增契约外字段。
5. **队列中不展示坐标**：`OrderSummaryVO` 不含取餐点/收货点坐标/备注；这些字段只在订单详情（E-03）与追踪（E-04）返回。因此队列显示商家/金额/重量/地址/等待时长，选中订单后在地图与订单摘要条展示取餐点/收货点坐标与备注。未擅自要求后端新增字段；若产品要求队列直接展示坐标，可由后端在 `OrderSummaryVO` 补充或前端逐条拉详情（当前未采用后者以避免 N+1 请求）。
6. **商家状态 Tab**：采用精确 `status`（9 个订单状态 + 全部），未依赖契约只在 G-01 明确列出的 `statusGroup=DISPATCH_ACTIVE`，避免后端未实现该分组时的不确定行为。
7. **待审核 / 已驳回商家**：只能访问 `/merchant/shop`，只展示审核横幅、店铺资料（只读）与审核指引，不请求评价接口；`PUT /merchant/profile` 虽为 MERCHANT 可调用，但本前端对非 APPROVED 商家禁用编辑（按「待审核商家仅可看 profile 与审核状态」的提示口径，且无需为待审核商家提供自助重提）。若要支持待审核/驳回商家在 PC 修改并重提，请以后端 D-01 重提接口 + 产品确认后再放开。
8. **调度策略**：按契约，自动定时推进、顺路合并、已派单后的改派均不实现；人工选机只针对 READY 订单的 `eligible=true` 候选。
9. **模拟边界**：SVG 底图（建筑/道路/绿地/湖面/指北针）为固定示意装饰，与无人机/订单真实坐标无关；页面多处标注「教学模拟 / 非真实地理信息」。金额 / 支付 / 退款为模拟。
10. **看板口径**：按契约 v1.1 —— 完成率、今日模拟交易额、平均配送时长、机队摘要、Top 商家/菜品仅有效订单等均由后端返回，前端只做展示格式化；`完成率` 等不做前端重算。
11. **`VITE_API_TARGET`**：按契约与 README 约定默认回退 `http://localhost:8080`；开发时可用进程环境变量或 `.env.development.local` 覆盖为 8081。

> 未发现需要新增/变更契约字段的阻塞项。若联调发现后端返回字段/口径与契约不一致，请以契约 v1.1 为准由后端修复；前端类型集中在 `src/api/types.ts` 便于统一调整。

---

## 6. 三分钟演示脚本（PC 端）

> 建议提前启动后端（8081 为例）、MySQL、Redis；PC 端：`$env:VITE_API_TARGET='http://localhost:8081'; npm run dev`；移动端另开 5174。

1. **登录**（0:00–0:15）：打开 `http://localhost:5173/login`，点击演示账号「平台管理员」→「进入工作台」→ 运营概览。指出今日指标、待派 4 单、待审核商家/菜品、机队概况。
2. **调度中心**（0:15–1:15）：左侧菜单「调度中心」。选中待派订单 → 右侧候选解释（硬条件、排序、推荐 #1、展开未通过候选查看原因）；点击「自动派单」→ 成功提示并出现推进动作；依次点击「装餐完成 · 起飞」→「开始降落」→「确认送达」→「确认返航到位」→「充电完成」（每次二次确认）。展示地图：完整虚线航线、已走轨迹、无人机位置、图例、航迹百分比。切换「进行中」查看 2 秒追踪 / 打开「轨迹与时间线」抽屉看时间线。
3. **移动端同步**（1:15–1:35）：在移动端 H5 登录 `customer1` 查看对应订单状态与轨迹同步更新（真实后端联调时演示；本机可用两队账号对照）。
4. **异常处理**（1:35–1:55）：选中一笔待派订单 →「登记异常」→ 选择快捷原因 → 确认（订单进入异常队列）；随后「恢复为待派单」→ 候选重新出现；或再次登记后「关闭异常并取消订单」→ 展示已取消详情与模拟退款号。
5. **机队与机巢 / 审核**（1:55–2:25）：「机队与机巢」查看机巢在册/可用数量 → 停用/启用确认 → 编辑无人机档案（运行态只读说明）。「商家审核」打开待审核商家抽屉 → 选择通过/驳回并填写意见；「菜品审核」同理。
6. **数据看板**（2:25–2:50）：切到「数据看板」→ 5 张指标卡、趋势、环图、机队、仪表、Top 商家、热销菜品；点击「手动刷新」。
7. **商家工作台**（2:50–3:00）：退出管理员 → 登录 `merchant1`：接单工作台（接单 / 拒单 / 上报出餐）→ 菜品管理（分类/审核状态）→ 店铺信息（评价摘要）；或登录 `merchant2` 展示待审核只读状态。

---

## 7. 真实构建与自检结果

- `npm install`：实际执行成功（116 packages，1m）。
- `npm run build`：**真实通过** —— `vue-tsc` 0 error、`tsc` 0 error、`vite build` 2351 modules，`✓ built in 10.99s`，`dist/` 68 个文件约 3.0 MB（未压缩）。
- 详细命令、环境、输出摘要、失败与修复记录见 [`BUILD_RESULTS.md`](./BUILD_RESULTS.md)。

### 已完成的验证（真实执行）

1. **前端全链路交互自检**（Playwright + 系统 Chrome + 临时契约兼容 Stub，Stub 位于系统临时目录、不在仓库、不属于应用代码）：**83 / 83 项通过**，0 pageerror、0 Vue warning；唯一 console error 为「错误密码登录」的预期 401。覆盖全部 11 个页面 + 抽屉/弹窗/全链路（自动派单 → 5 个推进事件、异常登记 → 恢复 → 关闭、接单 → 出餐、拒单、审核抽屉、机队弹窗、看板 5 个 ECharts、1440/1024/768 响应式、角色守卫、消费者提示、404）。证据见 [`qa/QA_REPORT.json`](./qa/QA_REPORT.json)、[`qa/screenshots/`](./qa/screenshots)、[`qa/README.md`](./qa/README.md)。
2. **真实后端只读联调**（`winggo-server.jar` 运行在 8082；Vite 代理指向 8082）：
   - API 只读冒烟 **36 / 36 通过**：登录三角色、`/auth/me`、看板全字段、待派 4 / 进行中 2、订单详情、追踪、候选（7 架 / 2 架 eligible）、订单 17 / 商家 2 / 菜品 14 / 机巢 3 / 无人机 7、商家工作台统计/菜品/评价、越权 403 与未登录 401。
   - UI 只读冒烟 **29 / 29 通过**，0 console error / warning / pageerror / ≥400 响应：真实 seed 数据下概览（17 单、今日 9、完成率 35.3%、平均配送 13.9 分钟、交易额 ¥437.00）、订单总览、调度中心（待派 4、候选 2/7、进行中追踪「充电中 · 16/16 航点 · DRN-005 48%」）、轨迹抽屉、机队 3 机巢 / 7 无人机、看板 5 图、商家审核 2 条、菜品审核、商家 1（工作台、9 道菜品、评价 4.3 分）、商家 2 待审核只读。
   - 真实后端截图见 [`qa/screenshots-real/`](./qa/screenshots-real)；报告 [`qa/REAL_BACKEND_UI_REPORT.json`](./qa/REAL_BACKEND_UI_REPORT.json)；日志 [`qa/real-api-smoke.log`](./qa/real-api-smoke.log)、[`qa/real-ui-smoke.log`](./qa/real-ui-smoke.log)。
3. 只读联调未改动共享演示库（期间观察到其他并行进程新建 1 单，工作台随即显示 18 单，属正常实时数据变化）；临时后端快照与进程已清理，未改 `winggo-server/` 源码。

### 未完成 / 待人工验收

- **真实后端写路径全链路**（自动/人工派单 → 5 个推进事件 → 异常恢复/关闭；审核通过/驳回；接单/拒单/出餐；菜品上下架/编辑；机队机巢增删改）与特殊错误分支（无候选 409 `DispatchFailureVO`、60004、80002 并发、70003/70012 引用冲突、40007、40016 等）—— 为避免污染共享 17 单演示库未在真实后端执行写操作；相同页面流程已在 Stub 轮验证通过，建议在重置演示库后由 lead 跑全链路 E2E 或人工验收。
- 真实移动端 ↔ PC 端同步演示（依赖移动端与后端联调环境）。
- 768–1199 更细的人工视觉走查、Firefox/Safari 兼容、完整无障碍审计（已自动检查 768/1024/1440 无横向溢出，并实现基础键盘操作）。
- Stub 数据与 seed 不完全一致（增加了少量商家/订单用于覆盖状态），**Stub 结果不作为真实后端联调证据**；真实后端只读联调结果为第 2 项。

---

## 8. 已知限制与后续建议

- 首屏 bundle 含 Element Plus（约 947 KB gzip 305 KB）与 ECharts（约 1.04 MB gzip 343 KB）整包；已通过 `manualChunks` 拆分为独立缓存 chunk，若上线可改为按需引入/按图表 tree-shake 进一步减小体积。
- 真实后端联调时，请重点核对：`/auth/me` 商家状态、`availableActions` 与 `allowedEvents`、DispatchFailureVO 的 `data` 透传、分页字段、时间格式与长文本截断、状态计数 `pages`、并发 80002 的错误提示。
- 图表在极窄（<600px）宽度下会自动堆叠；PC 端主要面向 ≥768 宽度，<768 为附加可用的抽屉导航模式。
- 本工程未接入任何真实地图、真实支付、真实无人机或第三方云服务。
