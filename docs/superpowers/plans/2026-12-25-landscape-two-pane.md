# PixFold 横屏与平板左右双栏自适应架构 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 为 PixFold 全部活跃工作台界面（6 组核心页 + `BatchPackScreen` + `ShareLandingScreen`）落地统一的「左控右内容」双栏自适应布局，使手机横屏（`~794×361dp`）、折叠屏与平板（`≥600dp`）右栏释放近 100% 纵高给内容，同时保持竖屏 `< 600.dp` 零改动零回归。

**Architecture:** 新增共享容器 `PixFoldTwoPaneScaffold` 与度量纯函数 `computePixFoldLayoutMetrics`，以消费 `contentInsets` 后的 `availableWidth >= 600.dp` 为双栏断点、以 `availableHeight < 480.dp` 为矮横屏阈值。各页面按三个增量切片（L1 基础设施 + 首页处理台 / L2 图集工作台 + 批量重命名 / L3 活动中心 + 书架批处理 + 设置/许可/分享 + 快照）接入双栏，所有内嵌子页面统一传 `contentInsets = WindowInsets(0)` 并按 `rightPaneWidth` 算网格列数。

**Tech Stack:** Kotlin 2.4.20 · Jetpack Compose (BOM `2026.09.00`) · Material 3 Expressive `1.5.0-rc01` · Navigation 3 `1.2.1` · AboutLibraries `15.2.0` · Robolectric `4.17` (`GraphicsMode.NATIVE`) · Roborazzi `1.79.0`

**Spec:** [`docs/superpowers/specs/2026-12-25-landscape-two-pane-design.md`](../specs/2026-12-25-landscape-two-pane-design.md)

## Global Constraints

- 双栏断点：`availableWidth >= 600.dp`（以消费 `contentInsets` 后的内容区为准）；竖屏 `< 600.dp` 维持既有单栏路径、节点层级、`testTag` 与黄金图零回归。
- 矮屏阈值：`availableHeight < 480.dp` → `isCompactHeight = true`；左栏宽度 `(availableWidth * 0.34f).coerceIn(248.dp, 340.dp)`；分隔线 `1.dp`；右栏宽度 `(availableWidth - leftPaneWidth - 1.dp).coerceAtLeast(320.dp)`。
- **不引入新依赖**（禁用 `material3-adaptive`）；不改 `Nav3` 为三栏 Master-Detail；不改旧 `OrganizeRoute` / `LibraryRoute`；不改 `:domain` 算法与文件操作语义；全屏 `ImagePreview` 保持覆盖全屏不进双栏。
- 左右栏全主题底色统一 `MaterialTheme.colorScheme.surface`，中间 `1.dp outlineVariant` 竖分隔线；禁止用 `surfaceContainerLow` 作左栏底色，杜绝与左栏既有卡片融色及双描边。
- 外层 `PixFoldTwoPaneScaffold` 单次消费 `contentInsets`，内嵌页面一律传 `WindowInsets(0)`。
- `isCompactHeight && WindowInsets.ime.getBottom(density) > 0` 时自动解固/隐藏 `leftFooter`，确保软键盘弹起后输入框区不被 `header + leftFooter` 压扁。
- 所有新增 `Saver` 仅用基础类型 / `enum.ordinal`（R8 安全，不依赖 Java `Serializable`）；触控目标均 `≥48dp`；纯图标按钮保留 `contentDescription`。
- 执行顺序遵循 `AGENTS.md` §7.4：**改码先 `live_preview.py render landscape` 出图目视 → 取得当次授权真机复核 → 补测/变异/重录黄金图/五道闸门**。

## Review Focus

1. **矮横屏（`794×361dp`）软键盘弹起（`adjustResize`）压扁 `leftBody`**：`BatchMetaEditPanel` 左栏输入框在 `ime` 弹起时须可见且不被固定 `leftFooter` 吞光高度 → Task 1（`PixFoldTwoPaneTest`）& Task 5（`ShelfBatchTwoPaneTest`）。
2. **双栏列数优先级误伤用户配置**：`SortAndPreviewPage` 必须保持 `columnOverride ?: settingColumns ?: adaptiveColumnCount(rightPaneWidth)`，且归档页在双栏下不能被硬编码 `portraitDefaultColumns = 4` 锁死 → Task 3（`WorkbenchPagesTwoPaneTest`）。
3. **旋转取消在途 CBZ 写盘任务**：`BatchCbzUpdatePanel` 在旋转重建 Activity 时不能取消正在进行的批次更新 → Task 5（`ShelfBatchTwoPaneTest`）。
4. **旋转状态丢失与活动筛选失效**：工作台 Tab、书架多选、活动筛选/选中项、设置分组须经 `rememberSaveable` 保活；活动筛选变化使旧 `selectedRecordId` 不在列表内时须自动回退首条 → Task 2 / Task 4 / Task 6。
5. **竖屏 `< 600.dp` 意外回归与黄金图漂移**：所有改动在 `361×794dp` 下必须保持既有节点树与竖屏 Roborazzi 快照逐像素一致 → Task 7（五道闸门 + `verifyRoborazziDebug`）。

---

### Task 1 (L1-a): 共享双栏脚手架与度量纯函数 (`PixFoldTwoPane.kt`)

**Files:**
- Create: `android/app/src/main/kotlin/com/cyanix/pixfold/ui/components/PixFoldTwoPane.kt`
- Test: `android/app/src/test/kotlin/com/cyanix/pixfold/ui/components/PixFoldTwoPaneTest.kt`

**Interfaces:**
- Consumes: `WindowInsets`, `LocalDensity`, `MaterialTheme`, `androidx.compose.ui.unit.Dp`
- Produces:
  - `@Immutable data class PixFoldLayoutMetrics(val isTwoPane: Boolean, val isCompactHeight: Boolean, val leftPaneWidth: Dp, val rightPaneWidth: Dp)`
  - `val TWO_PANE_MIN_WIDTH = 600.dp`、`val COMPACT_HEIGHT_THRESHOLD = 480.dp`、`val TWO_PANE_DIVIDER_WIDTH = 1.dp`
  - `fun computePixFoldLayoutMetrics(availableWidth: Dp, availableHeight: Dp): PixFoldLayoutMetrics`
  - `fun twoPaneRightWidthOf(totalWidth: Dp): Dp`（供 `SettingsScreen` 横屏自适应列数预览与测试共用）
  - `fun adaptiveShelfColumnCount(rightPaneWidth: Dp, cardMinWidth: Dp = 118.dp): Int`（返回 `((rightPaneWidth - 32.dp) / cardMinWidth).toInt().coerceIn(3, 7)`）
  - `@Composable fun PixFoldTwoPaneScaffold(modifier: Modifier = Modifier, contentInsets: WindowInsets = WindowInsets.safeDrawing, header: @Composable ColumnScope.() -> Unit, leftBody: @Composable ColumnScope.() -> Unit, leftFooter: (@Composable ColumnScope.() -> Unit)? = null, rightContent: @Composable BoxScope.(rightPaneWidth: Dp, metrics: PixFoldLayoutMetrics) -> Unit)`
  - `@Composable fun PixFoldPaneNavItem(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, iconRes: Int? = null, testTag: String? = null)`（`minHeight = 48.dp`，`Role.Tab`，选中态 `secondaryContainer` / `onSecondaryContainer`）
  - `const val TAG_TWO_PANE_LEFT = "two-pane-left"`、`TAG_TWO_PANE_LEFT_FOOTER = "two-pane-left-footer"`、`TAG_TWO_PANE_RIGHT = "two-pane-right"`

- [ ] **Step 1: 编写失败单测 `PixFoldTwoPaneTest.kt`**
  - 断言 `361×794dp` → `isTwoPane = false`；
  - 断言 `742×320dp`（PJX110 横屏扣安全区）→ `isTwoPane = true, isCompactHeight = true, leftPaneWidth == 252.dp`（容差 `1.dp`）, `rightPaneWidth == 489.dp`；
  - 断言 `1024×640dp` 平板 → `isTwoPane = true, isCompactHeight = false, leftPaneWidth == 340.dp, rightPaneWidth == 683.dp`；
  - 断言 `adaptiveShelfColumnCount(489.dp) == 3`（或按 `118.dp` 算出 `3`）、`adaptiveShelfColumnCount(683.dp) == 5`、`adaptiveShelfColumnCount(1200.dp) == 7`、`adaptiveShelfColumnCount(200.dp) == 3`；
  - 断言 `PixFoldTwoPaneScaffold` 在 `794×361dp` 下传入非零 `WindowInsets.ime` 模拟时，`TAG_TWO_PANE_LEFT_FOOTER` 不再固定占底（已解固随滚或隐藏）。
- [ ] **Step 2: 运行单测确认失败（编译未定义）**
  - Run: `.\gradlew.bat :app:testDebugUnitTest --tests "com.cyanix.pixfold.ui.components.PixFoldTwoPaneTest"`（在 `android/` 下，带 JDK 21）
- [ ] **Step 3: 实现 `PixFoldTwoPane.kt`**
  - 外层消费 `contentInsets` 一次（排除 `ime` 对非矮屏外层的重复影响或交由 `leftBody`）；左栏底色严格用 `MaterialTheme.colorScheme.surface`，中间 `VerticalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)`，右栏 `MaterialTheme.colorScheme.surface`。
  - `isCompactHeight && WindowInsets.ime.getBottom(density) > 0` 时把 `leftFooter` 移出固定槽、放入可滚动 `leftBody` 底部（保持按钮可达且不压扁输入框）。
- [ ] **Step 4: 重跑 `PixFoldTwoPaneTest` 确认全绿**
  - Expected: `BUILD SUCCESSFUL`，JUnit XML `failures=0, errors=0`。

---

### Task 2 (L1-b): 首页工作区处理台双栏化（切片 L1 完成）

**Files:**
- Modify: `android/app/src/main/kotlin/com/cyanix/pixfold/ui/bench/WorkspaceBenchScreen.kt`
- Modify: `android/app/src/main/kotlin/com/cyanix/pixfold/ui/bench/WorkspaceBenchTriageSection.kt`
- Modify: `android/app/src/main/kotlin/com/cyanix/pixfold/ui/bench/WorkspaceBenchShelfSection.kt`
- Modify: `android/app/src/main/kotlin/com/cyanix/pixfold/ui/bench/WorkspaceBenchStates.kt`
- Test: `android/app/src/test/kotlin/com/cyanix/pixfold/ui/bench/WorkspaceBenchTwoPaneTest.kt`

**Interfaces:**
- Consumes: `PixFoldTwoPaneScaffold`, `PixFoldPaneNavItem`, `adaptiveShelfColumnCount`（Task 1）
- Produces:
  - `selectedShelfIds` 经 `rememberSaveable(benchState.workspaceKey, stateSaver = StringSetSaver)` 跨旋转保活（`ArrayList<String>` 存读，R8 安全）。
  - `ShelfSectionContent` 增加 `columns: Int = SHELF_GRID_COLUMNS` 与 `showContinueLastInList: Boolean = true`（双栏时 `继续上次` 上移左栏，`columns = adaptiveShelfColumnCount(rightPaneWidth)`）。
  - `TriageSectionContent` 抽出 `TriageControlsColumn` 与 `TriageFooterBar`（或双栏分支共用同一 `mergeMode`/`mergeSelection`/`ignoredExpanded`/`kindDialogTarget` 状态），确保双栏与单栏共用单一状态机。
  - 非 `Ready` 或空工作区态（`None`/`Idle`/`Loading`/`Denied`/`Failed`）在宽屏 `availableWidth >= 600.dp` 下主体居中限宽 `maxWidth = 560.dp`。

- [ ] **Step 1: 实现 `WorkspaceBenchScreen` / `Triage` / `Shelf` / `States` 双栏分支**
  - 竖屏 `< 600.dp` 路径保持逐字不变；
  - 双栏 `Ready` 态：左栏 `header` = `PixFold` + 活动/设置（多选态切换为 `× 已选 N 项 | 全选` 紧凑行）；`leftBody` = 工作区条 + `待整理 / 书架` 导航 + 分区控制（待整理：摘要/`按目录|按前缀`/合并操作；书架常态：`继续上次`卡；书架多选：纵向 `FilledTonalButton`/`TextButton` 承载 `批量设置 / 批量打包 / 更新元数据 / 批量重命名 / 退回待整理`，**取消**右栏底部的 `ShelfBatchActionBar`）；`leftFooter` = 待整理 `全部确认`。
  - 保留全部既有 `TAG_BENCH_*` / `TAG_TRIAGE_*` / `TAG_SHELF_*` / `TAG_BATCH_*`。
- [ ] **Step 2: 编写并运行 `WorkspaceBenchTwoPaneTest.kt`**（注：按 `AGENTS.md` §7.4 可在切片出图目视后执行，或先验证逻辑）
  - 断言 `w794dp-h361dp-560dpi` 与 `w1024dp-h640dp-320dpi` 下左栏控制与右栏内容同时可见、多选态右栏无底栏遮挡、书架列数符合 `adaptiveShelfColumnCount(rightPaneWidth)`、`StateRestorationTester` 恢复后 `selectedShelfIds` 与 `BenchSection` 保留。
- [ ] **Step 3: 跑 `WorkspaceBench` 既有竖屏单测确认无回归**
  - Expected: `BUILD SUCCESSFUL`，`0 failures`。

---

### Task 3 (L2-a): `SortAndPreviewPage`、`BookEditPanels` 与工作台「页面」Tab 双栏化

**Files:**
- Modify: `android/app/src/main/kotlin/com/cyanix/pixfold/ui/organize/SortAndPreviewPage.kt`
- Modify: `android/app/src/main/kotlin/com/cyanix/pixfold/ui/bench/BookEditPanels.kt`
- Modify: `android/app/src/main/kotlin/com/cyanix/pixfold/ui/bench/CollectionWorkbenchPagesTab.kt`
- Test: `android/app/src/test/kotlin/com/cyanix/pixfold/ui/bench/WorkbenchPagesTwoPaneTest.kt`

**Interfaces:**
- Consumes: `PixFoldLayoutMetrics`, `adaptiveColumnCount`
- Produces:
  - `SortAndPreviewPage` 增加可选参数：`availableGridWidthDp: Dp? = null`、`renderControlsExternally: Boolean = false` 与内部可复用控制区 `SortAndPreviewControlsSection(...)`（或 `controlsHost` 布局参数 —— 必须**不复制** `columnOverride` / `mode` / 拖拽状态机，优先级严格保持 `columnOverride ?: settingColumns ?: adaptiveColumnCount(availableGridWidthDp ?: orientationWidth)`）。
  - `BookEditPagesPanel` 增加可选参数：`columnsOverride: Int? = null`（竖屏 `null` 维持 `4` 列；双栏传 `adaptiveColumnCount(rightPaneWidth)`）及双栏拆分 `BookEditControlsContent` / `BookEditFooterBar` / `BookEditGridContent`（供 Task 4 工作台左栏直接承载）。
  - `CollectionWorkbenchPagesTab` 在 `isTwoPane == true` 时对归档页传 `portraitDefaultColumns = null`（取消硬编码 `4`），并按 `rightPaneWidth` 计算列数。

- [ ] **Step 1: 改造 `SortAndPreviewPage.kt` 与 `BookEditPanels.kt` 支持右栏宽度与控制区外置**
  - 不改变默认参数行为，确保旧 `OrganizeSteps` 与所有既有 `SortPagePolishTest` 零修改通过。
- [ ] **Step 2: 改造 `CollectionWorkbenchPagesTab.kt`**
  - 双栏下归档只读提示、`改书 / 增删替换页`、`缺 ComicInfo` 横幅、视图/列数/排序规则按钮均接入左栏槽，右栏 100% 纵高给缩略图网格/列表与 `ScrollToTopButton`。
- [ ] **Step 3: 编写并运行 `WorkbenchPagesTwoPaneTest.kt` 与 `SortPagePolishTest`**
  - 覆盖 Review Focus #2：验证 `landscapeDefaultColumns = 2` 在双栏下仍优先于自适应列数；未设时按 `rightPaneWidth` 计算（而非 `794dp` 整屏宽）；归档页在平板 `683dp` 右栏下不为硬编码 `4` 列。

---

### Task 4 (L2-b): 图集工作台（3 Tab）与批量重命名双栏化（切片 L2 完成）

**Files:**
- Modify: `android/app/src/main/kotlin/com/cyanix/pixfold/ui/bench/CollectionWorkbenchScreen.kt`
- Modify: `android/app/src/main/kotlin/com/cyanix/pixfold/ui/bench/CollectionWorkbenchInfoTab.kt`
- Modify: `android/app/src/main/kotlin/com/cyanix/pixfold/ui/bench/CollectionWorkbenchDeliveryTab.kt`
- Modify: `android/app/src/main/kotlin/com/cyanix/pixfold/ui/library/MetadataPage.kt`（增 `showQuickActionBar: Boolean = true`, `maxContentWidth: Dp = Dp.Unspecified`）
- Modify: `android/app/src/main/kotlin/com/cyanix/pixfold/ui/library/PackPreviewPage.kt`（增 `showActionBar: Boolean = true`, `showPreflightAndError: Boolean = true`）
- Modify: `android/app/src/main/kotlin/com/cyanix/pixfold/ui/organize/RenamePlanPage.kt`（增 `showActionBar: Boolean = true`）
- Modify: `android/app/src/main/kotlin/com/cyanix/pixfold/ui/plan/ExecutionReportPage.kt`（增 `showActionBar: Boolean = true`）
- Modify: `android/app/src/main/kotlin/com/cyanix/pixfold/ui/bench/BatchRenameScreen.kt`
- Modify: `android/app/src/main/kotlin/com/cyanix/pixfold/ui/components/BottomUpSheet.kt`（宽屏下内容居中 `widthIn(max = 560.dp)`）
- Test: `android/app/src/test/kotlin/com/cyanix/pixfold/ui/bench/WorkbenchAndRenameTwoPaneTest.kt`

**Interfaces:**
- Consumes: Task 1 `PixFoldTwoPaneScaffold` / `PixFoldPaneNavItem`；Task 3 `SortAndPreviewControlsSection` / `BookEditPagesPanel` 拆分
- Produces: 全 3 个工作台 Tab + S7 改书 + `BatchRenameScreen` 双栏布局（竖屏路径原样保留）

- [ ] **Step 1: 为 `MetadataPage`、`PackPreviewPage`、`RenamePlanPage`、`ExecutionReportPage` 增加向后兼容默认布尔开关**
  - 默认值全部维持现有单栏行为，零影响旧 `OrganizeRoute` / `LibraryRoute`。
- [ ] **Step 2: 改造 `CollectionWorkbenchScreen` + `InfoTab` + `DeliveryTab` 双栏布局**
  - 保留 `SharedTransitionLayout` 包裹 `ImagePreview` 全屏分支，预览态绝不进双栏。
  - `isCompactHeight` 下左栏 `页面 / 信息 / 交付` 使用紧凑单行横向 `BookplateSegmentedSwitch`（省 `96dp`）；非矮屏平板使用 3 行纵向 `PixFoldPaneNavItem`。
  - 交付 Tab 遵循规格选项 A（最小侵入）：左栏放终点切换、核心摘要、`PackPreflightPanel`、`executionError`、分享另存提示与主动作按钮（隐藏右栏自带 `PageActionBar`）；右栏完整滚动 `ComicInfo.xml`、策略开关、`pageList` / `RenamePlanPage` / `ExecutionReportPage`。
  - `ShareSourceBanner` 置于左栏 `leftBody` 顶部。
- [ ] **Step 3: 改造 `BatchRenameScreen` 双栏布局与 `BottomUpSheet` 宽屏 `widthIn(max = 560.dp)`**
  - 左栏整合返回/标题/模板/重置 + 3 行分段规则框 + 统计/筛选 + 底部固定主动作（`预览变更` / `返回编辑 + 确认执行` / `撤销 + 完成`）；右栏完整滚动 `ProposalTable` / `RenamePlanPage` / `ExecutionReportPage`。
- [ ] **Step 4: 编写并运行 `WorkbenchAndRenameTwoPaneTest.kt` 及既有 `S3DualEndpointsTest` / `S5BatchRenameTest`**
  - 验证矮横屏 `794×361dp` 下横向 Tab 生效、平板 `1024×640dp` 下纵向 Tab 生效、`previewIndex` 与 `activeTab` 旋转保活、`ImagePreview` 仍占满全屏、`BatchRenameScreen` 主按钮在左栏底部可达且右栏无重复底栏。

---

### Task 5 (L3-a): `BatchCbzUpdateSessionController` 会话提升与书架批处理/`BatchPackScreen` 双栏化

**Files:**
- Modify: `android/app/src/main/kotlin/com/cyanix/pixfold/PixFoldSession.kt`
- Modify: `android/app/src/main/kotlin/com/cyanix/pixfold/PixFoldApp.kt`
- Modify: `android/app/src/main/kotlin/com/cyanix/pixfold/ui/bench/ShelfBatchPanels.kt`
- Test: `android/app/src/test/kotlin/com/cyanix/pixfold/ui/bench/ShelfBatchTwoPaneTest.kt`

**Interfaces:**
- Consumes: Task 1 `PixFoldTwoPaneScaffold`；Task 4 `PackPreviewPage(showActionBar = false, showPreflightAndError = false)` / `ExecutionReportPage(showActionBar = false)`
- Produces:
  - `class BatchCbzUpdateSessionController(private val scope: CoroutineScope)`（挂在 `PixFoldSession` 上，承载 `running`、`cancelling`、`currentIndex`、`currentTotal`、`currentName`、`outcomes`、`finishedOnce`、`start(...)`、`cancel()`、`reset()`；`isClosed` / `onCleared()` 时取消）
  - `BatchCbzUpdatePanel` 接受可选 `sessionController: BatchCbzUpdateSessionController? = null`（默认 `null` 时回退本地 `rememberCoroutineScope()` 兼容既有单测）

- [ ] **Step 1: 在 `PixFoldSession.kt` 实现 `BatchCbzUpdateSessionController` 并在 `PixFoldApp.kt` 透传**
  - 保证 `BatchCbzUpdatePanel` 执行期间旋转重建 Activity 时协程继续运行、进度/结果状态不丢。
- [ ] **Step 2: 改造 `ShelfBatchPanels.kt` 三处双栏布局**
  - `BatchMetaEditPanel`：双栏同屏联动（左栏表单 + `leftFooter` `取消 / 确认应用`，矮屏弹键盘时自动解固 `leftFooter`；右栏实时展示 `revisionSheet` 变更明细与冲突统计）。
  - `BatchCbzUpdatePanel`：左栏警告/范围/进度/操作，右栏差异列表或报告。
  - `BatchPackScreen`：左栏返回/标题/卷切换摘要/`PackPreflightPanel`/`executionError`/固定 `确认打包`，右栏 `PackPreviewPage(showActionBar = false, showPreflightAndError = false)` 滚动 `VolumeChipRow` + `ComicInfo.xml` + 策略 + `pageList`（报告态用 `ExecutionReportPage(showActionBar = false)`）。
- [ ] **Step 3: 编写并运行 `ShelfBatchTwoPaneTest.kt`**
  - 覆盖 Review Focus #1（`BatchMetaEditPanel` 在 `794×361dp` + IME 弹起时输入框仍可见）、Review Focus #3（模拟重建 UI 后 `BatchCbzUpdateSessionController` 在途更新任务继续推进并产出最终结果）、以及 `BatchPackScreen` 双栏无重复底栏。

---

### Task 6 (L3-b): 活动中心、设置、开源许可与多本分享落地页双栏化（切片 L3 完成）

**Files:**
- Modify: `android/app/src/main/kotlin/com/cyanix/pixfold/ui/bench/ActivityCenterScreen.kt`
- Modify: `android/app/src/main/kotlin/com/cyanix/pixfold/ui/settings/SettingsScreen.kt`
- Modify: `android/app/src/main/kotlin/com/cyanix/pixfold/ui/settings/LicensesScreen.kt`
- Modify: `android/app/src/main/kotlin/com/cyanix/pixfold/ui/bench/ShareImportScreen.kt`
- Modify: `android/app/src/test/kotlin/com/cyanix/pixfold/ui/settings/SettingsScreenTest.kt`（同步 L346 横屏自适应预览断言）
- Test: `android/app/src/test/kotlin/com/cyanix/pixfold/ui/bench/ActivitySettingsShareTwoPaneTest.kt`

**Interfaces:**
- Consumes: Task 1 `PixFoldTwoPaneScaffold`, `PixFoldPaneNavItem`, `twoPaneRightWidthOf`
- Produces: `SettingsCategory` enum + R8 安全 `Int` ordinal `Saver`；`ActivityFilter` R8 安全 `Int` ordinal `Saver`

- [ ] **Step 1: 改造 `ActivityCenterScreen.kt`**
  - `filter` 与 `selectedRecordId` 迁至 `rememberSaveable`；
  - 双栏下左栏 `← 活动` + 三档筛选 + 按日分组列表（选中项 `secondaryContainer`）；筛选后若 `selectedRecordId` 为空或不在当前结果集内，自动回退选中首条；右栏内嵌 `ExecutionReportPage` + 已撤销/仅重试失败项卡（空态展示引导卡）。
- [ ] **Step 2: 改造 `SettingsScreen.kt`**
  - 竖屏 `< 600.dp` 保留单页全量滚动不变；
  - 双栏下左栏固定 `← 设置` + 5 组分类导航（`外观 / 语言 / 行为 / 存储 / 关于`，`rememberSaveable`），右栏全高独立滚动当前分类（限宽 `maxWidth = 640.dp`）；
  - `DefaultColumnsRow` 在 `!portrait` 且横屏宽 `>= 600.dp` 时按 `twoPaneRightWidthOf(orientationWidth(config, portrait = false))` 计算自适应预览列数，并同步更新 `SettingsScreenTest.kt` L346 断言。
- [ ] **Step 3: 改造 `LicensesScreen.kt` 与 `ShareLandingScreen`（`ShareImportScreen.kt`）**
  - `LicensesScreen`：左栏固定 `← 开源许可` + `本项目` / `许可更正` / `Material Symbols` / `第三方组件 N 项`，右栏保持单列 `LibrariesContainer` 限宽 `maxWidth = 680.dp`。
  - `ShareLandingScreen`：左栏放返回、来源说明、SAF 授权边界说明与主操作；右栏全高展示多本归档列表或不支持提示卡。
- [ ] **Step 4: 编写并运行 `ActivitySettingsShareTwoPaneTest.kt` 与既有 `SettingsScreenTest`**
  - 断言活动中心筛选移除当前选中项时自动切到首条且旋转保活、设置页 5 分类切换与旋转保活、`LicensesScreen` 单列 `LibrariesContainer` 存在、`ShareLandingScreen` 双栏正常呈现。

---

### Task 7: 横屏预览快照、真机复核、变异验证与全量五道闸门（§7.4 闭环）

**Files:**
- Create: `android/app/src/test/kotlin/com/cyanix/pixfold/ui/LandscapeVisualRegressionSnapshotTest.kt`
- Modify: `scripts/live_preview.py`（新增 `landscape` 分组并将新测试类加入 `TEST_CLASSES`）
- Modify: `docs/INDEX.md`（登记设计与计划文档）

- [ ] **Step 1: 新增 `LandscapeVisualRegressionSnapshotTest.kt` 与 `live_preview.py` `landscape` 目标**
  - 覆盖手机横屏（`w794dp-h361dp-560dpi`）与平板（`w1024dp-h640dp-320dpi`），纯黑 & 浅色双主题，包含：首页待整理/书架/多选、工作台 3 Tab + S7 改书、批量重命名、批量设置实时修订单、活动中心、设置页、开源许可、多本分享。
- [ ] **Step 2: 跑 `uv run scripts/live_preview.py render landscape` 出图并逐图目视检查**
  - 确认 `status.json` 中 `"state": "ok"`、`executed > 0`，生成预览 artifact 呈交用户目视确认外观（**§7.4 第 1 步**）。
- [ ] **Step 3: 用户确认外观后，重新申请当次真机授权，用 Release R8 包在 `192.168.8.3:4444` 横屏实测**
  - 验证 PJX110 横屏下工作台 3 Tab、S7 改书、首页/书架/多选、批量重命名、活动中心、设置页与旋转状态保活；收尾清理 `/data/local/tmp/` 并核查 `logcat -b crash -d` 为 `0` 行。
- [ ] **Step 4: 变异验证（同命令备份并字节级还原）**
  - 至少覆盖：左栏底色改回 `surfaceContainerLow` 之外的回归点 / `PixFoldTwoPane` 断点漂移（如 `600→900`）/ `SortAndPreviewPage` 忽略 `landscapeDefaultColumns` / `BatchCbzUpdateSessionController` 退回局部协程 / 活动中心筛选后未回退首条。
- [ ] **Step 5: 重录黄金图 + 跑全量五道闸门（禁 `| tail`）**
  - Run: `.\gradlew.bat :app:recordRoborazziDebug` → 核对竖屏既有 PNG **零漂移**（`git diff --stat android/app/src/test/snapshots/` 仅新增横屏快照）。
  - Run: `"C:\Users\Administrator\scoop\apps\git\current\bin\bash.exe" android/gate.sh --visual --no-build-cache --rerun-tasks`
  - Expected: `gate-last.rc == 0`、`BUILD SUCCESSFUL`、`FROM-CACHE == 0`、编译告警 `0/0`、lint XML `0`、`:app` 与 `:domain` JUnit XML `failures=0, errors=0`。
- [ ] **Step 6: 展示完整改动集与验证读数，按 `AGENTS.md` §7.1 第 6 条提醒用户决定是否提交**（不擅自提交/推送）。
