# PC 端 QA 记录（前端交互自检 + 真实后端只读联调）

> 执行时间：2026-12-20 20:29（契约 Stub 全链路交互）与 20:35（真实后端只读联调），Asia/Shanghai。  
> 工具：Playwright（`playwright-core`，系统 Chrome headless）+ Vite dev server（`http://127.0.0.1:5173`）。

| 轮次 | 环境 | 结果 | 证据 |
|---|---|---|---|
| ① 前端全链路交互自检 | Vite 5173 → 临时契约兼容 Stub（系统临时目录，非仓库代码） | **83 / 83 项通过**；0 pageerror；0 Vue warning；1 条预期内 401（错误密码测试） | [`QA_REPORT.json`](./QA_REPORT.json)、[`playwright-run.log`](./playwright-run.log)、[`screenshots/`](./screenshots) |
| ② 真实后端 API 只读冒烟 | 真实 `winggo-server.jar`（从 `winggo-server/target` 复制的快照，跑在 8082；MySQL 3307 / Redis UP） | **36 / 36 项通过**（字段/路径/权限/角色/错误码） | [`real-api-smoke.log`](./real-api-smoke.log) |
| ③ 真实后端 UI 只读冒烟 | Vite 5173（`VITE_API_TARGET=http://127.0.0.1:8082`）→ 真实后端 | **29 / 29 项通过**；0 console error / warning；0 pageerror；0 个 ≥400 响应 | [`REAL_BACKEND_UI_REPORT.json`](./REAL_BACKEND_UI_REPORT.json)、[`real-ui-smoke.log`](./real-ui-smoke.log)、[`screenshots-real/`](./screenshots-real) |

> 第 ②③ 轮为**只读**联调（没有执行派单、推进、审核、接单等会写库的动作，以免污染共享演示库）。真实后端上的写路径（自动/人工派单 → 5 个推进事件 → 异常恢复/关闭、审核通过/驳回、接单/拒单/出餐等）**尚未在真实后端执行**；这些路径的第 ① 轮交互已通过 Stub 验证，真实后端写路径验收待由 lead/测试统一执行或重置演示库后进行（见 `../BUILD_RESULTS.md`）。

## 重要边界（第 ① 轮 Stub 交互自检）

- 第 ① 轮执行时，真实后端尚未在可用端口运行（后端仍在并行构建/测试），因此交互验证使用了一个**临时契约兼容 Stub**：放在系统临时目录（`%TEMP%\winggo-pc-qa\mock-server.mjs`），**不在本仓库、不属于应用代码、不随交付物发布**。应用代码（`src/api`）中没有 mock 数据，所有请求均为真实 HTTP 请求、统一走 `src/api/http.ts`。
- 该 Stub 按 `docs/接口与数据契约.md` v1.1 实现登录、看板、订单、调度、异常、机队、审核、商家工作台等接口，并为了覆盖更多 UI 状态额外构造了 2 个商家与若干订单（**与 `database/seed.sql` 的演示数据不完全一致**）。
- 因此第 ① 轮（`screenshots/`、`QA_REPORT.json`）只能证明：**前端的交互、布局、错误态、竞态清理与接口调用形状（按契约）自洽**；真实后端只读联调见第 ②③ 轮（`screenshots-real/`）——后者使用真实 seed 数据（17 单→测试期间并行进程又新增 1 单、3 机巢、7 无人机、2 商家、9 菜品）验证了读取与渲染。写路径与最终演示数据验收仍待执行。

## 覆盖范围（第 ① 轮 Stub 全链路交互）

| 模块 | 检查内容 |
|---|---|
| 登录 / 守卫 | 登录页渲染、演示账号一键填入、错误密码内联提示（401/20003 不当会话失效）、管理员 / 商家登录跳转、待审核商家仅可访问店铺信息、消费者登录引导移动端、未登录访问管理端重定向、404 页面 |
| 运营概览 | 4 个待办、统计卡与真实看板数据渲染、待派队列、机队概况、无横向溢出 |
| 商家审核 | 4 个统计卡、列表行、待审核抽屉、审核表单可见、关闭抽屉 |
| 菜品审核 | 列表、待审核抽屉、审核表单、图片占位、关闭抽屉 |
| 订单总览 | 分页表格 10 行、订单详情抽屉（商品/金额/地址/时间线/配送）、轨迹抽屉（SVG 地图 + 进度 + 无人机 + 时间线） |
| 调度中心 | 初始队列/候选、默认展示 3 架满足条件候选、展开后全部候选 + 逐条未通过原因、自动派单、active 轨迹抽屉（路线 + 时间线）、5 个 `allowedEvents` 手动推进事件（每次二次确认）、异常登记 → 恢复 → 再登记 → 关闭、异常按钮与已关闭退队提示、机队面板 8 张卡片 |
| 机队与机巢 | 机巢/无人机双页签切换、两个新增弹窗（含坐标拾取器）、无横向溢出 |
| 数据看板 | 5 张指标卡、5 个 ECharts canvas、无意外空态、热销菜品榜、无横向溢出 |
| 响应式 | 1440 → 1024 → 768：侧栏自动折叠（78px）、页面无横向溢出、调度中心 1024 两栏 / 768 单栏可用 |
| 商家 1 | 工作台 2 个待接单、接单 → 备餐中 → 上报出餐（待派送计数 +1）、拒单弹窗提交、订单明细抽屉、菜品管理 12 张卡片 / 分类面板 / 编辑/分类/新增弹窗、店铺信息（评价摘要 4.7 分 6 条、最近 5 条评价）、编辑资料表单与坐标拾取 |
| 商家 2（待审核） | 仅「入驻审核 / 店铺信息」菜单、不展示评价摘要、审核状态横幅、访问工作台/管理端被重定向回店铺信息 |
| 边界 | 退出登录、404、无未捕获异常 |

## 真实后端只读联调摘要（第 ②③ 轮）

- 后端启动：`java -jar winggo-server.jar --server.port=8082`（从 `target/winggo-server.jar` 复制的临时快照；环境变量 `WINGGO_JWT_SECRET` 使用本地演示值、`WINGGO_DB_*` 指向 127.0.0.1:3307/winggo、`WINGGO_REDIS_*` 127.0.0.1:6379；健康检查 `database=UP, redis=UP`）。临时快照与日志已清理，未修改 `winggo-server/` 源码。
- API 冒烟（`real-api-smoke.mjs`，36 项）：登录 admin/merchant1/merchant2、`/auth/me`、看板全部字段、待派/进行中队列、订单详情（items/timeline/availableActions）、追踪（route/traveled/allowedEvents）、候选（7 架候选 / 2 架满足条件 / reasons 字段）、订单/商家/菜品/机巢/无人机分页字段、商家 stats/orders/categories/dishes/profile/reviews/summary、待审核商家 profile 可用但评价接口 403、商家访问管理端 403/30002、未登录 401/20000。**36/36 通过**。
- UI 只读冒烟（`real-ui-smoke.mjs`，29 项）：运营概览（17 单、今日 9 单、完成率 35.3%、平均配送 13.9 分钟）、订单总览 17 笔 + 详情抽屉、调度中心（待派 4、候选 2/7、未通过可展开、当前订单地图/摘要）、进行中订单追踪（充电中、16/16 航点、DRN-005 48%）、轨迹抽屉（路线 + 时间线）、机队 3 座机巢 / 7 架无人机、看板 5 个画布与真实指标、商家审核 2 条 + 抽屉、菜品审核 + 抽屉、商家 1 工作台 / 菜品 9 道 / 店铺评价 4.3 分、商家 2 待审核只读页。**29/29 通过，0 console errors/warnings**。
- 数据说明：只读冒烟期间观察到后台由其他并行进程新建了 1 笔订单（工作台 `全部订单 18`），不是本次 QA 写入；说明页面轮询/刷新可正确反映实时数据变化。
- 真实后端截图见 `screenshots-real/`（`real-01` ~ `real-17`）。

## 截图索引（第 ① 轮 Stub：`screenshots/`）

| 文件 | 说明 |
|---|---|
| `01-login-1440.png` | 登录页（1440×900） |
| `03-admin-overview-1440.png` | 管理员运营概览（全页） |
| `04-admin-merchants.png` / `05-merchant-audit-drawer.png` | 商家审核列表 / 待审核抽屉 |
| `06-admin-dishes.png` / `07-dish-audit-drawer.png` | 菜品审核列表 / 待审核抽屉 |
| `08-admin-orders.png` / `09-order-detail-drawer.png` / `10-tracking-drawer.png` | 订单总览 / 详情抽屉 / 轨迹抽屉 |
| `11-dispatch-initial.png` / `11b-dispatch-initial-full.png` | 调度中心初始态（视口 / 全页） |
| `12b-tracking-active.png` | 已派单待装阶段的轨迹抽屉（16 点航线、当前位置、进度、无人机/任务） |
| `16-dispatch-after-charge-complete.png` | 全链路推进完成后的调度中心 |
| `18-dispatch-exception.png` | 异常订单状态与恢复 / 关闭操作 |
| `21-fleet-nests.png` / `22-fleet-drones.png` | 机队与机巢（机巢页 / 无人机页） |
| `23-drone-dialog.png` / `24-nest-dialog.png` | 新增无人机弹窗 / 新增机巢弹窗（坐标拾取） |
| `25-dashboard-1440.png` | 数据看板（全页：指标卡 + 5 图 + 榜单） |
| `26-overview-1024.png` / `27-dispatch-1024.png` / `28-dispatch-768.png` | 1024 概览 / 1024 调度（全页）/ 768 调度（全页） |
| `30-merchant-workbench.png` | 商家接单工作台（全页） |
| `35-reject-dialog.png` | 拒单弹窗（必填原因 + 快捷原因） |
| `38-merchant-dishes.png` | 商家菜品管理（全页） |
| `39-dish-edit-dialog.png` | 编辑菜品弹窗（本地图片选择器） |
| `42-shop-profile.png` / `43-shop-edit.png` | 店铺信息（评价摘要 + 最近评价）/ 编辑资料 |
| `44-merchant2-pending-shop.png` | 待审核商家店铺信息（只读 + 审核说明） |
| `45-customer-login-notice.png` | 消费者账号 PC 登录引导 |

## 截图索引（第 ②③ 轮真实后端：`screenshots-real/`）

`real-01-overview.png`（真实运营概览）、`real-02-orders.png`、`real-03-order-detail.png`、`real-04-dispatch.png` / `real-04b-dispatch-full.png`（真实调度中心，候选 2/7）、`real-05-dispatch-active.png`（充电中订单追踪）、`real-06-tracking.png`（真实轨迹抽屉）、`real-07-fleet-nests.png`、`real-08-fleet-drones.png`、`real-09-dashboard.png`（真实看板：17 单 / 35.3% / ¥437.00 / 13.9 分钟）、`real-10-merchants.png`、`real-11-merchant-drawer.png`、`real-12-dishes.png`、`real-13-dish-drawer.png`、`real-14-workbench.png`、`real-15-merchant-dishes.png`、`real-16-shop.png`（评价 4.3 分）、`real-17-merchant2-pending.png`。

## 复跑说明（真实后端就绪后）

本次 QA 脚本依赖临时 Stub；真实后端就绪后，建议以真实后端重新执行 UI 走查（至少覆盖：登录三角色、调度中心自动 + 人工派单、5 个推进事件、异常恢复/关闭、审核通过/驳回、商家接单/拒单/出餐、菜品上下架、看板刷新）。  
构建与真实后端启动问题见 `../BUILD_RESULTS.md`；本目录不包含 Stub 源码（一次性临时文件，不属于交付物）。

## 本次 QA 中提前发现并已修复的产品问题

1. `ShopProfileView` 漏引入 `CoordPicker` 组件（编辑模式会渲染成未知标签）→ 已补 import，并在复跑中通过。
2. 调度中心三栏布局在 1440 宽下候选列表（8 架）全部展开导致整页约 3700px；改为默认只展示满足条件候选 + 「展开未通过硬条件的候选」，侧栏内部滚动 → 全页降到约 1814px。
3. 模拟地图在原尺寸下文字过小（viewBox 缩放约 0.37）→ 整体放大点位标记、标签、图例符号与无人机浮签，并在无人机停在取/收货点时抬高浮签避免遮挡。
4. 登录页宽 1440 时右侧「模拟航线」浮层与第三个特性卡重叠 → 浮层在 <1760px 隐藏。
5. 订单总览状态列 `已出餐 · 待派单` 被裁切 → 列宽 122 → 142。
6. 弹窗过高（新增机巢弹窗在 900px 视口下 footer 不可见）→ 全局弹窗 `max-height` + body 内部滚动，顶部间距调为 7vh；坐标拾取器画布压扁到 2.75:1。
7. 看板状态图例标签截断（`已出餐 · ...`）→ 图例加宽并将 READY 文案改为 `已出餐·待派单`。
8. 若干英文枚举/技术词直出（READY/ASSIGNED/STANDBY/eligibleCount 等）→ 全部改为中文描述。
9. 构建环境问题：系统 `%TEMP%` 下 esbuild 临时文件清理偶发 `Access is denied` → `scripts/build.mjs` 把 TEMP 隔离到工程内 `.tmp-build/` 再执行相同三条命令。
