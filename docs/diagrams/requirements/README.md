# 需求阶段图表（docs/diagrams/requirements）

> 对应文档：`docs/02_需求规格说明书.md`（正文）。图号与正文 §6.6「图—正文—源文件对照表」一致。
> 上游基线：`docs/00_项目总纲与工作协议.md`、`docs/接口与数据契约.md` v1.1、`docs/变更说明.md` CHG-001 / CHG-002。
> 本目录只放需求阶段（A-1）的 PlantUML 源文件、实际渲染产物与本说明；概要/详细设计图见 `docs/diagrams/outline/`、`docs/diagrams/detail/`。

## 1. 图表清单

| 图号 | 源文件（可编辑） | 渲染产物 | 图类型 | 内容摘要 | 正文引用 |
|---|---|---|---|---|---|
| 图 2-1 | `01_use_case_diagram.puml` | `01_use_case_diagram.png` / `.svg` | 用例图 | 三类参与者（CUSTOMER / MERCHANT / ADMIN）、系统边界、24 个 UC（UC-01～UC-24）、13 条 `<<include>>`、5 条 `<<extend>>`、图例 | §5.1、§5.3 |
| 图 2-2 | `02_main_activity.puml` | `02_main_activity.png` / `.svg` | 活动图（新语法） | 下单→接单→出餐→派单→待装→配送→降落→签收→完成；含「是否有可用无人机」「是否取消」「是否异常」「是否确认收货」「是否评价」判断，以及送达后确认收货/评价与返航/充电的 `fork`/`fork again`/`end fork` 并行线 | §6.1 |
| 图 2-3 | `03_cancel_activity.puml` | `03_cancel_activity.png` / `.svg` | 活动图（新语法） | 取消订单路径：允许状态（含 ASSIGNED+LOADING 未起飞）、有/无活跃任务的原子处理、DELIVERING 起拒绝（409/50006） | §6.2 |
| 图 2-4 | `04_exception_activity.puml` | `04_exception_activity.png` / `.svg` | 活动图（新语法） | 配送异常：登记（READY / ASSIGNED+LOADING / DELIVERING 三阶段）、OPEN 处理决定 REOPEN / CLOSE / 暂不处理、非法状态与无 OPEN 记录的错误码 | §6.2 |
| 图 2-5 | `05_order_state.puml` | `05_order_state.png` / `.svg` | 状态图 | 订单 9 状态（含 CANCELLED / EXCEPTION）合法迁移、事件与守卫；`BEGIN_LANDING` 订单不变；异常恢复/关闭；评价不改变状态 | §6.3 |
| 图 2-6 | `06_drone_state.puml` | `06_drone_state.png` / `.svg` | 状态图 | 无人机 6 状态生命周期、取消/异常旁路、派单硬条件、运行态保护 | §6.4 |
| 图 2-7 | `07_task_state.puml` | `07_task_state.png` / `.svg` | 状态图 | 配送任务 8 状态生命周期、`active_order_id` 唯一索引、取消/异常/恢复/关闭分支 | §6.4 |
| 图 2-8 | `08_dispatch_activity.puml` | `08_dispatch_activity.png` / `.svg` | 活动图（新语法） | 派单判定：逐机硬条件过滤、耗电与距离公式、排序/rank、无候选 60000、人工选机 60004、幂等、Redis 短锁、事务条件更新与冲突 60003 | §6.5、§5.4 UC-14/UC-15 |
| 图 2-9 | `09_er_sketch.puml` | `09_er_sketch.png` / `.svg` | ER 草图（信息工程记法） | 14 个主要实体、关键属性、主键/外键/唯一约束与主要关系；作为需求输入，完整 ER 与 DDL 见 `docs/03`、`docs/04`、`database/schema.sql` | §7 |

> 说明：`01_use_case_diagram.puml` 中图例文字也出现了 `<<include>>` / `<<extend>>` 字样；实际关系箭头为 13 条 include、5 条 extend（以 `UCxx ..> / .> UCyy` 行为准）。

## 2. 渲染环境与结果（真实执行记录）

- 渲染工具：PlantUML **1.2024.7**（`plantuml-1.2024.7.jar`），JDK 17，Windows；源文件与输出均为 UTF-8，命令显式带 `-charset UTF-8`。
- 布局：图 2-1 使用 `!pragma layout smetana`（本机无 Graphviz `dot`）；其余活动图/状态图使用 PlantUML 内置布局；图 2-9 使用 Smetana 正交连线（无需 Graphviz）。
- 渲染命令（在仓库根目录执行；`<plantuml.jar>` 为本地下载的临时工具，未入库）：

```powershell
$java = '<JDK17>/bin/java.exe'
$jar  = '<plantuml-1.2024.7.jar 的本地路径>'
$out  = 'docs/diagrams/requirements'
Get-ChildItem $out -Filter '*.puml' | ForEach-Object {
  & $java '-Dfile.encoding=UTF-8' "-Djava.io.tmpdir=$env:TEMP\winggo-plantuml\tmp" `
      -jar $jar -charset UTF-8 -tpng -o $out $_.FullName
  & $java '-Dfile.encoding=UTF-8' "-Djava.io.tmpdir=$env:TEMP\winggo-plantuml\tmp" `
      -jar $jar -charset UTF-8 -tsvg -o $out $_.FullName
}
```

- **本机执行备注**：本环境 Java 对系统默认临时目录无写权限，实际渲染时将 `-Djava.io.tmpdir` 指向仓库外一个可写临时目录（`<workspace>/.tmp-winggo-plantuml/tmp`）后成功；其他机器若默认临时目录可写可省略该参数，或改成自己的可写目录。
- 执行结果（2026-12-20）：9 个 `.puml` 全部渲染成功，产出 **9 张 PNG + 9 张 SVG**，渲染进程退出码 0、无错误输出。
- 已人工查看 9 张 PNG，核对：中文无乱码、图号/UC 编号与正文一致、分支和箭头可读；修正过的问题：PlantUML 类图把含 ASCII 括号的字段当作方法隐藏（ER 草图改用全角括号书写类型）、`↔` 字形缺失（改为文字“对应”）、活动图多重 `else` 语法错误（改为 `elseif`）、`fork` 与泳道布局过宽（主流程图改为单列并保留 `fork`/`join`）。以上均为渲染/表述问题，不涉及需求口径变更。
- 未做：未用 Graphviz 渲染；未在浏览器/文档站点中逐图肉眼验收导出的 SVG（SVG 已生成，供矢量查看）。

### 2.1 图片尺寸（PNG 源尺寸，便于排版）

| 图号 | 尺寸（px） | 图号 | 尺寸（px） |
|---|---|---|---|
| 图 2-1 用例图 | 1153 × 1463 | 图 2-6 无人机状态图 | 1070 × 1051 |
| 图 2-2 主流程活动图 | 1213 × 2639 | 图 2-7 配送任务状态图 | 1725 × 943 |
| 图 2-3 取消路径活动图 | 1154 × 485 | 图 2-8 派单判定活动图 | 1213 × 1693 |
| 图 2-4 异常路径活动图 | 2121 × 882 | 图 2-9 ER 草图 | 1690 × 1124 |
| 图 2-5 订单状态图 | 1739 × 1084 | — | — |

## 3. 与正文的编号约定

- 需求编号：`FR-01`～`FR-10`（冻结，不重编号，见 `docs/02` §4.3）。
- 用例编号：`UC-01`～`UC-24`（见图 2-1 与 `docs/02` §5.2；核心规约见 §5.4；全量追溯见 §9）。
- 验收条目：`AC-<FR 两位>-<序号两位>`，如 `AC-03-04`；非功能验收：`NFR-*`（见 `docs/02` §8）。
- 状态与枚举：与 `docs/接口与数据契约.md` §2、§3 完全一致；手动推进事件 5 个：`START_DELIVERY`、`BEGIN_LANDING`、`CONFIRM_DELIVERED`、`CONFIRM_RETURNED`、`COMPLETE_CHARGING`。
- 图号：`图 2-1`～`图 2-9`，仅在本目录与 `docs/02` 使用；`docs/03` 起使用 `OUT-xx`、`DET-xx`，不混用。

## 4. 修改规则

1. 任何颜色、排版、文字勘误：只改 `.puml` 后按 §2 重新渲染同名 PNG/SVG，并在提交说明记录。
2. 任何 UC / FR / 状态 / 事件 / 错误码变化：先按 `docs/变更说明.md` 登记（CHG-xxx），再同步 `docs/02` 正文与追溯矩阵，最后修改本目录源文件并全部重渲染；不得只改图不改正文。
3. 本目录不存放测试执行结果；验收状态见 `docs/06_测试报告.md` 与 `docs/02` §8.4。
