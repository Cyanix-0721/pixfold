# r7 遗留打磨（`#r7-1` / `#r7-3`）、真机既有缺陷连修（`#r13-1` / `#r13-2`）、分支清理与最新 Release R8 核对 · 设计规格

- **日期**：2026-12-27（2026-12-29 扩围连修 `#r13-1` / `#r13-2`）
- **分支**：`d4/r7-polish-and-r8-check`（基于 `dev @ 0ea8305`）
- **状态**：已完成全量离线与真机验收并合回 `dev`（`874db04`）

## 1. 意图与范围

收口 `d4/ui-redesign` 合回 `dev` 后遗留的收尾小尾巴：

1. **`#r7-1`（P2 视觉）**：报告页（`RenameReportPage` / `ExecutionReportPage`）弹出 `ActivityCompletionSnackbar` 时不再短暂压住底部操作栏 `PageActionBar`。
2. **`#r7-3`（UX 文案）**：S7 改书筛选 chip 文案与筛选口径对齐，点选后列表为空时给出明确说明。
3. **验收清单补勾**：在 `docs/notes/2026-12-25-d4-ui-redesign-device-checklist.md` 中补勾已随 r10–r12 闭环的 `#r9-1`、两条 r9 次要观察与本轮 `#r7-1` / `#r7-3`。
4. **本地分支清理**：删除已合入的 4 个历史并行 `swarm-*` 分支。
5. **最新 Release R8 验证**：跑通全量五道闸门与 `gate.sh :app:assembleRelease --rerun-tasks`，核对 `mapping.txt` 关键符号保留情况。
6. **`#r13-1`（r13 真机检出，用户拍板选项 2 连修）**：S7 改书配置变更（竖横屏旋转）丢失 `bookEditDraft` / `bookEditChangedOnly` / `bookEditSelectedIds`（且竖屏 `WorkbenchPagesTabContent` 未透传 `bookEditChangedOnly`）。
7. **`#r13-2`（r13 真机检出，用户拍板选项 2 连修）**：新文件名与原文件名完全一致且无冲突时，`buildRenamePlan` 原先标成 `OpStatus.Ok`，导致计划页显示「将执行 N」并在执行期误调 `DocumentsContract.renameDocument`。

**非目标**：不改动 `BookEditDraft` 数据模型；不改写历史 `docs/phases/` 留痕；不在未获当次授权时触碰真机；不发版合入 `main`。

## 2. 方案选型（Approaches）

### 2.1 `#r7-1` Snackbar 避让底栏

- **选用：动态底栏高度注册表（`BottomBarInsetRegistry`）+ 方案 B（`AdaptiveSnackbarLayout` 自适应单/双行与去噪文案）**
  - 新增 `@Stable class BottomBarInsetRegistry` + `LocalBottomBarInsetRegistry`，在 `PixFoldApp` 根提供；
  - `PageActionBar` 通过 `onSizeChanged` 上报实测像素高度、经 `DisposableEffect` 离屏注销；
  - `ActivityCompletionSnackbar` 按 `if (bottomBarHeight > 0.dp) bottomBarHeight + 12.dp else 16.dp` 动态抬升底部间距；
  - 抽离通用 `AdaptiveSnackbarLayout`（单次测量 + `maxIntrinsicWidth` 判断），放得下紧凑单行、放不下切 M3 `actionOnNewLine`（上行最多 2 行完整文案 + 下行右对齐按钮），并全成功时省略「失败 0」（全跳过时显「已跳过 %2$d」）。
  - **优点**：精确适应 `1.3×` 字体缩放、多行 `extraContent` 与横/竖屏；无底栏页面自动保持贴底 `16.dp`；中文全成功单行零截断、英文/长操作名/含失败自动折行零截断。
- **淘汰方案**：
  - 固定 `padding(bottom = 80.dp)`：在 `1.3×` 或带 `extraContent` 两行说明时仍会压住底栏，无底栏页面则平白悬空。
  - Snackbar 移到顶部：遮挡顶栏返回/动作按钮且偏离 Material 交互习惯。

### 2.2 `#r7-3` S7 改书筛选口径、空态与按钮矩阵重构（方案 A）

- **选用：精确文案 + 筛选空态说明 + 竖/横屏统一 3 行 M3E 按钮矩阵**
  - `book_edit_filter_changed` 改为 **`新增/替换 (%1$d)`** / **`Added/Replaced (%1$d)`**，与 `draft.editedOnlyPages` 口径一致（删除页数仍由底栏 `-N 删` 承接）。
  - 选中筛选且 `shownEntries.isEmpty()` 时，在网格槽位居中渲染提示：`draft.deletedCount > 0` 显示精简文案 **`仅删除 %1$d 页，无新增或替换`**（英文区分 `one`/`other`：`%1$d page(s) deleted · none added or replaced`），`361dp` 竖屏稳落单行；否则显示「暂无新增或替换的页面」。
  - `BookEditControlsSection` 重构为竖/横屏统一的 3 行等宽对齐 M3E 矩阵（零 `FlowRow`、零裸 `TextButton`、所有按钮 ≥48dp）：
    1. **编辑动作行**：3 等分纯图标 `FilledTonalButton`（官方 Material Symbols Rounded 矢量 `ic_add_photo_alternate` | `ic_swap_horiz` | `ic_delete`，外层 `Box(Modifier.weight(1f))` + `TooltipBox` 长按提示 + `contentDescription`；删除键启用态使用 `errorContainer` / `onErrorContainer` tonal 填充，禁用态自动继承 M3 默认灰化透明度并与替换一致）。
    2. **筛选行**：M3E Connected Toggle `FilledTonalToggleButton`（`全部` 34% | `新增/替换 (N)` 66%）。
    3. **会话控制行**：2 等分对称 `OutlinedButton`（`还原改动` 无改动置灰不跳动 | `完成编辑`）；竖屏第 3 行下方保留单行静态选中/提示行。
  - **横屏矮高 S7 聚焦态（方案 1）**：真机横屏顶部存在 `40.0dp` 状态栏（实际可用高 `321.1dp`）。`isCompactHeight` 且处于 S7 改书时收起左栏 `页面 / 信息 / 交付` 分段条与分割线（回收 `69dp`），并在 `R13PolishRenderTest` / `R13PolishGeometryTest` 补齐 `WindowInsets(left = 40.dp, top = 40.dp)`，确保三行按钮与底栏一屏完整直出、退出改书即恢复分段条。
- **淘汰方案**：
  - 将已删页保留在列表作为灰态占位卡：会牵动 `BookEditDraft` 页序索引、多选与替换边界，改动面过大。

### 2.3 `#r13-1` S7 改书跨配置变更保态

- **根因**：`CollectionWorkbenchScreen` 仅 `bookEditMode` 用了 `rememberSaveable`；`bookEditDraft` / `bookEditChangedOnly` / `bookEditSelectedIds` 均为普通 `remember`，且竖屏 `WorkbenchPagesTabContent` 未接入 `bookEditChangedOnly`。
- **方案**：沿用 `PixFoldSession.workbenchEndpoints` 同款模式，在 `PixFoldSession` 新增 `bookEditDrafts: Map<String, BookEditDraft>`（避免塞入 `Bundle` 1MB 上限），提供 `bookEditDraftFor` / `setBookEditDraft` / `clearBookEditDraft` / `clearShareBookEditDrafts`，在工作区刷新时裁剪失效键、切换工作区时仅清非 `share:` 草稿、`resetWorkflowSessions` 时全清；`bookEditChangedOnly` 与 `bookEditSelectedIds` 改用 `rememberSaveable`（`BookEditStringSetSaver`），竖屏 `WorkbenchPagesTabContent` 补接透传。

### 2.4 `#r13-2` 同名无变动项标 `OpStatus.Unchanged`

- **方案**：`OpStatus` 新增三态成员 `Unchanged(TextKey.OpStatusUnchanged)`（英文 `Unchanged` / 中文 `保持原样`），`RenameOp.isSkipped` 保持仅代表冲突跳过（避免影响 `NamingPage` / `BatchRenameState` / `IssueFilterRow`）；`RenameOp` 新增 `isUnchanged` 与 `willExecute`；`buildRenamePlan` 先判 `hasConflict`，无冲突且 `finalName == image.fileName` 时标 `OpStatus.Unchanged`（`reason = null`）。
- **一致性**：`LibraryRenamePlan` 暴露 `conflictSkipped` / `unchanged` / `skipped` / `runnable`；`OperationPlan` 与 `RenameExecution` 将 `Unchanged` 标为 `ExecOutcome.Skipped` + `TextKey.OpStatusUnchanged` 且零 SAF 调用；`PlanHeader` 新增 `hasConflictSkips` 避免无冲突跳过误显红色警告；`RenamePlanPage` 对 `Unchanged` 行渲染中性「保持原样」胶囊、`IssueFilterRow` 计数取 `conflictSkipped`；确认弹窗 `domain_rename_summary` 去掉「冲突」误标（改为 `跳过 %2$d 项` / `%2$d skipped`），`ExecutionReportPage` 新增 `isReportIssue()` 将 `OpStatusUnchanged` 排除出「仅问题」。

## 3. 约束与验收

- 严格遵守 `AGENTS.md` §7.4：先出离线预览图供用户确认外观，再进入补测/变异、4 张既有黄金图重录、五道闸门与 Release R8 核对。
- UI 仅用 Material 3 语义角色与双语资源，lint 必须 `0` 错误 / `0` 告警。
- `BottomBarInsetRegistry.bottomInsetPx` 必须使用 `mutableIntStateOf(0)`（规避 `AutoboxingStateCreation`）。
- 4 个 `swarm-*` 分支均已通过人工比对（尖端对应内容已合入 `dev`），本轮直接清理本地分支。
