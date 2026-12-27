# PixFold 横屏与平板「左右双栏」自适应架构设计

> **状态**：待用户终审批准（已完成 Builder Check 审校与决策回写；批准前不进入实施计划、不动业务代码）  
> **创建日期**：2026-12-25  
> **分支**：`d4/ui-redesign`（基线 `bcb5da6`）  
> **覆盖范围**：全 6 组核心界面 + 补齐 `BatchPackScreen`（批量打包）与 `ShareLandingScreen`（多本/不支持分享落地页）；旧 `OrganizeRoute` / `LibraryRoute` 明确维持单栏不做改造

---

## 1. 背景与动机（Why）

2026-12-25 真机 r3 / r4 巡检（`PJX110` / Android 16 / 横屏 `794×361dp`，扣除系统栏与手势条后可用纵高约 `320dp`）暴露出当前横屏体验仍属于「竖屏硬套」：全应用仅 `DragReorderGrid` / `ColumnOptions` 做了横屏列数适配，其余所有页面的顶栏、分段切换、控制工具条与底栏仍沿用竖屏从上往下堆叠。

实测后果：
- **图集工作台「页面」**（`pf3_14_landscape.png`）：顶栏 + `页面/信息/交付` 分段 + 只读提示 + `改书` + 计数 + `网格/列表/9列` 纵向吃掉约 `290dp`（90%），下方缩略图网格仅露出一排圆角顶部。
- **图集工作台「交付」**（`pf4_03_landscape_delivery.png`）：顶栏 + 双排分段 + 底部 `确认打包` 栏吃掉约 `240dp`（75%），摘要卡仅露约 2 行。
- **首页书架 / 批量重命名 / S7 改书**：书架写死 `SHELF_GRID_COLUMNS = 3`、S7 改书写死 `GridCells.Fixed(4)`、批量重命名顶部 5 层固定控制条，在横屏与平板下信息密度极低。

用户裁决：采用 **方案 A（全站统一「左控右内容」双栏工作台）**，同时覆盖**手机横屏（`~794×361dp`）与平板 / 折叠屏（`≥840dp`）**，一次规划**全 6 组页面**。

---

## 2. 目标、非目标与反目标

### 目标
1. 可用宽度 `availableWidth >= 600.dp`（覆盖手机横屏 `~794×361dp`、折叠屏及竖/横屏平板）统一进入「左控右内容」双栏布局，右栏释放近 **100%** 纵向高度给内容浏览与编辑。
2. 竖屏手机（`availableWidth < 600.dp`）保持现有单栏布局、行为、全部既有 `testTag` 与黄金图 **零改动、零回归**。
3. 全部网格列数在双栏模式下改为按**右栏实测宽度 `rightPaneWidth`** 计算自适应默认值（同时保留设置页手动指定默认列数的最高优先级）。
4. 旋转保活边界清晰：**轻量标量 UI 状态**（工作台 Tab、`previewIndex`、`folderPlanMode`、`folderSummaryExpanded`、`bookEditMode`、书架 `selectedShelfIds`、活动中心 `filter`/`selectedRecordId`、设置当前分组）经 R8 安全 `rememberSaveable` 保活；**`BatchCbzUpdatePanel` 进行中协程任务提升至 `PixFoldSessionViewModel`**，防止旋转杀掉在途 CBZ 写盘。
5. 严格遵守 `AGENTS.md` §2（M3E 1.5.0-rc01 语义角色、纯黑 OLED 描边、深浅色与动态取色、触控 `≥48dp`、无障碍 `contentDescription`）。

### 非目标
- **不引入新第三方依赖**（不添加 `material3-adaptive` 等新库；仅使用现有 Compose `BoxWithConstraints` + M3E `1.5.0-rc01`）。
- **不改造 `Nav3` 导航栈**为「平板常驻书架 + 工作台」三栏 Master-Detail。
- **不改造旧 `OrganizeRoute` / `LibraryRoute`**（明确维持单栏）。
- **不拆分全屏 `ImagePreview`**：横屏下全屏大图预览继续独享 100% 视口，不进入双栏。
- **不给大型表单/编辑草稿编写重量级自定义 Saver**（`BatchMetaEditPanel` 草稿 / `BookEditDraft` / `BatchRenameScreen` `scopeState` 旋转重置留待后续有需要时单开）。
- **不改变领域层（`:domain`）算法或文件操作语义**（排序、命名、打包、改书、撤销与重试逻辑一行不动）。

### 反目标（出现即视为失败）
- 出现嵌套双层描边，或纯黑 OLED 下左右栏分界不可辨认。
- 外层与左栏/右栏重复叠加 `WindowInsets`，导致大片无意义白边/黑边。
- 矮横屏（`~320dp` 可用高）下左栏不可滚动，或主确认/执行按钮被挤出视口不可达。
- 右栏仍按整屏宽 `screenWidthDp` 估算列数导致卡片过窄/文字截断。
- 竖屏 `< 600.dp` 下既有 1495 项 app 单测或竖屏 Roborazzi 黄金图意外漂移。

---

## 3. 方案对比（Approaches）

| 方案 | 概要 | 取舍 | 结论 |
| --- | --- | --- | --- |
| **A. 全站「左控右内容」双栏工作台** | 把原纵向堆叠的标题 + 分段 + 工具条 + 核心摘要/主动作收进左侧固定控制栏（可独立滚动），右栏 100% 纵高交给主内容 | 手机横屏、折叠屏与平板通吃，不改 `Nav3`，竖屏零回归；需按 3 个切片逐页改造布局壳体 | **已拍板**（全 6 组页面 + `BatchPackScreen` + `ShareLandingScreen`） |
| **B. 大屏 Master-Detail 三栏** | 平板常驻书架左栏 + 工作台右栏 | 平板切书快，但在手机横屏 `794×361dp` 下右侧工作台只剩 ~`510dp`，反而更挤，且须重改 `Nav3` 与返回/共享元素 | 放弃 |
| **C. 仅局部改 2 页** | 只改图集工作台与批量重命名 | 改动面小，但书架、待整理、活动中心与设置横屏仍竖屏堆叠、体验割裂 | 放弃 |

---

## 4. 共享原语与响应式断点

新增共享文件：`android/app/src/main/kotlin/com/cyanix/pixfold/ui/components/PixFoldTwoPane.kt`。

### 4.1 布局度量模型

```kotlin
@Immutable
data class PixFoldLayoutMetrics(
    val isTwoPane: Boolean,
    val isCompactHeight: Boolean,
    val leftPaneWidth: Dp,
    val rightPaneWidth: Dp,
)
```

计算规则（以**消费 `contentInsets` 之后**的可用内容区宽高 `availableWidth` / `availableHeight` 为输入，而非原始 `Configuration.screenWidthDp`）：
- **双栏阈值**：`availableWidth >= 600.dp` → `isTwoPane = true`。
- **矮屏阈值**：`availableHeight < 480.dp` → `isCompactHeight = true`（区分手机横屏与平板，用于收紧左栏垂直间距、头高与内边距）。
- **左栏宽度公式**（仅 `isTwoPane = true` 有意义）：
  - `leftPaneWidth = (availableWidth * 0.34f).coerceIn(248.dp, 340.dp)`
  - 竖分界线宽度：`dividerWidth = 1.dp`
  - `rightPaneWidth = (availableWidth - leftPaneWidth - dividerWidth).coerceAtLeast(320.dp)`
  - 典型读数参考：
    - `PJX110` 横屏（`794×361dp`，扣安全区后约 `742×320dp`）：`left = 252.dp`，`right = 489.dp`，`isCompactHeight = true`。
    - 平板横屏（`1024×640dp`）：`left = 340.dp`，`right = 683.dp`，`isCompactHeight = false`。
    - 手机竖屏（`361×794dp`）：`isTwoPane = false`（直接走既有单栏路径）。

### 4.2 共享容器 `PixFoldTwoPaneScaffold`

```kotlin
@Composable
fun PixFoldTwoPaneScaffold(
    modifier: Modifier = Modifier,
    contentInsets: WindowInsets = WindowInsets.safeDrawing,
    header: @Composable ColumnScope.() -> Unit,
    leftBody: @Composable ColumnScope.() -> Unit,
    leftFooter: (@Composable ColumnScope.() -> Unit)? = null,
    rightContent: @Composable BoxScope.(rightPaneWidth: Dp, metrics: PixFoldLayoutMetrics) -> Unit,
)
```

约束与视觉规格：
1. **单次 inset 消费**：外层 `Row` 统一 `.windowInsetsPadding(contentInsets)`，左右子栏与内嵌页面（`SortAndPreviewPage`、`MetadataPage`、`NamingPage`、`RenamePlanPage`、`PackPreviewPage`、`ExecutionReportPage`）一律传 `WindowInsets(0)`。
2. **左栏三段结构与矮屏软键盘防挤爆（设计者默认决策）**：
   - `header`：固定顶部（矮屏下 `minHeight = 48.dp` 紧凑排布）；
   - `leftBody`：`Modifier.weight(1f).verticalScroll(rememberScrollState())`，保障 `320dp` 高的矮横屏下所有筛选/规则/导航项均可滚动可达；
   - `leftFooter`（可选）：常态固定于左栏底部（顶部带 `1.dp outlineVariant` 横线），放置当前视图唯一的推进/终局主动作按钮（如 `全部确认`、`去交付重打包`、`预览变更`、`确认打包`、`取消 / 确认应用`）。
   - **IME 弹起规则**：当 `isCompactHeight && WindowInsets.ime.getBottom(density) > 0` 时（`AndroidManifest.xml` 为 `adjustResize`，矮横屏弹键盘后仅余 `~80–140dp`），自动**解固/隐藏固定 `leftFooter`**（改入 `leftBody` 尾部随滚或暂隐），防止 `header + leftFooter` 把输入框区域压至 `0–27dp`。
3. **底色与分隔线（对齐 `Theme.kt`，设计者默认决策）**：
   - 左栏底色：浅色、普通深色与纯黑 OLED 全主题统一使用 **`MaterialTheme.colorScheme.surface`**（**不**用 `surfaceContainerLow`，避免与左栏内 `QuietSection` / `BookplateSegmentedSwitch` / `PixFoldSegmentedItem` / `PixFoldSectionCard` 默认的 `surfaceContainerLow` 融成同色）；
   - 中间分隔线：宽 `1.dp`，颜色 `MaterialTheme.colorScheme.outlineVariant`；
   - 右栏底色：`MaterialTheme.colorScheme.surface`；
   - 卡片内部继续复用 `pixFoldCardContainerColor()` 与 `pixFoldSurfaceBorder()`，不给左栏或右栏外圈另加描边，杜绝双描边。
4. **左栏纵向导航项原语 `PixFoldPaneNavItem`**：
   - 高度保持 `minHeight = 48.dp`（触控合规）；
   - 选中态使用 `secondaryContainer` / `onSecondaryContainer` 全圆角胶囊底色（与 `BookplateSegmentedSwitch` 一致）；未选态透明 + `onSurfaceVariant`；
   - 统一保留原分段/Tab 的 `testTag` 与 `role = Role.Tab` / `selected` 语义。

### 4.3 右栏自适应列数契约（设计者默认决策）

所有网格在双栏模式下改为按 `rightPaneWidth`（右栏实测宽度，非整屏宽 `screenWidthDp`）计算**自适应默认列数**：
- **缩略图网格（`SortAndPreviewPage` & `BookEditPagesPanel`）**：
  - `SortAndPreviewPage` 三级优先级不变：`columnOverride ?: settingColumns ?: adaptiveColumnCount(rightPaneWidth)`（确保用户在设置页显式配置的 `landscapeDefaultColumns` 依然生效，保留 `SortPagePolishTest.landscape_uses_the_landscape_default`）；
  - `SettingsScreen` 中 `DefaultColumnsRow` 的**横屏自适应预览数字**同步按双栏右栏估算宽计算（与运行期一致，避免设置页写 `9` 列而工作台实际打开 `5` 列）；
  - `CollectionWorkbenchPagesTab` 在 `isTwoPane == true` 时**取消归档页硬编码的 `portraitDefaultColumns = 4`**，交由 `adaptiveColumnCount(rightPaneWidth)`（在 `489dp` 右栏下约 **5–6 列**，在 `683dp` 平板右栏下约 **8 列**）；
  - `BookEditPagesPanel` 新增可选 `columnsOverride: Int? = null`：竖屏传 `null`（维持 `GridCells.Fixed(4)`），双栏传 `adaptiveColumnCount(rightPaneWidth)`。
- **书架封面网格（`ShelfSectionContent`）**：
  - 竖屏：维持 `SHELF_GRID_COLUMNS = 3`。
  - 双栏：`((rightPaneWidth - 32.dp) / 118.dp).toInt().coerceIn(3, 7)`（在 `489dp` 右栏下约 **3–4 列**，在 `683dp` 平板右栏下 **5 列**，在 `900dp+` 大平板下 **6–7 列**）。

---

## 5. 全 6 组页面双栏规格

### 5.1 首页工作区处理台（`WorkspaceBenchScreen`）

- 涵盖 `Empty` / `Idle` / `Loading` / `Denied` / `Failed` / `Ready(Triage / Shelf / MultiSelect)`。
- **非 `Ready` 或空工作区态**（`None` / `Idle` / `Loading` / `Denied` / `Failed`）：双栏宽屏下保留紧凑单行顶部 `BookplateTopBar`，主体内容居中限宽 `maxWidth = 560.dp`，避免按钮横拉至 `794dp` 以上。
- **`Ready` 态双栏**：

```text
┌──────────────────────────┬─────────────────────────────────────────────┐
│ PixFold          [⏱][⚙] │  待整理：目录树 (分组 + 确认/操作)           │
│ [📁] test      [切换]    │  或                                         │
│ ───────────────────────  │  书架：自适应多列封面网格 (3–7 列)          │
│ [ 待整理 (16) ]          │  ┌────┐ ┌────┐ ┌────┐ ┌────┐                │
│ [ 书架 (3)    ]          │  │    │ │    │ │    │ │    │                │
│ ───────────────────────  │  └────┘ └────┘ └────┘ └────┘                │
│ (按分区动态控制区)       │                                             │
│ · 待整理：目录/图数摘要  │  (整列 100% 纵高全留给内容，不再被底栏吃高) │
│   [按目录 | 按前缀]      │                                             │
│   合并态勾选提示/取消    │                                             │
│ · 书架常态：继续上次卡   │                                             │
│ · 书架多选：             │                                             │
│   [批量设置] [批量打包]  │                                             │
│   [更新元数据] [批量重命名]│                                           │
│   [退回待整理]           │                                             │
│ ───────────────────────  │                                             │
│ [ 全部确认 (16) ] (固定) │                                             │
└──────────────────────────┴─────────────────────────────────────────────┘
```

- **多选态细节**：
  - 左栏 `header` 切换为 `× 已选 N 项 | 全选`（复用 `ShelfSelectionTopBar` 或同语义紧凑行，保留原 `testTag`）；
  - 书架底部横条 `ShelfBatchActionBar` 在双栏模式下**不再占右栏底部高度**，其 3+2 个动作全部收进左栏 `leftBody`（纵向紧凑 `FilledTonalButton` / `TextButton`），右栏 100% 保持多选网格可见；
  - `selectedShelfIds` 迁为 `rememberSaveable`（保存 `ArrayList<String>`）以防止旋转丢失多选上下文。
- **待整理细节**：
  - 从 `TriageSectionContent` 抽出可选外置控制/底栏插槽（或提供双栏入口 `TriageSectionTwoPane` 共用同一套状态与弹窗），避免在左右栏复制业务状态机。

---

### 5.2 图集工作台（`CollectionWorkbenchScreen` + 3 Tab + S7 改书）

- **全屏 `ImagePreview`**：无论竖屏还是双栏，打开预览后始终覆盖整个屏幕（不进入双栏）。
- **主工作台双栏**：

```text
┌──────────────────────────┬─────────────────────────────────────────────┐
│ ← [封面] 书名         ⋮  │  页面 Tab：缩略图网格 / 列表 + 回到顶部     │
│   CBZ · 1599 张 · 4 待确认│  (S7 改书：自适应列数页网格，100% 纵高)     │
│ ───────────────────────  │  信息 Tab：分组元数据表单 / 文件夹安静说明  │
│ [ 页面 ]                 │  交付 Tab：                                 │
│ [ 信息 ]                 │    · 文件夹：ProposalTable / Plan / Report  │
│ [ 交付 ]                 │    · CBZ：输出摘要 + ComicInfo.xml 高亮卡   │
│ ───────────────────────  │                                             │
│ (按 Tab 切换控制区)      │                                             │
│ · 页面：只读提示 / 改书  │                                             │
│   网格|列表 / 列数 / 规则│                                             │
│   (S7：只看已改 / 增删替)│                                             │
│ · 信息：接受建议/按目录  │                                             │
│ · 交付：文件夹|CBZ 切换  │                                             │
│   排序/模板/重置/筛选    │                                             │
│ ───────────────────────  │                                             │
│ [ 主动作（随 Tab 固定）] │                                             │
│  如：去交付重打包 /      │                                             │
│      预览改名计划 /      │                                             │
│      确认打包            │                                             │
└──────────────────────────┴─────────────────────────────────────────────┘
```

- **导航排布自适应（设计者默认决策）**：
  - **矮横屏（`isCompactHeight == true`，如 `PJX110` 可用高 `~320dp`）**：`页面 / 信息 / 交付` 在左栏顶部作为**单行横向紧凑分段**（`BookplateSegmentedSwitch`，省下 `96dp` 纵高，确保当前 Tab 的控制区无需滚动即可见！）；
  - **平板 / 非矮屏（`isCompactHeight == false`）**：使用 3 行纵向 `PixFoldPaneNavItem`（每项 `48dp`）。
- **内部嵌入组件最小侵入拆分（用户已拍板选项 A）**：
  - **`SortAndPreviewPage`**：抽出 `SortAndPreviewControlsBar`（视图模式、列数、排序摘要/本组独立、重置手动）供左栏挂载，不复制排序/拖拽状态逻辑，保留所有既有 `testTag`。
  - **`BookEditPagesPanel`（S7 改书）**：左栏放「只看已改的 / 已选 N 页 / 还原 / 完成编辑 + `＋添加 / 替换 / 删除`」，`leftFooter` 放两行紧凑统计 + `去交付重打包`；右栏 100% 纵高放自适应列数网格（`adaptiveColumnCount(rightPaneWidth)`）。
  - **`MetadataPage`（信息 Tab）**：CBZ 态双栏下将「全部接受建议」「按目录结构获取」与待确认提示收到左栏，右栏放分组元数据表单（内容舒适限宽 `640.dp`）；文件夹态左栏显示简洁提示，右栏显示安静说明卡 + `改用打包成 CBZ`。
  - **`WorkbenchDeliveryTabContent`（交付 Tab，最小侵入策略）**：
    - 归档切「整理到文件夹」：左栏留终点切换，右栏安静拦截卡 + `改用打包成 CBZ`。
    - 文件夹整理：左栏放 `整理到文件夹 / 打包成 CBZ` 终点切换、输出/冲突摘要、排序 chip、模板/重置图标、规则摘要、`全部 / 仅问题` 筛选，`leftFooter` 固定 `预览改名计划`（计划态为 `返回编辑 / 确认执行`）；右栏隐藏内嵌页面自带的 `PageActionBar`，完整滚动渲染 `ProposalTable` / `RenamePlanPage`（含 `cleanEmptyDirs` 与计划明细）/ `ExecutionReportPage`（含报告摘要/横幅/明细）。
    - CBZ 打包：左栏放终点切换、核心摘要、`PackPreflightPanel` 预检阻塞与警告、`executionError` 报错、未勾选/待确认提醒、`去信息页` 与分享模式 `share_delivery_pick_dir_hint` 另存目录提示，`leftFooter` 固定 `确认打包`；右栏隐藏 `PackPreviewPage` 自带 `PageActionBar`，完整滚动渲染 `ComicInfo.xml` 语法高亮预览卡、执行策略开关（冲突/源文件/清空气目录）、`pageList` 页面清单与 `PlanRow` 计划行。
  - **分享来源横幅 `ShareSourceBanner`**：双栏下置于左栏 `leftBody` 顶部（不压右栏高度）。

---

### 5.3 批量重命名规则台（`BatchRenameScreen`）

```text
┌──────────────────────────┬─────────────────────────────────────────────┐
│ ← 批量重命名 · 8 张 [模][↻]│  编辑态：ProposalTable（100% 纵高）         │
│ ───────────────────────  │  计划态：RenamePlanPage（100% 纵高）        │
│ 范围：本集合 (8 张)  ▾   │  完成态：ExecutionReportPage（100% 纵高）   │
│ 排序：[目录名↑][文件名↑] │                                             │
│ 规则：..._001.jpg · 2 项 │                                             │
│ 8 张有变化 · 0 冲突      │                                             │
│ [ 全部 ]  [ 仅问题 (0) ] │                                             │
│ ───────────────────────  │                                             │
│ [ 预览变更 ]   (固定底)  │                                             │
└──────────────────────────┴─────────────────────────────────────────────┘
```

- 左栏固定头整合返回、标题与模板/重置图标按钮；`leftBody` 可滚动容纳原本占掉竖屏大半屏幕的 3 行分段规则框与筛选芯片；`leftFooter` 固定主动作按钮（编辑态 `预览变更`；计划态 `返回编辑 / 确认执行`；报告态 `撤销 / 完成`）。
- 计划态与报告态同样遵循选项 A 最小侵入拆分：右栏隐藏内嵌 `RenamePlanPage` / `ExecutionReportPage` 自带的 `PageActionBar`，完整保留 `cleanEmptyDirs`、`IssueFilterRow`、报告摘要/横幅与明细列表在右栏滚动。
- 模板抽屉 `NamingTemplateSheet` 与排序/规则 `BottomUpSheet` 维持底部弹出 + 高斯模糊，宽屏下内容居中限宽 `maxWidth = 560.dp`（避免拉伸成 794dp 超宽抽屉）。

---

### 5.4 书架批处理（`ShelfBatchPanels`：`BatchMetaEditPanel` / `BatchCbzUpdatePanel` / `BatchPackScreen`）

- **`BatchMetaEditPanel`（双栏同屏实时联动！）**：
  - 竖屏维持「表单页 → `预览变更` → 修订单页」两步流不变；
  - 双栏下左栏直接放 `Series / Writer / LanguageISO / 输出目录 / 强制覆盖例外` 表单，右栏**实时同步展示 `revisionSheet` 变更明细与撞车冲突统计**（所改即所见，无需来回切页！）；
  - `leftFooter` 放 `取消` / `确认应用 (N 本)`（矮屏弹软键盘时按 §4.2 自动解固），保留全部既有 `TAG_BATCH_META_*`。
- **`BatchCbzUpdatePanel`（任务宿主提升至 `PixFoldSessionViewModel`）**：
  - 左栏放不可撤销警告、所选卷范围统计、执行进度（波浪进度条）与 `取消 / 确认更新` 按钮；
  - 右栏 100% 纵高展示字段差异预览列表或更新报告；
  - **旋转防杀任务（用户已拍板）**：将 `BatchCbzUpdatePanel` 的执行协程、取消令牌与进度/报告状态提升至 `PixFoldSessionViewModel`（不再绑定局部 `rememberCoroutineScope()`），避免横竖屏旋转中断正在进行的 CBZ 写盘。
- **`BatchPackScreen`（用户已拍板纳入 L3）**：
  - 复用 `PackPreviewPage` 最小侵入双栏方式：左栏放返回、标题、卷切换摘要、`PackPreflightPanel` 预检阻塞/警告、`executionError` 与固定 `确认打包` 主按钮；右栏隐藏内部 `PageActionBar`，完整滚动 `VolumeChipRow`、`ComicInfo.xml`、策略开关与 `pageList` / 报告主体。

---

### 5.5 活动中心（`ActivityCenterScreen`）

```text
┌──────────────────────────┬─────────────────────────────────────────────┐
│ ← 活动                   │  ExecutionReportPage（100% 纵高）           │
│ [全部] [可撤销] [有失败] │  + 已撤销 / 仅重试失败项操作卡              │
│ ───────────────────────  │                                             │
│ 2026-12-25               │  (空态时展示居中引导说明卡)                 │
│ ▸ 批量重命名 · 14:20  ✓  │                                             │
│   打包成 CBZ · 14:05  !  │                                             │
└──────────────────────────┴─────────────────────────────────────────────┘
```

- 左栏常驻返回、三档筛选芯片与按日分组记录列表（选中项用 `secondaryContainer` 高亮，标记 `selected` 语义）；
- 双栏且筛选结果非空时，若 `selectedRecordId == null` 或不在当前筛选列表内，自动选中首条展示在右栏；`selectedRecordId` 与 `filter` 改为 `rememberSaveable`（`ActivityFilter` 使用 ordinal Saver）以跨旋转保活；
- 竖屏下保持现有「列表 → 详情」单栏推入流不变。

---

### 5.6 设置、开源许可与多本分享落地页（`SettingsScreen` / `LicensesScreen` / `ShareLandingScreen`）

- **`SettingsScreen`**：
  - 竖屏 `< 600.dp` 保持单页全量 `verticalScroll` 不变（保障全部既有 `SettingsScreenTest` 零修改）；
  - 双栏下左栏固定 `← 设置` + 5 个分类导航项（`外观 / 语言 / 行为 / 存储 / 关于`，复用既有线框图标，当前项经 `rememberSaveable` 保存），右栏全高独立滚动展示当前分类的分段卡片组（内容限 `maxWidth = 640.dp`）；
  - `DefaultColumnsRow` 中横屏自适应预览列数同步按双栏右栏估算宽计算（与运行期一致）。
- **`LicensesScreen`（设计者默认决策）**：
  - 双栏下左栏固定 `← 开源许可` + `本项目` 卡 + `许可更正` 卡 + `Material Symbols` 卡 + `第三方组件 N 项` 徽章；
  - 因 `aboutlibraries-compose-m3:15.2.0` 的 `LibrariesContainer` 原生仅支持 `LazyColumn`，右栏**维持单列 `LibrariesContainer`** 并限宽 `maxWidth = 680.dp`，不另写平行 2 列网格。
- **`ShareLandingScreen`（用户已拍板纳入 L3）**：
  - 左栏放返回按钮、分享来源应用名、SAF 授权边界说明与主操作；右栏 100% 纵高展示收到的多本归档列表或不支持提示卡。

---

## 6. 跨层约束与风险防线

1. **R8 安全**：所有新增 Saver 均使用 `Int`（`ordinal`）或基础类型（`ArrayList<String>` / `String` / `Boolean`），不依赖 Java `Serializable` 或反射。
2. **禁止双侧消费 Insets**：所有经双栏容器包裹的既有子页面统一传 `contentInsets = WindowInsets(0)`。
3. **测试兼容**：竖屏（`361×794dp`）下不改变既有节点层级或 `testTag`；双栏模式下所有被搬进左栏的按钮/开关/筛选芯片**完整保留原 `testTag` 与 `contentDescription`**。
4. **免手机预览扩展**：在 `scripts/live_preview.py` 与测试套件中新增 `landscape` 渲染目标，覆盖：
   - 手机横屏：`w794dp-h361dp-560dpi`（对齐 PJX110 真机）
   - 平板横屏：`w1024dp-h640dp-320dpi`
   - 每组至少覆盖纯黑 OLED 与浅色两套主题。

---

## 7. 实施切片与验收顺序

严格按 `AGENTS.md` §7.4 推进（**先改码出图给用户目视 → 授权真机复核 → 补测试 / 变异 / 重录黄金图 / 五道闸门**）：

1. **切片 L1（共享基础设施 + 首页处理台）**
   - 新增 `PixFoldTwoPane.kt`
   - `WorkspaceBenchScreen` + `TriageSectionContent` + `ShelfSectionContent`（含自适应 3–7 列与多选动作左移 + `selectedShelfIds` saveable）
2. **切片 L2（图集工作台 + 批量重命名）**
   - `CollectionWorkbenchScreen`（3 Tab 共享左栏 + `SortAndPreviewPage` 双栏拆分 + `BookEditPagesPanel` 自适应列数 + `MetadataPage` / `WorkbenchDeliveryTabContent` 左控右内容）
   - `BatchRenameScreen`（+ 弹层宽屏限宽 `560dp`）
3. **切片 L3（活动中心 + 书架批处理 + 设置 / 许可 / 多本分享 + 横屏快照）**
   - `ActivityCenterScreen`（左列表右详情 + `rememberSaveable`）
   - `ShelfBatchPanels`（`BatchMetaEditPanel` 同屏实时联动 + `BatchCbzUpdatePanel` 协程提升至 `PixFoldSessionViewModel` + `BatchPackScreen`）
   - `SettingsScreen`（左分类导航右卡片 + 横屏自适应列数预览同步）+ `LicensesScreen`（左说明右单列 `LibrariesContainer` 限宽 `680dp`）+ `ShareLandingScreen`（左说明右归档列表）
   - 横屏 Roborazzi 快照与 `live_preview.py` `landscape` 预览目标

**验收口径**：
- 离线：`live_preview.py render landscape` 全部 `state=ok`；逐图目视确认手机横屏 `794×361dp` 与平板 `1024×640dp` 无溢出、无双描边、主动作始终可见、右栏网格列数合理。
- 真机（每次连设备重新授权）：`PJX110` 横屏 Release R8 实测工作台 3 Tab、S7 改书、首页待整理/书架/多选、批量重命名、活动中心、设置页，验证旋转切换无缝保留状态且零崩溃。
- 回归与闸门：新增双栏专属单测（`PixFoldTwoPane` 断点与宽度计算、右栏列数计算、关键页面 `794×361dp` & `1024×640dp` `StateRestoration` 与主按钮可达性）+ 变异验证 + 重录黄金图 + 五道闸门 `android/gate.sh --visual --no-build-cache --rerun-tasks` 全绿。

---

## 8. 留给实现者的决定（What's Left to the Builder）

- `SortAndPreviewPage` 与 `TriageSectionContent` 拆分左栏控制区与右栏列表的具体参数形式（优先选最简、不复制状态机的拆分方案，避免在 Composable 参数里塞难维护的双向 lambda）。
- `PixFoldTwoPane.kt` 内部是否抽离 `PixFoldPaneNavItem` 与 `PixFoldTwoPaneMetrics` 测试 helper，以及切换左栏导航时的过渡动画时长（沿用 `MotionScheme.expressive()` 即可）。
- 横屏 `live_preview.py` / Roborazzi 快照的具体文件名命名（遵循既有 `bench_landscape_*` 风格即可）。
- 书架在双栏下 `118.dp` 单卡最小估算宽度可在出图后按视觉呼吸感微调（区间 `112.dp..132.dp`）。
