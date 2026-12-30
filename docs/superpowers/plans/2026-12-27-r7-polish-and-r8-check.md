# r7 遗留打磨（`#r7-1` / `#r7-3`）、分支清理与最新 Release R8 核对 · 实施计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 修复报告页 Snackbar 压底栏（`#r7-1`）与 S7 改书筛选口径歧义/空白（`#r7-3`），清理 4 个历史 `swarm-*` 分支，补勾验收清单并验证最新 `dev` Release R8 构建。

**Architecture:** 在 `PageActionBar.kt` 提供轻量 `BottomBarInsetRegistry`（`mutableIntStateOf` + `CompositionLocal`）并在 `PixFoldApp` 根挂载，供 `ActivityCompletionSnackbar` 动态抬升；在 `BookEditPanels.kt` 与双语 `strings_bench.xml` 收齐筛选 chip 文案与居中空态提示。

**Tech Stack:** Kotlin、Jetpack Compose、Material 3 Expressive (`1.5.0-rc01`)、Roborazzi / Robolectric SDK 36、Gradle + R8。

**Spec:** [`docs/superpowers/specs/2026-12-27-r7-polish-and-r8-check-design.md`](../specs/2026-12-27-r7-polish-and-r8-check-design.md)

## Global Constraints

- 严格遵守 `AGENTS.md` §7.4：Phase 1 仅改实现 + 渲染 6 张离线预览图给用户目视确认，不提前重录黄金图或提交。
- 不修改 `BookEditDraft` 领域模型、不修改 `android/app/src/test/snapshots/`（Phase 2 确认后再按受影响清单重录）。
- 所有新增字符串同时提供英文 `values/` 与中文 `values-zh/`，使用 `plurals` 处理英文单复数，保持 lint 零告警。
- 本轮不连 `adb`（如需真机复核须另获当次授权），不执行 `git push`。

## Review Focus

1. `PageActionBar` 离开组合树时必须通过 `DisposableEffect` 注销 token，使 `bottomInsetPx` 归零，无底栏页面 Snackbar 回到贴底 `16.dp`。
2. `PageActionBar` 含 `extraContent` 多行说明且在 `1.3×` 字体缩放下，`ActivityCompletionSnackbar` 底部间距必须随实测高度动态抬升，零重叠。
3. S7 改书仅删除页（`addedCount == 0 && replacedCount == 0 && deletedCount > 0`）并点选筛选时，不能呈现空白网格，应明确提示已删除页数。
4. S7 改书无任何改动（`deletedCount == 0`）并点选筛选时，应提示「暂无新增或替换的页面」，而非「仅删除了 0 页」。
5. 英文 `book_edit_filter_empty_deleted_only` 必须区分 `one`（`1 page`）与 `other`（`2 pages`），且 `lintDebug` 零 warning / 零 error。

---

### Phase 1：分支清理、实现与离线预览出图

- [ ] **Task 1：开分支并删除 4 个历史 `swarm-*` 分支**
  - 从 `dev` 开 `d4/r7-polish-and-r8-check`，删除 `swarm-base-auditor-38dd6621`、`swarm-bench-refactor-06c587dc`、`swarm-domain-rust-qa-bc460fb5`、`swarm-visual-preview-a34c141b`。
- [ ] **Task 2：实现 `#r7-1` 动态底栏高度避让**
  - Modify: `android/app/src/main/kotlin/com/cyanix/pixfold/ui/components/PageActionBar.kt`（新增 `BottomBarInsetRegistry`、`LocalBottomBarInsetRegistry`、在 `PageActionBar` 挂载 `DisposableEffect` 与 `onSizeChanged`）。
  - Modify: `android/app/src/main/kotlin/com/cyanix/pixfold/PixFoldApp.kt`（根部 `remember { BottomBarInsetRegistry() }` 并经 `CompositionLocalProvider` 提供）。
  - Modify: `android/app/src/main/kotlin/com/cyanix/pixfold/PixFoldBenchRoutes.kt`（`ActivityCompletionSnackbar` 按实测 `bottomInsetPx` 动态计算底部间距）。
- [ ] **Task 3：实现 `#r7-3` S7 筛选文案与空态说明**
  - Modify: `android/app/src/main/res/values-zh/strings_bench.xml`、`android/app/src/main/res/values/strings_bench.xml`。
  - Modify: `android/app/src/main/kotlin/com/cyanix/pixfold/ui/bench/BookEditPanels.kt`（新增 `TAG_BOOK_EDIT_FILTER_EMPTY` 与筛选空态 `Box`）。
- [ ] **Task 4：门控离线预览出图与目视自检**
  - Create: `android/app/src/test/kotlin/com/cyanix/pixfold/ui/bench/R13PolishRenderTest.kt`（`LivePreviewConfig.outDirOrNull()` 门控，输出 6 张 PNG）。
  - Run: `run-gradle.bat :app:recordRoborazziDebug --tests com.cyanix.pixfold.ui.bench.R13PolishRenderTest -Dpixfold.preview.outDir=build/r13-preview`
  - 逐张目视核对并输出 `r13_polish_preview.md` 给用户确认。

### Phase 2：补测、变异验证、黄金图重录、五道闸门与 Release R8 核对（用户确认外观后执行）

- [x] **Task 5：补齐 `#r7-1` / `#r7-3` / S7 图标化聚焦态 / `#r13-2` 配套文案单测并完成变异验证**
  - 覆盖 Review Focus 1–5、方案 B Snackbar 单/双行/全跳过、`#r13-2` 计划页与报告页排除 `OpStatusUnchanged`、确认弹窗去「冲突」文案，以及 S7 图标化 3 行矩阵对齐/无障碍描述/禁用态/筛选切换与横屏 `40dp` 状态栏聚焦态（退出恢复分段条），落于独立 `@GraphicsMode(NATIVE)` 类 `R13PolishGeometryTest.kt`（`14/14` 绿）。
  - 执行变异 M1–M12（含 M9 禁用横屏聚焦态、M11 报告页重新计入无变动项、M12 清空删除键 `contentDescription`），`12/12 KILLED` 且 SHA-256 逐字节还原。
- [x] **Task 5.5：离线 TDD 连修 `#r13-1` 与 `#r13-2`，并落地用户拍板的方案 B、精简文案、S7 图标化（`errorContainer` 删除键）与横屏 `40dp` 状态栏聚焦态**
  - `#r13-2`：红测（`RenameLibraryPlanTest` / `RenameExecutionTest` 2 failed）→ 绿测（`:domain:test` `1196/1196`）；真机复核发现并顺手修复确认弹窗「冲突」误标与报告页「仅问题」计入 `OpStatusUnchanged`。
  - `#r13-1`：红测（`PixFoldSessionViewModelTest` 1 failed at reconstruction）→ 绿测（`PixFoldSessionViewModelTest` `6/6`）；同步补齐竖屏 `WorkbenchPagesTabContent` 的 `bookEditChangedOnly` 透传。
  - S7 第 1 行改为官方 Material Symbols Rounded 矢量图标按钮（外层 `Box(weight(1f))` + `TooltipBox`，删除键采用 `errorContainer` / `onErrorContainer`），横屏矮高进入 S7 改书收起分段条；`r13_polish_preview.md`（14 张双主题 PNG）已获用户确认「可以」。
- [x] **Task 6：重录受影响黄金图、跑五道闸门与 Release R8 验证**
  - 仅重录受 S7 改动影响的 4 张黄金图（`bench_s7_book_edit_pages_{light,pure_black}.png`、`landscape_phone_book_edit_pages_{light,pure_black}.png`）并目视确认。
  - `gate.sh --visual --rerun-tasks`：`gate-last.rc=0`、`BUILD SUCCESSFUL in 2m 36s`、`67/67 executed`、lint `0`、`:domain` `85` 文件 `1196/0/0`、`:app` `183` 文件 `1679/0/0`（`54` 门控跳过）、Roborazzi `0` 漂移。
  - `gate.sh :app:assembleRelease --rerun-tasks`：`gate-last.rc=0`、`BUILD SUCCESSFUL in 1m 7s`、`55/55 executed`；已签名 `app-release-debugsigned.apk`（`6,283,377 B`）；`mapping.txt`（`84,736,097 B`）`18/18` Nav3 `*Route`、`24/24` 显式 `proguard-rules.pro` keep 类（含 `6/6` `Stored*` DTO + Companion/serializer、JNI/Spill/异常类）及 `PixFoldSessionViewModel -> h92` 的 `<init>(android.app.Application)` 均保留。
- [x] **Task 7：真机复验、补勾验收清单、同步文档并提交前收口**
  - 首轮 r13 真机核验确认竖屏 S7、`#r7-3`、`#r13-1` 双向旋转、`#r13-2` 零写盘计划与 `#r7-1` 方案 B Snackbar 通过，抓出横屏 `40dp` 状态栏挤出第 3 行与 2 处 `#r13-2` 小文案（已于 Phase A/B 修复）。
  - 2026-12-30 PJX110 Release R8（`6,283,377 B`）二次零写盘复验全通：S7 图标化 3 键（`48.0dp`、`errorContainer` 删除键与禁用态一致）、横屏 `40dp` 状态栏聚焦态（`TABS_FOUND=[]`、第 3 行距底栏留白 `39.1dp`、退出恢复分段条）、`#r13-2` 确认弹窗（`· 将重命名 0 项（跳过 16 项）`）与报告页（`仅问题（0）`、点击显 `没有需要注意的项`）、Snackbar 零重叠；`TARGET_SHA_IDENTICAL`、`crash=0`、临时产物 `0`。
  - 已补勾 `docs/notes/2026-12-25-d4-ui-redesign-device-checklist.md`、更新 `docs/INDEX.md`（第四层 + 历轮台账），已提交 `874db04`、通过 `betterleaks --redact` 并合回 `dev`。
