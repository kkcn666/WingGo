# 详细设计图源文件（DET-01～DET-09）

本目录保存 `docs/04_详细设计说明书.md` 引用的 PlantUML 源文件及同目录 PNG 预览（2026-12-20 生成）。

| 图号 | 源文件 | 预览 | 正文引用 |
|---|---|---|---|
| DET-01 | `DET-01_派单主流程活动图.puml` | `DET-01_派单主流程活动图.png` | 04 §3.1.7、§2.5 |
| DET-02 | `DET-02_候选无人机过滤与排序活动图.puml` | `DET-02_候选无人机过滤与排序活动图.png` | 04 §3.1.4～3.1.6 |
| DET-03 | `DET-03_订单状态图.puml` | `DET-03_订单状态图.png` | 04 §3.2.3 |
| DET-04 | `DET-04_无人机状态图.puml` | `DET-04_无人机状态图.png` | 04 §3.2.4 |
| DET-05 | `DET-05_配送任务状态图.puml` | `DET-05_配送任务状态图.png` | 04 §3.2.5 |
| DET-06 | `DET-06_三线协同与并行推进状态图.puml` | `DET-06_三线协同与并行推进状态图.png` | 04 §3.2.6 |
| DET-07 | `DET-07_派单与缓存一致性时序图.puml` | `DET-07_派单与缓存一致性时序图.png` | 04 §3.1.12、§6.1 |
| DET-08 | `DET-08_状态推进与缓存失效时序图.puml` | `DET-08_状态推进与缓存失效时序图.png` | 04 §3.2.6、§6.1 |
| DET-09 | `DET-09_异常登记恢复关闭活动图.puml` | `DET-09_异常登记恢复关闭活动图.png` | 04 §3.2.8 |

## 渲染说明

- 已验证环境：PlantUML 1.2024.7 + OpenJDK 17（`-charset UTF-8`）；活动图/状态图/时序图无需 Graphviz。`OUT-*` 与 ER 图使用内置 Smetana 布局（`!pragma layout smetana`）。
- 示例命令：

```powershell
java -Dfile.encoding=UTF-8 -Djava.io.tmpdir=<writable-temp> -jar plantuml-1.2024.7.jar -charset UTF-8 -tpng -o <output-dir> .\*.puml
```

- `.puml` 为源文件（权威）；`.png` 为 2026-12-20 实际渲染的预览。修改源文件后请重新渲染并更新同目录 PNG。
- 关键口径须与 `docs/04_详细设计说明书.md` §3 一致：候选全集、原始距离计算/展示 round2、电量 HALF_UP 1 位、轨迹 16 点（DELIVERY 为第 11 点）、三线日志事件名见 CHG-003。若改动涉及契约/CHG，请先登记 `docs/变更说明.md` 再同步本目录图源与正文。
