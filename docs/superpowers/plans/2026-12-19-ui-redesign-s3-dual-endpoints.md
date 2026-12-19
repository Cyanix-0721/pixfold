# S3 实施计划：两种终点彻底拆分（整理到文件夹 ↔ 打包成 CBZ）

> **状态**：待视觉确认（2026-12-19，分支 `d4/ui-redesign`，基线 `d5d6c6b`；离线实现、8 图渲染与全量四道闸门已绿，待用户目视确认/微调与后续真机核对）
> **设计权威**：[`docs/superpowers/specs/2026-12-15-d4a-d5-ui-redesign-design.md`](../specs/2026-12-15-d4a-d5-ui-redesign-design.md) §4.3 / §4.5 / §6 S3
> **产品权威**：[`docs/product/HANDBOOK.md`](../../product/HANDBOOK.md)
> **前置状态**：S0 静态稿确认、S1（`79cb7e5`）与 S2（`d5d6c6b`）均已离线收口提交（待用户后续真机核对）。

## 1. 目标

在图集工作台（`CollectionWorkbenchScreen`）中彻底拆开两种交付终点（**不改动 `domain/{sort,naming,pack,comic}` 算法**）：

1. **`整理到文件夹`（原地整理当前工作区，绝不泄露 ComicInfo）**：
   - 顶栏摘要只显示页数 + 原地整理 / 改名冲突数（**绝不**显示 CBZ 的 `pendingIssues` 或 `volumeMark`）。
   - `信息` 分段维持零 ComicInfo 安静说明 + 切往 `打包成 CBZ` 入口。
   - `交付` 分段：
     - 归档集合（`collection.isArchive`）不支持原地散图改名，展示安静拦截说明 + 切换 `打包成 CBZ` 主按钮。
     - 普通目录展示实时摘要 `FolderDeliverySummary`（目标工作区名、将改名 N 项、冲突/跳过 M 项、未变动项），保留 `TAG_WORKBENCH_FOLDER_RULES` / `TAG_WORKBENCH_FOLDER_PLAN` 兼容，支持「生成预览 / 修改规则」切换。
     - 执行终态（`renameReport != null`）：顶部展示结果横幅（`已整理 N 张 → 当前工作区 <rootPath>`、图集不封存说明、「在文件管理器中打开」与失败轻提示、「回页面继续调整」直跳 `Pages` 分段且不封存），下方复用 `ExecutionReportPage`。
2. **`打包成 CBZ`（分组元数据 + 交付摘要）**：
   - `信息` 分段内嵌 `MetadataPage(..., groupedLayout = true)`（既有工作流 B 默认 `false` 零变化）：
     - 顶部轻量动作条：待确认摘要 +「全部接受建议」+「按目录结构获取」。
     - 7 个字段按 3 组安静分组：`身份`（`Title` / `Series` / `Writer`）｜`编号`（`Number` / `LanguageISO`）｜`输出`（`CBZ 文件名` / `输出目录`）。
     - 底部默认折叠 `扩展字段` 行（统一 `ic_chevron_right` + `.rotate(90f)`，诚实说明当前写入范围，不造假输入框）。
   - `交付` 分段在 `PackPreviewPage` 上方渲染 `CbzDeliverySummary`（目标文件路径、页数、`ComicInfo` 变更字段数或默认建议、冲突一句提示、待确认计数 +「去信息页」直跳 `Info`）。
3. **SAF 文件管理器打开器（`SafFolderOpener.kt`）**：
   - 提供 `buildOpenFolderIntents(treeUri: Uri): List<Intent>` 与 `openWorkspaceInFileManager(context: Context, treeUri: Uri): Boolean`，无应用处理或非法 URI 安全返回 `false` 绝不崩溃。

## 2. 不可违背的红线

- **算法不动**：严禁修改 `domain/sort`、`domain/naming`、`domain/pack`、`domain/comic`。
- **模块边界**：`domain/` 零 `android.*` 导入（`AdapterBoundaryTest`）。
- **零 Emoji**：`app/src/main` 零 emoji（`EmojiFreeSourceTest`）。
- **文案契约**：`values/` 与 `values-zh/` 占位符编号/类型/顺序逐位一致（`TranslationCoverageTest`）。
- **形状与主题**：仅用 `MaterialTheme.shapes`（`HygieneAndShapeTokensTest`）；纯黑 `1.dp` 描边；触控 ≥48dp；一屏最多一个 Filled 主按钮。
- **稳定性配置**：`compose_stability.conf` 仅列不可变值类（`MetadataFieldGroup`、`FolderDeliverySummary`、`CbzDeliverySummary`）。
- **真机与提交**：不连真机、不 `git push`；每次 commit/merge 后立即跑 `betterleaks git . --redact --revision=... --include=merges --include=commit-messages`。

## 3. Swarm 波次与文件所有权

### Wave 1（并行，`workspace: "share"`）

| Worker | 文件所有权 | 交付与验证 |
| --- | --- | --- |
| `s3-domain` | `domain/bench/CollectionWorkbenchState.kt`、`domain/bench/CollectionWorkbenchStateTest.kt` | 纯 Kotlin 分组常量、全部接受建议、文件夹/CBZ 交付摘要纯函数（TDD）；`:domain:test` 全绿（含 `AdapterBoundaryTest`） |
| `s3-platform` | 新建 `data/saf/SafFolderOpener.kt` & `SafFolderOpenerTest.kt`；修改 `values/strings_bench.xml` & `values-zh/strings_bench.xml` | SAF 打开文件夹 Intent 构造与安全回退 + 26 个 S3 双语文案键；定向 `:app:lintDebug` + 单测全绿 |
| `s3-monitor` | 只读（`inherit`） | 仅在 Swarm 停滞时发声 |

### Wave 2（Wave 1 合入 `d4/ui-redesign` 后启动）

| Worker | 文件所有权 | 交付与验证 |
| --- | --- | --- |
| `s3-ui` | `ui/library/MetadataPage.kt`、`ui/bench/CollectionWorkbenchScreen.kt`、`PixFoldApp.kt`、`values/strings_bench.xml`、`compose_stability.conf`、新建 `ui/bench/S3DualEndpointsTest.kt` | 分组信息页、双终点彻底拆分、文件夹终态与文件管理器接线、稳定性配置与端到端单测；定向 lint + 相关单测全绿 |
| `s3-verifier` | 新建 `ui/bench/S3DualEndpointsRenderTest.kt`（其他文件只读，`inherit`） | 渲染 8 张 S3 PNG（4 屏 × `pure_black`/`light`）并目视自检 + 全量四道闸门（`:app:lintDebug :domain:test :app:testDebugUnitTest :app:assembleDebug`）+ 确认 `domain/{sort,naming,pack}` 零改动 |

## 4. S3 渲染预览清单（`S3DualEndpointsRenderTest`）

受 `@Before Assume.assumeTrue(!System.getProperty(LivePreviewConfig.PROP_OUT_DIR).isNullOrBlank())` 门控：

1. `s3_workbench_info_grouped`（纯黑深色 / 浅色）：`打包成 CBZ` 信息页三分组 + 全部接受建议 + 折叠扩展字段
2. `s3_workbench_delivery_folder`（纯黑深色 / 浅色）：`整理到文件夹` 交付摘要 + 实时改名统计 + 命名规则（零 ComicInfo）
3. `s3_workbench_delivery_folder_done`（纯黑深色 / 浅色）：`整理到文件夹` 终态（`已整理 N 张 → 当前工作区` + 在文件管理器中打开 + 回页面继续调整 + 报告）
4. `s3_workbench_delivery_cbz`（纯黑深色 / 浅色）：`打包成 CBZ` 交付摘要 + 元数据变更计数 + 冲突提示 + 打包预览

## 5. 目视检查待确认项（2026-12-19）

1. `s3_workbench_delivery_cbz`：`CbzDeliverySummary` 与下方 `PackPreviewPage` 头卡重复展示了输出路径、冲突提示与 `待确认：卷号缺失`，后续可收拢嵌态头部。
2. `s3_workbench_delivery_folder`：摘要右上 `生成预览` 与下方 `命名规则 | 改名计划`、底栏 `下一步：执行计划` 同指改名计划视图，后续可收束为单一入口。
