# S1 实施计划：工作区处理台 + 图集工作台骨架

> **状态**：进行中（2026-12-19 开工，分支 `d4/ui-redesign`，基线 `4836928`）
> **设计权威**：[`docs/superpowers/specs/2026-12-15-d4a-d5-ui-redesign-design.md`](../specs/2026-12-15-d4a-d5-ui-redesign-design.md) §4.1.1 / §4.2 / §4.3 / §5 / §6 S1
> **产品权威**：[`docs/product/HANDBOOK.md`](../../product/HANDBOOK.md)
> **S0 已确认裁决**：书架默认 3 列、未选工作区空态隐藏无效分段并展示最近工作区、默认封面取当前页序/自然序第 1 张。

## 1. 目标

落地生产级 S1 主骨架（**不改动现有排序 / 命名 / ComicInfo / 打包算法**）：

1. **工作区处理台（`WorkspaceBenchScreen`）**：
   - 未选工作区空态（`WorkspaceState.None`）：隐藏无效 `待整理 / 书架` 分段，展示藏书票空态、`选择文件夹` 唯一 Filled 主按钮、真实 `最近工作区` 恢复列表（`已授权` 直达加载、`需重新授权` 触发选目录）及底部分享提示。
   - 懒启动待扫描（`WorkspaceState.Idle`）：遵循 2026-11-15 / 12-05 裁决，不自动全量扫描；顶部工作区条显示目录名，主体展示安静卡片 + 唯一 Filled 主按钮「开始扫描」+ 次按钮「切换工作区」。
   - 扫描中 / 授权失效 / 读取失败 / 空目录（`Loading` / `Denied` / `Failed` / `Ready(empty)`）：完整提示与恢复出口，含 `scanningRemainingDirs`。
   - 已就绪（`Ready(non-empty)`）：`待整理 (N)` / `书架 (M)` 两段切换；首次进入新工作区默认落「待整理」，全部确认后自动切至「书架」。
   - 「待整理」视图：支持目录树 / 封面双视图切换、按目录 / 按文件名前缀分组切换（仅重分未确认项、不动文件系统）、展开/收起、确认、全部确认高置信项、忽略、恢复、更改类型、拆分与合并；嵌套父目录原样显示名称，**绝不猜测作者**。
   - 「书架」视图：**3 列网格**（单 `LazyColumn` 内 `chunked(3)`，避免嵌套滚动）；每张卡为 2:3 封面 + 1 行中段省略标题 + 1 行 `tnum` 元信息 + 最多 1 个静默状态词，长按弹快捷菜单；禁止彩色胶囊堆叠。
2. **图集工作台（`CollectionWorkbenchScreen`）**：
   - 紧凑封面头（≤84dp：返回 + 36×54dp 2:3 封面 + 1 行中段省略名 + 1 行 `tnum` 摘要 + `⋮` 更多菜单）。
   - 三段 `BookplateSegmentedSwitch`：`页面` / `信息` / `交付`。
   - `页面`：内嵌 `SharedTransitionLayout` + `SortAndPreviewPage(collections = listOf(collection), contentInsets = WindowInsets(0), ...)` + `ImagePreview`（大图预览与改名回写 `namingState`）；若集合为 `isPackedCbz`（`images` 为空），展示 S1 安静占位提示「已打包 CBZ 的页面预览将在 S2 接入，可直接切到「信息」或「交付」编辑元数据」。
   - `信息`：终点为 `PackToCbz` 时内嵌 `MetadataPage(showVolumeSelector = false, showBatchSection = false, contentInsets = WindowInsets(0), ...)`；终点为 `OrganizeToFolder` 时展示藏书票安静说明「整理到文件夹不需要填写书本元数据」+ 切换按钮「改用打包成 CBZ」（绝不出现 ComicInfo 字段）。
   - `交付`：顶部 `BookplateSegmentedSwitch`（`整理到文件夹` | `打包成 CBZ`）；前者展示当前工作区原地输出提示并内嵌 `NamingPage` / `RenamePlanPage`（可切换「命名规则」与「改名计划」并执行/撤销，绝不出现 ComicInfo）；后者内嵌 `PackPreviewPage(showVolumeSelector = false, contentInsets = WindowInsets(0), ...)`。
3. **活动中心占位页（`ActivityPlaceholderScreen`）**：右上角入口可往返，预留 S6。

## 2. 不可违背的红线

- **算法不动**：不修改 `domain/sort`、`domain/naming`、`domain/comic`、`domain/pack`、`domain/source` 现有算法。
- **模块边界**：`domain/` 零 `android.*` 导入（`AdapterBoundaryTest`）。
- **零 Emoji**：`app/src/main`（源码与 XML）零 emoji（`EmojiFreeSourceTest`）。
- **文案契约**：`values/strings_bench.xml` 与 `values-zh/strings_bench.xml` 占位符编号/类型/顺序逐位一致（`TranslationCoverageTest`）。
- **形状与主题**：仅用 `MaterialTheme.shapes`，绝不硬编码 `RoundedCornerShape(...)`（`HygieneAndShapeTokensTest`）；纯黑模式用 `pixFoldSurfaceBorder()` / `1.dp outlineVariant` 描边；触控 ≥48dp；纯图标按钮必带 `contentDescription`。
- **顺序红线（`AGENTS.md` §7.4）**：先出图给用户目视确认外观，再请求当次真机授权，最后补强测试与变异验证。

## 3. 过渡导航策略（Spec §3）

- `PixFoldRoutes.kt` 新增 `CollectionWorkbenchRoute(val collectionId: String)` 与 `ActivityRoute`；保留 `OrganizeRoute` / `LibraryRoute` 支撑通知直达与过渡兼容。
- `PixFoldApp(...)` 新增参数 `useLegacyHome: Boolean = false`（默认 `false` = 新版 `WorkspaceBenchScreen`；`MainActivity` 直接使用新版）。
- 既有 11 个依赖旧 2 卡首页（`R.string.home_workflow_a` / `home_workflow_b`）的测试文件中相应 `PixFoldApp(...)` 调用点显式传 `useLegacyHome = true`（附过渡注释），同时新增基于默认 `PixFoldApp()` 的 S1 端到端导航测试 `WorkspaceBenchNavigationTest`。

## 4. 默认封面与现有页去重

- **默认封面**：所有封面默认取图集当前页序/自然序第 1 张 `SourceItem?`；`BookplateCover` 优先通过 `ItemThumb` / `LocalThumbnailSource` 加载真实缩略图，无真实图或 `coverItem == null`（如已打包 CBZ）在 S1 回退到藏书票程序化封面，S2 再补 ZIP/CBZ 封面提取。
- **去重参数**：
  - `MetadataPage` 新增可选默认参数 `showVolumeSelector: Boolean = true`、`showBatchSection: Boolean = true`；
  - `PackPreviewPage` 新增可选默认参数 `showVolumeSelector: Boolean = true`；
  - 默认值均为 `true`，既有调用与测试零变化；在 `CollectionWorkbenchScreen` 嵌入时统一传 `contentInsets = WindowInsets(0)` 避免双倍系统栏留白。

## 5. Swarm 波次与文件所有权

### Wave 1（并行，`workspace: "share"`）

| Worker | 文件所有权 | 交付与验证 |
| --- | --- | --- |
| `domain-bench` | `android/domain/src/main/kotlin/com/cyanix/pixfold/domain/bench/{BenchModels,TriageTreeBuilder,WorkspaceBenchState,CollectionWorkbenchState}.kt` 与对应 3 个单测 | 纯 Kotlin 状态机（TDD 红→绿），`:domain:test` 全绿 |
| `ui-bookplate` | `android/app/src/main/res/drawable/ic_history.xml`、`values/strings_bench.xml`、`values-zh/strings_bench.xml`、`ui/bench/{BookplateTokens,ActivityPlaceholderScreen}.kt`、`test/.../ui/bench/BookplateTokensTest.kt` | 生产级藏书票原语、4 档宽度分级、双语资源、活动占位页；`:app:lintDebug` + `BookplateTokensTest` + `EmojiFreeSourceTest` 全绿 |
| `monitor` | 只读（`inherit`） | 仅在 Swarm 卡住时发声 |

### Wave 2（Wave 1 合入 `d4/ui-redesign` 后启动）

| Worker | 文件所有权 | 交付与验证 |
| --- | --- | --- |
| `ui-screens` | `ui/bench/{WorkspaceBenchScreen,CollectionWorkbenchScreen}.kt`、`MetadataPage.kt`、`PackPreviewPage.kt`、`PixFoldRoutes.kt`、`PixFoldSession.kt`、`PixFoldApp.kt`、`compose_stability.conf`、11 个过渡测试调用点、`WorkspaceBenchNavigationTest.kt` | 完整页面集成、导航接线与端到端单测；`:app:lintDebug` 与相关单测全绿 |
| `verifier` | `S1WorkspaceBenchRenderTest.kt`（只读核查其他文件，`inherit`） | 渲染 12 张 S1 PNG（6 屏 × 纯黑深色/浅色）并逐张目视自检 + 完整四道闸门（`:app:lintDebug :domain:test :app:testDebugUnitTest :app:assembleDebug`） |

## 6. S1 渲染预览清单（`S1WorkspaceBenchRenderTest`）

受 `@Before Assume.assumeTrue(!System.getProperty(LivePreviewConfig.PROP_OUT_DIR).isNullOrBlank())` 门控：

1. 未选工作区空态（纯黑深色 / 浅色）
2. 待整理目录树（纯黑深色 / 浅色）
3. 3 列书架（纯黑深色 / 浅色）
4. 工作台 · 页面（纯黑深色 / 浅色）
5. 工作台 · 信息（纯黑深色 / 浅色）
6. 工作台 · 交付（纯黑深色 / 浅色）

## 7. 状态机核心接口（供 Wave 1 / Wave 2 对齐）

- 枚举与值类：`BenchSection(Triage, Shelf)`、`TriageViewMode(Tree, Cover)`、`TriageGroupingMode(ByDirectory, ByFilenamePrefix)`、`CandidateKind(Series, LooseImages, PackedCbz, Pending)`、`CandidateDisposition(Unconfirmed, Confirmed, Ignored)`、`CollectionSourceKind(Folder, Cbz)`、`ShelfStatusKind`（sealed：`Ready`、`PendingIssues(count)`、`MissingVolumeNumber`、`PackedCbz`）、`TriageCandidate`、`TriageTreeNode`（`FolderHeader` / `CandidateRow`）、`BenchSummary`、`ShelfCollectionCard`、`ShelfSeriesGroup`、`WorkspaceBenchState`。
- 纯状态函数：`buildInitialBenchState`、`reconcileBenchState`、`switchSection`、`switchTriageViewMode`、`switchGroupingMode`、`toggleFolderExpanded`、`confirmCandidate`、`confirmAllHighConfidence`、`ignoreCandidate`、`restoreCandidate`、`changeCandidateKind`、`splitCandidate`、`mergeCandidates`、`markRecentCollection`、`buildShelfGroups`。
- 工作台类型：`WorkbenchTab(Pages, Info, Delivery)`、`DeliveryEndpoint(OrganizeToFolder, PackToCbz)`、`defaultDeliveryEndpointFor(collection)`。
