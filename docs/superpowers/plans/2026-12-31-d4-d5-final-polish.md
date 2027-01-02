# D4a / D5 发版前收口三切片实施计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 按顺序落地发版前最后三个独立切片：书架「放大镜」折叠检索与多维整理筛选（Slice 1）、`设置 → 存储` 配置/命名模板/常用标签库 JSON 备份恢复与统一「恢复默认设置」（Slice 2）、以及剩余 2 项边缘 UI 抽检与权威文档收口（Slice 3）。

**Architecture:** 遵循 `:domain` 纯 Kotlin 规则核心与 `:app` Jetpack Compose / SAF 平台层严格分离的既有架构。Slice 1 将筛选模型与投影下沉到 `:domain` 的 `ShelfFilter.kt`，UI 以内联 `QuietSection` 挂在 `ShelfSectionContent` 顶部并复用现有 `onProbeVolumes` 做首次展开按需探测；Slice 2 将合并/覆盖/重置纯逻辑下沉到 `:domain` 的 `ConfigBackup.kt`，在 `:app/data/` 新增 `ConfigBackupCodec.kt` 负责 JSON Wire DTO（配齐 `proguard-rules.pro` 显式 keep 规则）与 2 MiB 硬上限 SAF 读写，并将 `TAG_SETTINGS_RESET` 从 `aboutSection` 统一迁入 `storageSection`；Slice 3 补齐 `WorkspaceState.None` 与 `1.3×` + IME `ComicInfo.xml` 离线回归测试与预览后，经授权真机复核并统一同步 `HANDBOOK.md` 等权威文档。

**Tech Stack:** Kotlin 2.x · Jetpack Compose · Material 3 Expressive (`1.5.0-rc01`) · `kotlinx.serialization.json`（仅 `:app`）· Android SAF (`CreateDocument` / `OpenDocument`) · JUnit5 (`:domain`) · Robolectric + Compose UI Test + Roborazzi (`:app`) · R8 / ProGuard · `betterleaks`

**Spec:** [`docs/superpowers/specs/2026-12-31-d4-d5-final-polish-design.md`](../specs/2026-12-31-d4-d5-final-polish-design.md)

## Global Constraints

- `:domain` 零 Android 依赖、零第三方依赖（不得在 `:domain` 引入 `kotlinx-serialization`；由 `AdapterBoundaryTest` 常驻守卫）。
- `:app` 新增的所有 `@Serializable` DTO 类必须在 `android/app/proguard-rules.pro` 显式登记三段式 keep 规则（`class`、`$Companion.serializer(...)`、`$$serializer`），并在 Release 构建 `mapping.txt` 中核实。
- `SettingsScreen.kt` 严禁出现 `RoundedCornerShape(` 或其 import（由 `M3eHomeWorkspaceSettingsTest` 源码扫描守卫约束），统一使用 `ListItemDefaults.segmentedShapes`、`CircleShape`、`ButtonDefaults.shapes()` 与 `MaterialTheme.shapes`。
- 书架筛选胶囊行必须使用自动换行 `FlowRow`，严禁使用 `Row + horizontalScroll`（对齐 `ChipRowWrappingTest`）。
- 所有可见可点控件触控目标 `>= 48dp`，纯图标按钮必配 `contentDescription`；`SettingsScreen` 全页保持唯一 `TAG_SETTINGS_RESET`、`TAG_SETTINGS_RESET_DIALOG`、`TAG_SETTINGS_RESET_CONFIRM`。
- 严禁在 Android Compose 输入框打字中途对 `,`/`，` 同步清空或改写缓冲区（规避 `ComposeInputMethodManager.restartInput()` 吞字）。
- 每一个含 UI 变动的切片严格执行 `AGENTS.md §7.4` 顺序：UI 改动 → `uv run scripts/live_preview.py render <target>` 双主题出图给用户确认 → 单独申请当次真机授权（仅限 `PJX110`，严禁碰模拟器，严禁向 `/sdcard/test` 写入假数据）→ 红→绿测试 + 变异验证 + 五道闸门（`cd android && ./gate.sh --visual --rerun-tasks`，以 `android/build/gate-last.rc == 0` 且日志 `BUILD SUCCESSFUL` 为准）→ 提交后执行 `betterleaks git . --redact --revision="dev..HEAD" --include=merges --include=commit-messages`。
- 三个切片逐一独立执行：每个切片从 `dev` 切出专属 `d4/...` 分支，完成后合回 `dev` 并删除分支，再开下一个切片。

## Review Focus

1. **已打包 `.cbz` 探测后仍缺字段（如作者/卷号为空）在 `有待确认项` 筛选中漏网**：`WorkspaceBenchState.shelfStatusOf` 对 `.cbz` 优先返回 `ShelfStatusKind.PackedCbz`；`filterShelfGroups` 必须额外检查 `volume != null && volume.pendingIssues.isNotEmpty()`（钉死于 **Slice 1 Task 1** `ShelfFilterTest`）。
2. **切换筛选条件后隐藏项残留在 `selectedShelfIds`，导致批处理误改屏幕外图集**：`WorkspaceBenchScreen` 的 `全选` 与 `LaunchedEffect` 必须以 `filteredShelfGroups` / `visibleShelfIds` 为界并调用 `reconcileShelfSelection`（钉死于 **Slice 1 Task 3** `ShelfSearchFilterUiTest`）。
3. **用户通过 `*/*` 系统选择器误选大体积 `.cbz`（如 4.73 GiB）导致导入配置 OOM**：`ConfigBackupCodec` 读流前检查 `OpenableColumns.SIZE` 并在字节流层硬截断 `MAX_BACKUP_BYTES = 2 * 1024 * 1024` 返回 `BackupDecodeError.TooLarge`（钉死于 **Slice 2 Task 5** `ConfigBackupCodecTest`）。
4. **损坏 JSON / 更高 `schemaVersion` / 非法枚举值或损坏模板破坏现有存储**：解析失败绝不崩溃且零写入；合法文件内单个未知字段/枚举回退默认值、`rootDirName` 强制置空、`MergeKeep` 下收藏态取 OR（钉死于 **Slice 2 Task 4 & Task 5**）。
5. **将 `恢复默认设置` 迁入 `设置 → 存储` 时出现重复 `TAG_SETTINGS_RESET` 或默认误清模板/标签库**：`aboutSection` 移除旧按钮，全页唯一 `TAG_SETTINGS_RESET`；弹窗两项复选框默认不勾选，确认后默认仅重置 `PixFoldSettings()`，兼容既有 `SettingsScreenTest` 与 `NativeCoreScreensLayoutA11yTest`（钉死于 **Slice 2 Task 6 & Task 7**）。

---

## Slice 1：书架「放大镜」折叠检索与整理筛选（分支 `d4/shelf-search-and-filter`）

### Task 1: 纯领域筛选模型与投影（`:domain`）

**Files:**
- Create: `android/domain/src/main/kotlin/com/cyanix/pixfold/domain/bench/ShelfFilter.kt`
- Test: `android/domain/src/test/kotlin/com/cyanix/pixfold/domain/bench/ShelfFilterTest.kt`

**Interfaces:**
- Consumes: `ShelfSeriesGroup`, `ShelfCollectionCard`, `CollectionSourceKind`, `ShelfStatusKind`（`BenchModels.kt`）；`ImageCollection`；`ComicVolume`（`tags`, `pendingIssues`, `title`, `series`, `writer`, `cbzFileName`）；`TagLibraryState`（`TagLibrary.kt`）
- Produces:
  - `enum class ShelfSourceStatusFilter { All, FoldersOnly, CbzOnly, NeedsConfirmation, Untagged }`
  - `data class ShelfFilterState(val query: String = "", val statusFilter: ShelfSourceStatusFilter = ShelfSourceStatusFilter.All, val selectedGroupKey: String? = null, val requiredTags: Set<String> = emptySet())`（含 `val isActive: Boolean`）
  - `fun reconcileShelfFilter(filter: ShelfFilterState, unfilteredGroups: List<ShelfSeriesGroup>): ShelfFilterState`
  - `fun availableShelfFilterTags(unfilteredGroups: List<ShelfSeriesGroup>, volumeByCollectionId: Map<String, ComicVolume>, tagLibraryState: TagLibraryState): List<String>`
  - `fun filterShelfGroups(unfilteredGroups: List<ShelfSeriesGroup>, filter: ShelfFilterState, collectionsById: Map<String, ImageCollection>, volumeByCollectionId: Map<String, ComicVolume>): List<ShelfSeriesGroup>`

- [ ] **Step 1: 从 `dev` 切出分支 `d4/shelf-search-and-filter`**
  Run: `git checkout dev && git checkout -b d4/shelf-search-and-filter`
  Expected: 当前分支为 `d4/shelf-search-and-filter`

- [ ] **Step 2: 编写失败的 `:domain` 单测 `ShelfFilterTest.kt`**
  覆盖断言：
  - `isActive` 仅在非空白 `query` / 非 `All` 状态 / 非空 `selectedGroupKey` / 非空 `requiredTags` 时为 `true`（纯空格 `query = "   "` 为 `false`）；
  - 关键词大小写不敏感子串匹配 `card.title`、`collection.name`、`collection.dirPath`、`volume.title`、`volume.series`、`volume.writer`、`volume.cbzFileName` 与 `volume.tags`；
  - `FoldersOnly` 仅含 `Folder`；`CbzOnly` 仅含 `Cbz`（排除未打包 `Zip`）；`Untagged` 命中 `volume == null` 或 `volume.tags.isEmpty()`；
  - **Review Focus #1**：已打包 `.cbz` 的 `card.status` 为 `ShelfStatusKind.PackedCbz`，但 `volume.pendingIssues` 非空（如作者/卷号为空）时，`NeedsConfirmation` 必须仍能命中它；
  - `requiredTags` 采用 **AND（同时包含）** 逻辑且大小写不敏感（含 `["a", "b"]` 的卷命中 `{"A", "B"}`，仅含 `["a"]` 的卷被排除）；
  - 过滤后为空的 `ShelfSeriesGroup` 被整组剔除，且保留原组序与组内卡序；
  - `reconcileShelfFilter` 在 `selectedGroupKey` 已不在 `unfilteredGroups` 中时归位为 `null`；
  - `availableShelfFilterTags` 按「书架出现频次降序（同频自然序）→ `savedTags` 收藏优先 → `recentTags`」聚合且大小写不敏感去重保留首见原名。

- [ ] **Step 3: 运行单测确认红灯**
  Run: `cd android && ./gradlew.bat :domain:test --tests "com.cyanix.pixfold.domain.bench.ShelfFilterTest"`
  Expected: FAIL（`ShelfFilter` 相关符号未定义）

- [ ] **Step 4: 在 `ShelfFilter.kt` 实现上述类型与纯函数**
  说明：`tagKey` 统一用 `trim().lowercase(Locale.ROOT)`；`NeedsConfirmation` 判定同时 OR `card.status is MissingComicInfo || card.status is MissingVolumeNumber || card.status is PendingIssues || (volume != null && volume.pendingIssues.isNotEmpty())`；系列匹配在 `filter.selectedGroupKey != null` 时直接比较 `group.key == filter.selectedGroupKey`。

- [ ] **Step 5: 运行 `:domain:test` 与变异验证（M1–M4）**
  Run: `cd android && ./gradlew.bat :domain:test --tests "com.cyanix.pixfold.domain.bench.ShelfFilterTest"`
  Expected: PASS（0 failed）
  变异目标（须全部 KILLED 后按字节还原）：
  - M1：`requiredTags` 的 `all` 改为 `any`（AND→OR）
  - M2：`NeedsConfirmation` 去掉 `volume.pendingIssues.isNotEmpty()`
  - M3：关键词/标签匹配去掉 `lowercase(Locale.ROOT)`
  - M4：`filterShelfGroups` 保留空 `cards` 的组

- [ ] **Step 6: 提交 Task 1**
  Run: `git add android/domain/src/main/kotlin/com/cyanix/pixfold/domain/bench/ShelfFilter.kt android/domain/src/test/kotlin/com/cyanix/pixfold/domain/bench/ShelfFilterTest.kt && git commit -m "feat(domain): 新增书架多维筛选与标签 AND 交集纯函数"`

---

### Task 2: 检索图标、内联筛选面板组件与双主题预览出图（§7.4）

**Files:**
- Create: `android/app/src/main/res/drawable/ic_search.xml`
- Create: `android/app/src/main/kotlin/com/cyanix/pixfold/ui/bench/ShelfFilterPanel.kt`
- Modify: `android/app/src/main/res/values/strings_bench.xml`（或既有书架字符串文件，保持中英对齐）
- Modify: `android/app/src/main/res/values-zh/strings_bench.xml`
- Modify: `scripts/live_preview.py`（注册 `r15_shelf_filter` 预览组）
- Modify: `android/app/src/test/kotlin/com/cyanix/pixfold/ui/BenchVisualRegressionSnapshotTest.kt`（或 `LandscapeVisualRegressionSnapshotTest.kt`，补预览 render 入口）

**Interfaces:**
- Consumes: `ShelfFilterState`, `ShelfSourceStatusFilter`, `ShelfSeriesGroup`（Task 1）
- Produces:
  - Test tags：`TAG_BENCH_SEARCH = "bench-search"`、`TAG_SHELF_FILTER_PANEL = "shelf-filter-panel"`、`TAG_SHELF_FILTER_QUERY = "shelf-filter-query"`、`TAG_SHELF_FILTER_QUERY_CLEAR = "shelf-filter-query-clear"`、`TAG_SHELF_FILTER_SUMMARY = "shelf-filter-summary"`、`TAG_SHELF_FILTER_CLEAR = "shelf-filter-clear"`、`TAG_SHELF_FILTER_CLEAR_EMPTY = "shelf-filter-clear-empty"`、`TAG_SHELF_FILTER_EXPAND_TAGS = "shelf-filter-expand-tags"`
  - Tag helpers：`shelfStatusFilterTag(filter: ShelfSourceStatusFilter)`、`shelfSeriesFilterTag(groupKey: String)`、`shelfTagFilterTag(tag: String)`
  - `@Composable internal fun ShelfFilterPanel(filterState: ShelfFilterState, isExpanded: Boolean, isProbing: Boolean, probedCount: Int, totalArchiveCount: Int, matchedCount: Int, totalCount: Int, seriesGroups: List<ShelfSeriesGroup>, availableTags: List<String>, onFilterChange: (ShelfFilterState) -> Unit, onToggleExpanded: () -> Unit, onClearAll: () -> Unit, modifier: Modifier = Modifier)`

- [ ] **Step 1: 新增官方 Material Symbols Rounded `ic_search.xml` 与中英文字符串资源**
  `ic_search.xml` 沿用 24×24 viewport 与 `@android:color/white` tint 占位；文案覆盖占位提示、5 个状态胶囊（`全部`/`仅文件夹`/`仅 CBZ`/`有待确认项`/`无标签`）、`全部系列`、`标签（同时包含）`、`全部 N 个标签`、`正在读取 CBZ 元数据（%1$d / %2$d）…`、`筛选中：命中 %1$d / %2$d 项`、`展开`、`清空筛选`、`没有匹配的图集`、`清空筛选条件`。

- [ ] **Step 2: 实现 `ShelfFilterPanel.kt`**
  要点：
  - 展开态渲染为单层 `QuietSection`：`OutlinedTextField`（尾部 `×` 清空按钮 `>= 48dp`；禁止打字中途改写输入缓冲）→ 可选探测进度提示行 → 状态单选 `FlowRow` → 仅当 `seriesGroups.count { !it.isLooseGroup } > 1` 时渲染系列 `FlowRow`（`全部系列` + 各 `group.name`）→ 标签 AND 多选 `FlowRow`（默认最多显示 `12` 个高频/收藏标签 + 已选中标签置顶，超出时加 `全部 N 个标签` 胶囊）→ 底部 `命中 M / T 项` 与 `清空筛选` 按钮；
  - 收起且 `filterState.isActive` 时渲染紧凑单行摘要条（`筛选中：命中 M / T 项` + `展开` + `清空`）；
  - 全部胶囊统一 `CircleShape`（选中态无边框 `secondaryContainer` / `onSecondaryContainer`，未选中态 `1.dp outlineVariant` 描边），最小高度 `48.dp`，严禁 `horizontalScroll`；
  - 严禁硬编码 `RoundedCornerShape(`。

- [ ] **Step 3: 注册 `r15_shelf_filter` 预览并出图给用户确认（`AGENTS.md §7.4`）**
  覆盖：浅色展开态、纯黑深色展开态、收起激活摘要条、横屏双栏右栏顶部展开态。
  Run: `uv run scripts/live_preview.py render r15_shelf_filter`
  Expected: 在画廊生成 4 张清晰预览 PNG，目视核对无截断、无胶囊墙、无双层描边后向用户展示并等待确认外观，再申请真机授权（暂不写最终 UI 断言）。

---

### Task 3: 接线 `WorkspaceBenchScreen` / `ShelfSectionContent`、按需探测与全链路验证

**Files:**
- Modify: `android/app/src/main/kotlin/com/cyanix/pixfold/ui/bench/WorkspaceBenchScreen.kt`
- Modify: `android/app/src/main/kotlin/com/cyanix/pixfold/ui/bench/WorkspaceBenchShelfSection.kt`
- Test: `android/app/src/test/kotlin/com/cyanix/pixfold/ui/bench/ShelfSearchFilterUiTest.kt`

**Interfaces:**
- Consumes: Task 1 `ShelfFilter.kt` 函数 + Task 2 `ShelfFilterPanel` + 既有 `onProbeVolumes` / `onBatchVolumesUpdated` / `reconcileShelfSelection`
- Produces:
  - 顶栏 `TAG_BENCH_SEARCH`（仅 `Ready && readyCollections.isNotEmpty() && section == Shelf && !shelfSelectionActive` 时显示在 `TAG_BENCH_ACTIVITY` 左侧）
  - R8 安全 `ShelfFilterStateSaver`（`listSaver` 仅存 `String`、`Int` ordinal、`ArrayList<String>`）

- [ ] **Step 1: 在 `WorkspaceBenchScreen.kt` 与 `WorkspaceBenchShelfSection.kt` 完成接线**
  - 用 `rememberSaveable(benchState.workspaceKey, stateSaver = ShelfFilterStateSaver)` 持有 `filterState`，`rememberSaveable(benchState.workspaceKey)` 持有 `isFilterExpanded`；
  - 当 `(isFilterExpanded || filterState.isActive)` 时，在 `LaunchedEffect` 中对 `vol.sourceCbzFileName != null && !vol.comicInfoProbed && id !in attemptedProbeIds` 的卷调用既有 `onProbeVolumes` 并通过 `onBatchVolumesUpdated` 写回，探测期间更新 `isProbingShelfCbz` 与已尝试/总数计数（注意：绝不改写常规进书架冷启路径；与批量面板共享 `attemptedProbeIds`，避免重复探测）；
  - 当 `unfilteredShelfGroups` 变化时执行 `reconcileShelfFilter`；
  - `ShelfSectionContent` 在 `LazyColumn` 首项渲染 `ShelfFilterPanel`（横竖屏均在书架列表顶部，不挤左栏）；
  - 当 `filterState.isActive` 时，暂隐 `ContinueLastRow`（竖屏列表内与横屏左栏均隐藏）；
  - 当 `unfilteredShelfGroups.isNotEmpty() && filteredShelfGroups.isEmpty()` 时展示「没有匹配的图集」+ `TAG_SHELF_FILTER_CLEAR_EMPTY`；
  - **Review Focus #2**：`visibleShelfIds` 仅取 `filteredShelfGroups`；`onToggleSelectAllShelf` 与 `LaunchedEffect` 中的 `reconcileShelfSelection` 严格基于 `filteredShelfGroups` 作用。

- [ ] **Step 2: 获真机授权后先在 `PJX110` 验证外观与交互（`AGENTS.md §7.4`）**
  保护 `/sdcard/test` 与 `/sdcard/test2/子産み島2&3_unzip.cbz`；核对首次展开探测、关键词+状态+AND 标签筛选、收起摘要条、筛选后「全选」只选中命中项、横屏双栏右栏布局、`crash=0` 与收尾清理。

- [ ] **Step 3: 编写 UI 回归与无障碍几何测试 `ShelfSearchFilterUiTest.kt`**
  断言清单：
  - 进书架默认收起时 `onProbeVolumes` 调用次数为 `0` 且 `TAG_SHELF_FILTER_PANEL` 不存在；
  - 点 `TAG_BENCH_SEARCH` 展开后立即触发一次 `onProbeVolumes`，且仅传 `sourceCbzFileName != null && !comicInfoProbed` 的卷，不传普通文件夹；
  - `query`、`仅 CBZ`、`有待确认项`、`无标签`、系列胶囊（`> 1` 系列才显，`<= 1` 隐藏）、双标签 AND 筛选均准确过滤卡片；
  - 收起筛选面板后 `TAG_SHELF_FILTER_SUMMARY` 仍在，`TAG_BENCH_SEARCH` 维持激活语义/样式，点清空立即恢复全部卡片；
  - **Review Focus #2**：筛选后长按卡片进多选 → 点 `TAG_SHELF_SELECTION_ALL`，断言 `selectedShelfIds` 严格等于当前可见命中项；再收窄筛选条件，断言已不可见 ID 被自动剔除；
  - 筛选无命中时显示「没有匹配的图集」且点 `TAG_SHELF_FILTER_CLEAR_EMPTY` 恢复；
  - `filterState.isActive` 时 `TAG_SHELF_CONTINUE_LAST` 不存在；
  - `1.3×` 字号下 `361dp` 竖屏与 `794×361dp` 横屏均满足 `assertAllNodesFitViewport` + `assertAccessibleTargets`（`>= 48dp`），且 `ShelfFilterPanel.kt` 不含 `horizontalScroll` / `RoundedCornerShape(`。

- [ ] **Step 4: 变异验证（M5–M7）+ 五道闸门 + 提交合回 `dev`**
  - M5：进书架即触发 `onProbeVolumes`（不等展开）→ 须红
  - M6：`onToggleSelectAllShelf` 改用 `allShelfIds`（未过滤全集）→ 须红
  - M7：筛选激活时未剔除不可见选中项或未隐藏 `ContinueLastRow` → 须红
  - Run: `cd android && ./gate.sh --visual --rerun-tasks` → 核实 `cat build/gate-last.rc` 为 `0` 且日志 `BUILD SUCCESSFUL`
  - 提交 → `betterleaks git . --redact --revision="dev..HEAD" --include=merges --include=commit-messages` → 合回 `dev` → 删 `d4/shelf-search-and-filter`。

---

## Slice 2：`设置 → 存储` JSON 配置备份、恢复与统一「恢复默认设置」（分支 `d4/json-backup-restore`）

### Task 4: 纯领域备份包与合并/覆盖/重置算法（`:domain`）

**Files:**
- Create: `android/domain/src/main/kotlin/com/cyanix/pixfold/domain/settings/ConfigBackup.kt`
- Test: `android/domain/src/test/kotlin/com/cyanix/pixfold/domain/settings/ConfigBackupTest.kt`

**Interfaces:**
- Consumes: `PixFoldSettings`; `NamingTemplate`, `sanitizeTemplateScheme` (`NamingTemplate.kt`); `TagLibraryState`, `SavedTag`, `TAG_LIBRARY_MAX_SAVED`, `TAG_LIBRARY_MAX_RECENT`, `addSavedTags` (`TagLibrary.kt`)
- Produces:
  - `const val CONFIG_BACKUP_SCHEMA_VERSION = 1`
  - `enum class BackupRestoreMode { MergeKeep, OverwriteAll }`
  - `data class ConfigResetOptions(val clearCustomTemplates: Boolean = false, val clearTagLibrary: Boolean = false)`
  - `data class PixFoldBackupBundle(val schemaVersion: Int = CONFIG_BACKUP_SCHEMA_VERSION, val exportedAtEpochMs: Long, val appVersionName: String = "", val settings: PixFoldSettings, val userTemplates: List<NamingTemplate>, val tagLibrary: TagLibraryState)`
  - `data class BackupPreviewSummary(val exportedAtEpochMs: Long, val appVersionName: String, val templateCount: Int, val savedTagCount: Int, val recentTagCount: Int)`
  - `data class BackupRestoreResult(val settings: PixFoldSettings, val userTemplates: List<NamingTemplate>, val tagLibrary: TagLibraryState)`
  - `fun summarizeBackupBundle(bundle: PixFoldBackupBundle): BackupPreviewSummary`
  - `fun applyBackupRestore(currentSettings: PixFoldSettings, currentTemplates: List<NamingTemplate>, currentTagLibrary: TagLibraryState, bundle: PixFoldBackupBundle, mode: BackupRestoreMode): BackupRestoreResult`

- [ ] **Step 1: 从 `dev` 切出分支 `d4/json-backup-restore`**
  Run: `git checkout dev && git checkout -b d4/json-backup-restore`

- [ ] **Step 2: 编写失败的 `:domain` 单测 `ConfigBackupTest.kt`**
  覆盖断言：
  - `summarizeBackupBundle` 精确统计非内置模板数、去重规范化后 `savedTags` / `recentTags` 数；
  - `MergeKeep` 模式下：应用备份 `settings`；同名模板（大小写/首尾空白不敏感）`isFavorite` 取 OR、规则取 `lastUsedAtEpochMs` 较新方、异名模板 `id` 撞车时重生成唯一 `id`；同名标签 `isFavorite` 取 OR、`createdAtEpochMs` 取较小正值、`lastUsedAtEpochMs` 取最大值；`recentTags` 去重并剔除已入库项且不超 `TAG_LIBRARY_MAX_RECENT`（12）；
  - `OverwriteAll` 模式下：替换全部用户模板与标签库，并仍过滤内置模板、强制清空 `rootDirName`、按 `TAG_LIBRARY_MAX_SAVED`（200）/ `TAG_LIBRARY_MAX_RECENT`（12）裁剪；
  - 超出 200 标签上限时优先淘汰最久未用的非收藏标签，收藏标签优先保留。

- [ ] **Step 3: 运行红灯 → 实现 `ConfigBackup.kt` → 跑绿 → M1–M4 变异**
  Run: `cd android && ./gradlew.bat :domain:test --tests "com.cyanix.pixfold.domain.settings.ConfigBackupTest"`
  变异目标：
  - M1：`MergeKeep` 收藏态由 `||` 改为仅取备份侧
  - M2：漏调 `sanitizeTemplateScheme`（保留非空 `rootDirName`）
  - M3：未处理模板 `id` 冲突（产生重复 `id`）
  - M4：`OverwriteAll` 未过滤 `isBuiltIn` 模板

- [ ] **Step 4: 提交 Task 4**
  Run: `git add android/domain/src/main/kotlin/com/cyanix/pixfold/domain/settings/ConfigBackup.kt android/domain/src/test/kotlin/com/cyanix/pixfold/domain/settings/ConfigBackupTest.kt && git commit -m "feat(domain): 新增配置备份包模型与合并/覆盖纯函数"`

---

### Task 5: JSON Wire DTO 编解码、2 MiB 硬护栏与 R8 keep 规则（`:app`）

**Files:**
- Create: `android/app/src/main/kotlin/com/cyanix/pixfold/data/ConfigBackupCodec.kt`
- Modify: `android/app/proguard-rules.pro`
- Test: `android/app/src/test/kotlin/com/cyanix/pixfold/data/ConfigBackupCodecTest.kt`

**Interfaces:**
- Consumes: Task 4 `PixFoldBackupBundle`, `CONFIG_BACKUP_SCHEMA_VERSION`; `PixFoldSettings`; `NamingTemplate`; `TagLibraryState`
- Produces:
  - `const val MAX_BACKUP_BYTES = 2 * 1024 * 1024`
  - `const val BACKUP_APP_ID = "com.cyanix.pixfold"`
  - `enum class BackupDecodeError { TooLarge, InvalidJson, UnsupportedSchema, InvalidStructure, ReadFailed }`
  - `sealed interface BackupDecodeResult { data class Success(val bundle: PixFoldBackupBundle) : BackupDecodeResult; data class Failure(val error: BackupDecodeError) : BackupDecodeResult }`
  - `fun defaultBackupFileName(localDateCompact: String): String`（返回 `"pixfold-backup-$localDateCompact.json"`）
  - `fun encodeBackupJson(bundle: PixFoldBackupBundle): String`
  - `fun decodeBackupJson(raw: String): BackupDecodeResult`
  - `fun readBackupFromUri(context: Context, uri: Uri): BackupDecodeResult`（先查 `OpenableColumns.SIZE`，再以限长读流最多读 `MAX_BACKUP_BYTES + 1` 字节，超限即返回 `TooLarge`）
  - `fun writeBackupToUri(context: Context, uri: Uri, bundle: PixFoldBackupBundle): Boolean`
  - `proguard-rules.pro` 显式登记全部 6 个 `@Serializable` 嵌套类（`StoredBackupEnvelope`、`StoredBackupSettings`、`StoredBackupTemplate`、`StoredBackupComponent`、`StoredBackupTagLibrary`、`StoredBackupSavedTag`）的三段式 keep 规则。

- [ ] **Step 1: 编写失败的 `ConfigBackupCodecTest.kt`**
  覆盖断言（含 **Review Focus #3 & #4**）：
  - 完整往返（含全部 `PixFoldSettings` 12 字段、自定义多组件模板、收藏/最近标签）无损还原；
  - `raw.length` 或流字节超过 `MAX_BACKUP_BYTES` 时立即返回 `Failure(TooLarge)`；
  - 非法 JSON / 空串返回 `Failure(InvalidJson)`；
  - `schemaVersion = 2` 或 `0` 返回 `Failure(UnsupportedSchema)`；
  - `app != "com.cyanix.pixfold"` 或缺 `settings` 对象返回 `Failure(InvalidStructure)`；
  - 未知枚举值、负数列数/刷新率/缓存上限安全回退默认值，不抛异常；
  - 含 `rootDirName = "leak"` 的模板解码后 `rootDirName == ""`；
  - 源码校验 `proguard-rules.pro` 完整覆盖 `ConfigBackupCodec` 中每个 `@Serializable` 类的 `class`、`$Companion` 与 `$$serializer` 规则。

- [ ] **Step 2: 运行红灯 → 实现 `ConfigBackupCodec.kt` + 更新 `proguard-rules.pro` → 跑绿 → M5–M7 变异**
  Run: `cd android && ./gradlew.bat :app:testDebugUnitTest --tests "com.cyanix.pixfold.data.ConfigBackupCodecTest"`
  变异目标：
  - M5：去掉 `MAX_BACKUP_BYTES` 限长检查
  - M6：跳过 `schemaVersion` 校验
  - M7：删除 `proguard-rules.pro` 中任一 `StoredBackup*` keep 规则

- [ ] **Step 3: 提交 Task 5**
  Run: `git add android/app/src/main/kotlin/com/cyanix/pixfold/data/ConfigBackupCodec.kt android/app/proguard-rules.pro android/app/src/test/kotlin/com/cyanix/pixfold/data/ConfigBackupCodecTest.kt && git commit -m "feat(data): 实现配置备份 JSON 编解码与 R8 keep 规则"`

---

### Task 6: `SettingsScreen` 「配置与备份」三行收口、确认弹窗与预览出图（§7.4）

**Files:**
- Create: `android/app/src/main/res/drawable/ic_upload.xml`
- Create: `android/app/src/main/res/drawable/ic_download.xml`
- Modify: `android/app/src/main/kotlin/com/cyanix/pixfold/ui/settings/SettingsScreen.kt`
- Modify: `android/app/src/main/res/values/strings_settings.xml`
- Modify: `android/app/src/main/res/values-zh/strings_settings.xml`
- Modify: `scripts/live_preview.py`（注册 `r16_settings_backup` 预览组）
- Modify: `android/app/src/test/kotlin/com/cyanix/pixfold/ui/VisualRegressionSnapshotTest.kt` / `LandscapeVisualRegressionSnapshotTest.kt`

**Interfaces:**
- Consumes: Task 4 `BackupRestoreMode`, `BackupPreviewSummary`, `ConfigResetOptions`; Task 5 `BackupDecodeError`
- Produces:
  - Test tags：`TAG_SETTINGS_EXPORT_BACKUP = "settings-export-backup"`、`TAG_SETTINGS_IMPORT_BACKUP = "settings-import-backup"`、`TAG_SETTINGS_IMPORT_PREVIEW_DIALOG = "settings-import-preview-dialog"`、`TAG_SETTINGS_IMPORT_MODE_MERGE = "settings-import-mode-merge"`、`TAG_SETTINGS_IMPORT_MODE_OVERWRITE = "settings-import-mode-overwrite"`、`TAG_SETTINGS_IMPORT_CONFIRM = "settings-import-confirm"`、`TAG_SETTINGS_IMPORT_ERROR_DIALOG = "settings-import-error-dialog"`、`TAG_SETTINGS_RESET_CLEAR_TEMPLATES = "settings-reset-clear-templates"`、`TAG_SETTINGS_RESET_CLEAR_TAGS = "settings-reset-clear-tags"`
  - `SettingsScreen` 新增带默认值的可选参数：`customTemplateCount: Int = 0`、`savedTagCount: Int = 0`、`recentTagCount: Int = 0`、`onExportBackup: (() -> Unit)? = null`、`onImportBackup: (() -> Unit)? = null`、`importPreview: BackupPreviewSummary? = null`、`importError: BackupDecodeError? = null`、`onConfirmImportBackup: ((BackupRestoreMode) -> Unit)? = null`、`onDismissImportPreview: () -> Unit = {}`、`onDismissImportError: () -> Unit = {}`、`onResetWithOptions: ((ConfigResetOptions) -> Unit)? = null`

- [ ] **Step 1: 在 `SettingsScreen.kt` 将 `TAG_SETTINGS_RESET` 迁入 `storageSection` 并新增备份/导入与弹窗**
  - **Review Focus #5**：从 `aboutSection` 删除底部旧 `OutlinedButton`（保持全页唯一 `TAG_SETTINGS_RESET`）；
  - 在 `storageSection` 磁盘缓存 `SegmentedGroup` 之下追加第二组 `SegmentedGroup`（3 行：`导出配置备份` / `导入配置备份` / `恢复默认设置`，危险语义色调图标）；
  - 升级 `TAG_SETTINGS_RESET_DIALOG`：说明「不会删除任何漫画文件、已授权工作区或活动记录」，内置两项**默认不勾选**的 `>= 48dp` 复选行（`customTemplateCount == 0` / `savedTagCount == 0 && recentTagCount == 0` 时禁用）；确认时始终调用 `onChange(PixFoldSettings())` 并按复选状态调用 `onResetWithOptions`；
  - 新增 `TAG_SETTINGS_IMPORT_PREVIEW_DIALOG`（`PixFoldDialogShell`）：展示导出时间、版本、自定义模板数、常用/最近标签数、双态切换 `合并保留（推荐）` | `完全覆盖`；以及 `TAG_SETTINGS_IMPORT_ERROR_DIALOG` 按 `BackupDecodeError` 展示可读中文/英文原因；
  - 严禁出现 `RoundedCornerShape(`。

- [ ] **Step 2: 补全 `values/` 与 `values-zh/` 资源文案并出预览图确认（`AGENTS.md §7.4`）**
  Run: `uv run scripts/live_preview.py render r16_settings_backup`
  Expected: 覆盖竖屏存储区浅色/纯黑、横屏双栏 `存储` 分类、重置确认框与导入预览框，目视核对后展示给用户确认外观。

---

### Task 7: 接线 `PixFoldApp` SAF 导入导出、单测更新、Release R8 核对与真机验收

**Files:**
- Modify: `android/app/src/main/kotlin/com/cyanix/pixfold/PixFoldApp.kt`（`composable<SettingsRoute>` 段落）
- Modify: `android/app/src/test/kotlin/com/cyanix/pixfold/ui/NativeCoreScreensLayoutA11yTest.kt`（确保 `About` 底部 `TAG_SETTINGS_LICENSES` 与 `Storage` 新三行组均被滚到并断言）
- Test: `android/app/src/test/kotlin/com/cyanix/pixfold/ui/settings/SettingsBackupRestoreUiTest.kt`

**Interfaces:**
- Consumes: Task 4–6 全部符号；`PixFoldApp.kt` 既有 `settingsStore`/`updateSettings`、`resolvedTemplateStore`、`resolvedTagLibraryStore`/`updateTagLibrary`、`applyDiskCachePolicy`
- Produces:
  - `CreateDocument("application/json")` 导出 `pixfold-backup-YYYYMMDD.json`（IO 线程 `writeBackupToUri`，Toast/轻提示反馈成功或失败）
  - `OpenDocument` 传入 `arrayOf("application/json", "application/octet-stream", "text/plain", "*/*")`（IO 线程 `readBackupFromUri` → 成功则弹出 `importPreview`，失败则弹出 `importError`；点确认后调 `applyBackupRestore` 一次性写回三个 Store、同步内存状态并在 `diskCacheLimitMb` 变动时刷新磁盘缓存统计）

- [ ] **Step 1: 完成 `PixFoldApp.kt` 接线并更新 `NativeCoreScreensLayoutA11yTest.kt`**
  确认 `SettingsScreenTest` 既有 `reset asks for confirmation and then restores defaults` 零修改仍可跑通。

- [ ] **Step 2: 获真机授权后在 `PJX110` 验证备份/恢复/重置全链路（`AGENTS.md §7.4`）**
  覆盖：导出 JSON 至临时目录 → 修改设置/模板/标签 → 仅重置设置（默认不清空模板与标签）→ 导入 JSON 预览并切换 `合并保留` / `完全覆盖` → 误选大 `.cbz` 拦截不崩 → 还原原设置并清理临时备份文件、`crash=0`。

- [ ] **Step 3: 编写 `SettingsBackupRestoreUiTest.kt` 与变异验证（M8–M10）**
  断言清单：
  - 全页严格只有 **1 个** `TAG_SETTINGS_RESET` 节点且位于 `SettingsCategory.Storage`（`About` 分类内不存在）；
  - 重置确认框两项复选框默认未勾选，不勾选时仅回调 `onChange(PixFoldSettings())` 且 `clearCustomTemplates=false, clearTagLibrary=false`；勾选后准确上报 `true`；空模板/空标签时对应复选框禁用；
  - 导入预览框默认选中 `MergeKeep`，切换 `OverwriteAll` 后点击确认回调准确传递模式；
  - `BackupDecodeError.TooLarge` / `InvalidJson` / `UnsupportedSchema` 均弹出清晰可读错误弹窗且不调用确认写入；
  - `1.3×` 字号下竖屏与横屏 `Storage` 分类均满足 `assertAllNodesFitViewport` + `assertAccessibleTargets`（`>= 48dp`）。
  变异目标：
  - M8：在 `aboutSection` 保留重复 `TAG_SETTINGS_RESET` → 须红
  - M9：重置弹窗默认勾选清空模板或标签库 → 须红
  - M10：导入预览默认选中 `OverwriteAll` → 须红

- [ ] **Step 4: 五道闸门 + Release R8 `mapping.txt` 核查 + 提交合回 `dev`**
  Run: `cd android && ./gate.sh --visual --rerun-tasks && ./gradlew.bat :app:assembleRelease`
  核实：`android/build/gate-last.rc == 0`、`mapping.txt` 中 6 个 `StoredBackup*` DTO 及 `$Companion.serializer`/`$$serializer` 均保留。
  提交 → `betterleaks git . --redact --revision="dev..HEAD" --include=merges --include=commit-messages` → 合回 `dev` → 删 `d4/json-backup-restore`。

---

## Slice 3：边缘 UI 抽检与发版前权威文档收口（分支 `d4/final-edge-and-docs`）

### Task 8: 两项边缘场景离线回归断言与预览出图

**Files:**
- Create: `android/app/src/test/kotlin/com/cyanix/pixfold/ui/bench/EdgeUiClosureTest.kt`
- Modify: `scripts/live_preview.py`（注册 `r17_edge_checks` 预览组）
- Modify: `android/app/src/test/kotlin/com/cyanix/pixfold/ui/BenchVisualRegressionSnapshotTest.kt` / `LandscapeVisualRegressionSnapshotTest.kt`

**Interfaces:**
- Consumes: `WorkspaceBenchScreen`（`WorkspaceState.None` + `recentWorkspaces` 含 `granted = true/false`）；`CollectionWorkbenchScreen`（`WorkbenchTab.Delivery`、`打包成 CBZ`、含长日文标题 / `<Tags>` / `<PageCount>` / 扩展字段的 `ComicInfo.xml` 11sp 语法高亮代码卡）

- [ ] **Step 1: 从 `dev` 切出分支 `d4/final-edge-and-docs`**
  Run: `git checkout dev && git checkout -b d4/final-edge-and-docs`

- [ ] **Step 2: 编写 `EdgeUiClosureTest.kt` 覆盖 2 项待补边缘场景**
  - 场景 A（`WorkspaceState.None`）：浅色/纯黑 × 竖屏 `361dp` / 横屏 `794×361dp`（居中 `widthIn(max = 560.dp)`）× `1.3×` 字号——断言隐藏 `TAG_BENCH_TAB_TRIAGE`/`TAG_BENCH_TAB_SHELF`、唯一全宽 `TAG_BENCH_PICK_FOLDER`（`>= 48dp`）、点击 `granted = false` 最近工作区仅触发 `onPickWorkspace` 而不触发 `onStartScan`、全节点不越界。
  - 场景 B（`1.3×` + 模拟中文 IME `360dp` 可视高）：单本 `交付` Tab 滚动至 `ComicInfo.xml` 11sp 语法高亮代码卡——断言可滚动到底、无同向嵌套滚动异常、无横向裁切出界、无被底栏遮挡。若检出裁切，先修样式并经 `live_preview.py render r17_edge_checks` 出图给用户确认外观（`AGENTS.md §7.4`）。

- [ ] **Step 3: 生成预览图**
  Run: `uv run scripts/live_preview.py render r17_edge_checks`
  Expected: 生成 `WorkspaceState.None` 双主题竖/横屏与 `1.3×` 紧凑高度 `ComicInfo.xml` 代码卡预览图。

- [ ] **Step 4: 提交 Task 8**
  Run: `git add android/app/src/test/kotlin/com/cyanix/pixfold/ui/bench/EdgeUiClosureTest.kt scripts/live_preview.py && git commit -m "test(ui): 补齐空工作区重授权与大字号 IME 代码卡边缘回归测试"`

---

### Task 9: 真机最终抽检、权威文档收口与发版前门禁

**Files:**
- Modify: `docs/product/HANDBOOK.md`（§9.8 D5 已落地项打勾 + §11 第 1–8 条迁出指针）
- Modify: `docs/notes/decisions-archive.md`（追加 §11 第 1–8 条历史裁决日期、结论与代码依据）
- Modify: `docs/notes/2026-12-25-d4-ui-redesign-device-checklist.md`（勾选最终 2 项边缘验证与 Slice 1 / Slice 2 实测结果）
- Modify: `README.md`（同步功能概览：书架检索筛选、配置 JSON 备份恢复与重置）
- Modify: `docs/INDEX.md`（登记历轮台账与规格/计划已完成状态）

- [ ] **Step 1: 获当次真机授权后在 `PJX110` 完成 2 项边缘抽检**
  - 核对 `WorkspaceState.None` 与未授权最近工作区引导（完成后原样恢复原工作区句柄）；
  - 切 `font_scale=1.3`、呼出 Gboard 中文 IME 查看单本 `交付` 页 `ComicInfo.xml` 11sp 代码卡截图（完成后恢复 `font_scale=1.0`）；
  - 核对 `/data/local/tmp` 残留 `0` 与 `logcat -b crash -d` `0` 行。

- [ ] **Step 2: 执行权威文档收口（遵循 `AGENTS.md` §1 变更路由）**
  - `HANDBOOK.md §9.8` 标记已落地项为 `✅ 已完成`（仅留跨设备自动云同步、安卓发版后桌面正式 CLI + MCP）；
  - 将 `HANDBOOK.md §11` 第 1–8 条逐条附日期与代码依据迁入 `docs/notes/decisions-archive.md`；
  - 同步 `README.md`、`docs/notes/2026-12-25-d4-ui-redesign-device-checklist.md`、`docs/INDEX.md`。

- [ ] **Step 3: 最终五道闸门 + 密钥扫描 + 合回 `dev`**
  Run: `cd android && ./gate.sh --visual --rerun-tasks`（确认 `gate-last.rc == 0`、`BUILD SUCCESSFUL`）
  提交文档 → `betterleaks git . --redact --revision="dev..HEAD" --include=merges --include=commit-messages` → 合回 `dev` → 删 `d4/final-edge-and-docs`；向用户汇报是否准备 `dev → main` 发版（不擅自推送或打 tag）。

---

## Self-Review Checklist（编写期已完成核对）

1. **Spec coverage**：规格 §5（Slice 1 `🔍` / 4 维筛选 / AND 标签 / 按需探测 / `全选` 联动 / `ContinueLastRow` 隐藏 / `FlowRow` 折行）、§6（Slice 2 `存储` 三行收口 / 唯一 `TAG_SETTINGS_RESET` / 默认不勾选复选框 / `MergeKeep` vs `OverwriteAll` / 2 MiB 硬护栏 / R8 keep 规则）、§7（Slice 3 2 项边缘 UI 抽检 + `HANDBOOK.md` §9.8 & §11 归档与三处同步）全部逐一映射到 Task 1–9，无遗漏。
2. **Step scan**：每个 Task 均含明确文件、签名、断言内容、变异目标与执行命令；未贴冗余实现代码体，也无 `TBD` / 模糊占位。
3. **Type consistency**：`ShelfSourceStatusFilter` / `ShelfFilterState` / `filterShelfGroups` / `availableShelfFilterTags` / `reconcileShelfFilter`、`BackupRestoreMode` / `ConfigResetOptions` / `PixFoldBackupBundle` / `BackupPreviewSummary` / `BackupRestoreResult` / `BackupDecodeError` / `BackupDecodeResult` 在规格书与所有 Task 中名称与签名完全一致。
4. **Review Focus**：5 条高危失效模式（`.cbz` `pendingIssues` 漏网、筛选外残留选中 ID、大文件 OOM、损坏 JSON/高版本破坏存储、重复重置入口/误清用户资产）全部已钉入对应 Task 的断言步骤。
5. **Proportion**：计划精炼聚焦于决策点、契约、测试与门禁，未退化为源码誊写稿。
