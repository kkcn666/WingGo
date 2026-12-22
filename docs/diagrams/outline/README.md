# 概要设计图源文件（OUT-01～OUT-05）

本目录保存 `docs/03_概要设计说明书.md` 引用的 PlantUML 源文件及同目录 PNG 预览（2026-12-20 生成）。

| 图号 | 源文件 | 预览 | 正文引用 |
|---|---|---|---|
| OUT-01 | `OUT-01_分层架构图.puml` | `OUT-01_分层架构图.png` | 03 §2.2 |
| OUT-02 | `OUT-02_模块划分与依赖图.puml` | `OUT-02_模块划分与依赖图.png` | 03 §2.3 |
| OUT-03 | `OUT-03_实体关系图.puml` | `OUT-03_实体关系图.png` | 03 §5.2、04 §5.2 |
| OUT-04 | `OUT-04_部署拓扑图.puml` | `OUT-04_部署拓扑图.png` | 03 §2.5、§6.4 |
| OUT-05 | `OUT-05_双端页面导航与角色视图.puml` | `OUT-05_双端页面导航与角色视图.png` | 03 §4.2/§4.3 |

## 渲染说明

- 已验证环境：PlantUML 1.2024.7 + OpenJDK 17（`-charset UTF-8`），使用内置 Smetana 布局（每个源文件首行含 `!pragma layout smetana`），无需安装 Graphviz `dot`。
- 示例命令（在可写临时目录存在的前提下）：

```powershell
java -Dfile.encoding=UTF-8 -Djava.io.tmpdir=<writable-temp> -jar plantuml-1.2024.7.jar -charset UTF-8 -tpng -o <output-dir> .\*.puml
```

- `.puml` 为源文件（权威）；`.png` 为 2026-12-20 实际渲染的预览，用于在本目录内直接查看。若修改 `.puml`，请按上述命令重新生成对应 `.png` 并同步 03/04 的图号引用。
- 中文标签与字体：渲染环境默认中文字体可用（Microsoft YaHei 等）；若在 Linux/macOS 渲染出现中文方框，请安装中文字体或配置 `skinparam defaultFontName`。
- 图号与正文引用关系见 `docs/03_概要设计说明书.md` 附录 A；详细设计图见 `../detail/`。
