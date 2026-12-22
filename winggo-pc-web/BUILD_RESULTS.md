# 翼递 WingGo · PC 端构建与验证结果（真实执行记录）

> 工程：`winggo/winggo-pc-web` · 执行日期：2026-12-20（Asia/Shanghai）  
> 环境：Windows（PowerShell）· Node **v24.14.0** · npm **11.9.0** · JDK 17（仅用于启动真实后端做只读联调）  
> 说明：本文件只记录实际执行过的命令与结果；未执行项已明确标注「待执行 / 待人工验收」。

## 1. 依赖安装

```powershell
cd winggo-pc-web
& 'C:\Program Files\nodejs\npm.cmd' install --no-audit --no-fund
# → added 116 packages in 1m   （exit 0）
```

安装后的关键版本（`npm ls --depth=0` 实际输出）：

| 包 | 版本 | 包 | 版本 |
|---|---|---|---|
| vue | 3.5.48 | vue-router | 4.6.5 |
| pinia | 3.0.4 | element-plus | 2.14.10 |
| @element-plus/icons-vue | 2.3.2 | echarts | 5.6.0 |
| axios | 1.22.0 | vite | 6.4.6 |
| typescript | 5.7.3 | vue-tsc | 2.2.12 |
| @vitejs/plugin-vue | 5.2.4 | @types/node | 22.20.8 |

`package-lock.json` 已生成并保留。

## 2. 构建结果（最终：通过）

最终执行命令与结果：

```powershell
cd winggo-pc-web
& 'C:\Program Files\nodejs\npm.cmd' run build
# > node scripts/build.mjs
# [build] ▶ vue-tsc 类型检查（src + SFC）        → 0 error
# [build] ▶ tsc 类型检查（vite.config.ts）      → 0 error
# [build] ▶ vite 生产构建
# vite v6.4.6 building for production...
# ✓ 2351 modules transformed.
# ...
# ✓ built in 10.99s
# [build] ✓ 类型检查与生产构建全部通过，产物位于 dist/
# exit 0
```

- **产物**：`dist/`，68 个文件，约 **3051 KB**（未压缩）；`dist/index.html` 3.53 KB（gzip 1.53 KB）。
- **关键 chunk**（gzip）：`index` 98.55 kB（38.07 kB）· `vendor-vue` 116.29 kB（45.21 kB）· `vendor-element` 947.17 kB（305.21 kB）· `vendor-echarts` 1,036.32 kB（343.40 kB）· `DispatchCenterView` 61.86 kB（19.30 kB）· `index.css` 约 397 kB（约 56 kB）。
- 完整输出留存：[`qa/build-final.log`](./qa/build-final.log)。
- `npm run build` 对应的完整静态检查 = `vue-tsc --noEmit -p tsconfig.json`（含 `.vue` SFC 模板类型检查）+ `tsc --noEmit -p tsconfig.node.json` + `vite build`，全部通过；没有跳过类型检查。

### 2.1 构建过程中真实遇到的问题（已修复）

| 轮次 | 命令 | 结果 | 处理 |
|---|---|---|---|
| 1 | `npm run build`（原始 `vue-tsc && tsc && vite build`） | **失败**：`vue-tsc` 报错（`import.meta.env` 缺类型、Axios 拦截器返回值类型、Element Plus 表格插槽 `DefaultRow` 与 VO 类型不匹配、未使用导入、`DispatchFailureVO` 无 `orderWeightGrams`） | 将 `env.d.ts` 纳入 `tsconfig.json` include；重写 `http.ts` 响应解包（拦截器保留 `AxiosResponse`，由 `request` 封装解包）；表格模板显式 `row as XxxVO`；清理未用导入；失败弹窗不再读取契约外的 `orderWeightGrams` |
| 2 | 同上 | **失败**：`src/api/http.ts(9,59): 'AxiosResponse' is declared but its value is never read` | 移除未用导入 |
| 3 | 同上（类型检查已通过） | **失败（环境原因）**：`[vite:esbuild-transpile] remove C:\Users\...\AppData\Local\Temp\esbuild-xxx: Access is denied.`（已 transform 2351 modules，约 9.5s） | 与源码无关：本机 `%TEMP%` 下 esbuild 临时文件清理被系统策略/占用阻止。把 `TEMP/TMP` 指向工程内 `.tmp-build/` 后重跑 |
| 4 | `TEMP/TMP=.tmp-build npm run build` | **通过**：`✓ built in 11.60s` | 验证了同一套类型检查 + vite build 可通过 |
| 5 | 修复 UI QA 发现项后再次直接 `npm run build` | 类型检查通过，但 `vite build` 再次出现同样的 `%TEMP%` esbuild 清理 `Access is denied` | 增加 `scripts/build.mjs`：仅将 `TEMP/TMP` 隔离到工程内 `.tmp-build/`，随后以子进程顺序执行**完全相同的三条命令**（vue-tsc、tsc、vite build），构建后清理 `.tmp-build/`；原命令保留为 `npm run build:raw` |
| 6 | `npm run build`（最终） | **通过**：`✓ built in 10.99s`，`[build] ✓ 类型检查与生产构建全部通过` | 记录见上；`dist/` 已生成 |

> 备注：`scripts/build.mjs` 只是 Windows 环境下规避 esbuild 临时目录权限问题的构建包装器，不改变工具链、不跳过类型检查；在普通环境 `npm run build:raw` 等价。`vite.config.ts` 将 `chunkSizeWarningLimit` 设为 1800（因为整包 Element Plus 与 ECharts 为较大 vendor；上线建议按需引入/tree-shake，属于已知优化项，不影响构建通过）。

## 3. 自动化验证（实际执行）

### 3.1 前端全链路交互自检（临时契约 Stub，非真实后端）

- 工具：Playwright（`playwright-core` + 系统 Chrome headless，1440×900 / 1024 / 768）；Vite dev server `http://127.0.0.1:5173` → 临时 Stub（系统临时目录，**不在仓库、不属于应用代码**）。
- 结果：**83 / 83 项检查通过**；`pageErrors=0`；`failedRequests=0`；`consoleWarnings=0`；`consoleErrors=1`，为「错误密码登录」测试的预期 HTTP 401（登录页已正确内联显示后端「账号或密码错误」，未按会话失效处理）。
- 覆盖：登录/角色守卫/重定向、运营概览、商家审核、菜品审核、订单总览 + 详情 + 轨迹抽屉、调度中心（候选解释/展开未通过候选/自动派单/5 个 `allowedEvents` 手动推进/异常登记→恢复→再登记→关闭/2 秒追踪抽屉/机队面板）、机队机巢双页签与弹窗、数据看板 5 个 ECharts 画布、响应式 1440/1024/768 无横向溢出、商家 1 全流程（接单→出餐、拒单、菜品管理弹窗、店铺信息/编辑/评价摘要）、商家 2 待审核只读、消费者引导、404。
- 证据：[`qa/QA_REPORT.json`](./qa/QA_REPORT.json)、[`qa/playwright-run.log`](./qa/playwright-run.log)、[`qa/screenshots/`](./qa/screenshots)。
- **边界**：Stub 数据为 QA 构造（比 seed 多商家/订单以覆盖状态），此轮**不能**当作真实后端联调证据。

### 3.2 真实后端 API 只读冒烟

- 真实后端：`winggo-server/target/winggo-server.jar` 的临时快照，运行在 **8082**（`--server.port=8082`；从 `scripts/backend-run.ps1` 读取本地演示环境变量；`/api/v1/health` 返回 `status=UP, database=UP, redis=UP`）。
- 脚本：`real-smoke.mjs`（Node `fetch`，逐接口校验 HTTP 状态 + `code` + 契约字段是否齐全）。
- 结果：**36 / 36 通过**，包括：admin/merchant1/merchant2 登录与 `/auth/me`、看板全部字段、待派 4 / 进行中 2、订单详情（items/timeline/availableActions）、追踪（`allowedEvents` 等）、候选（7 架 / 2 架 eligible / reasons / thresholds）、订单 17 / 商家 2 / 菜品 14 / 机巢 3 / 无人机 7 分页字段、merchant1 的 stats/orders/categories/dishes/profile/reviews/summary、merchant2 的 profile 可用 + 评价接口 403、商家访问管理端 403/30002、未登录 401/20000。
- 证据：[`qa/real-api-smoke.log`](./qa/real-api-smoke.log)。

### 3.3 真实后端 UI 只读冒烟

- Vite dev server（5173）以 `VITE_API_TARGET=http://127.0.0.1:8082` 指向真实后端；Playwright 只做读取/导航/打开抽屉，**不执行业务写操作**。
- 结果：**29 / 29 项通过**；`consoleErrors=0`、`consoleWarnings=0`、`pageErrors=0`、`badResponses=0`。
- 关键真实数据核对：运营概览「订单总数 17 / 今日 9 / 完成率 35.3% / 平均配送 13.9 分钟 / 今日模拟交易额 ¥437.00」；调度中心「待派 4 / 候选 7 架中 2 架满足条件」；进行中订单追踪「充电中 · 16/16 航点 · DRN-005 48%」；机队 3 座机巢 / 7 架无人机；看板 5 个 ECharts 画布与 17 单指标；商家审核 2 条；商家 1 工作台 / 菜品 9 道 / 店铺评价 4.3 分（3 条）；商家 2 待审核只读与 403 评价不请求。
- 证据：[`qa/REAL_BACKEND_UI_REPORT.json`](./qa/REAL_BACKEND_UI_REPORT.json)、[`qa/real-ui-smoke.log`](./qa/real-ui-smoke.log)、[`qa/screenshots-real/`](./qa/screenshots-real)。
- 说明：只读冒烟期间，另一个并行进程在共享演示库中新建了 1 笔订单（工作台随后显示 18 单）；非本次 QA 写入，亦侧面验证页面轮询/刷新可反映实时数据。
- 清理：QA 使用的后端快照 jar、临时日志、Vite/后端进程均已停止/删除；未改动 `winggo-server/` 源码与 `database/`。

## 4. 未执行 / 待人工验收项

| 项目 | 状态 | 说明 |
|---|---|---|
| **真实后端写路径全链路**（自动/人工派单 → 5 个手动推进 → 异常登记/恢复/关闭；审核通过/驳回；接单/拒单/出餐；菜品上下架/编辑；机队机巢增删改） | **待执行** | 只读联调已验证 GET 与登录/权限；写路径交互已在 Stub 轮通过，但未对共享演示库执行真实写操作（避免污染 17 单演示数据）。建议 lead 在重置演示库后跑 `scripts/lead-e2e.mjs` 或由验收人手动走一遍。 |
| 真实后端特殊错误分支（409 无候选 `DispatchFailureVO` 弹窗、60004 人工选机失败、80002 并发冲突、70003/70012 引用冲突、40007 分类有菜、40016 店名重复等） | **待执行** | 前端已按契约实现错误展示与刷新；Stub 仅覆盖了部分正常/异常分支；需真实后端造数验证文案与 `data` 结构。 |
| 真实移动端 ↔ PC 端同步演示（下单一端、调度/推进另一端） | **待人工验收** | 依赖移动端与后端联调环境。 |
| 768–1199 宽度完整人工视觉走查（除 1024/768 的自动无溢出与截图外） | **待人工验收** | 已自动检查 768 / 1024 / 1440 无横向溢出并留存截图；更细的视觉/交互手感需人工确认。 |
| Firefox / Safari / 移动端浏览器兼容 | **待人工验收** | 仅用 Chrome 执行了自动化自检。 |
| 无障碍完整审计（键盘全流程、读屏） | **待人工验收** | 已做候选卡片键盘选择、坐标拾取方向键、弹窗焦点与按钮 aria 等基础支持，未做完整审计。 |
| 后端未就绪时的网络错误态（登录页/各列表 error + retry 的真实断网表现） | **部分验证** | 代码路径统一由 `silent + ErrorState + 重试` 实现；未在真实后端断网场景逐页截图验证。 |

## 5. 结论

- PC 端工程从零实现完毕，**TypeScript 类型检查与生产构建真实通过**（`vue-tsc` + `tsc` + `vite build`，2351 modules，`dist/` 已产出）。
- 与真实后端的**只读联调全部通过**（API 36/36、UI 29/29，0 控制台错误/警告），真实 seed 数据各页渲染正常。
- 全部 11 个页面/路由、调度中心全链路（含 2 秒追踪、5 个推进事件、异常闭环、SVG 模拟地图、候选解释与自动/人工选机）、ECharts 看板、机队机巢 CRUD/启停、商家工作台/菜品管理/店铺信息均已实现；详见 `README.md` 与 `qa/README.md`。
- 真实后端写路径 E2E、移动端同步与人工视觉走查待后续验收（见 §4）。
