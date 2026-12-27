# r10 真机缺陷修复与设置页打磨 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 完成用户拍板的缓存开关收口、忽略电池优化（方式 1）+ Don't Kill My App、24dp 猫耳书单色通知图标，以及 r10 检出的全部 5 项缺陷与观察项（`#r10-5`/`#r10-1`/`#r10-3`/`#r10-2`/`#r10-4`）。

**Architecture:** 领域层纯函数收口策略与校验（`DiskCachePolicy`、`BackgroundKeepAlive`、`PackRunner` 0 页拒写、`normalizeCbzFileName`、`computeTwoPhaseVolumeFraction`），`app` 层薄接平台权限与 Intent（`BatteryOptimizationHelper`）、Compose 路由生命周期（`PixFoldApp`、`PixFoldBenchRoutes`）与通知样式（`OngoingProgressNotification`、`PackTaskService`、`ic_pack_progress.xml`）。

**Tech Stack:** Kotlin, Jetpack Compose, Material 3 Expressive (`material3 1.5.0-rc01`), Robolectric (SDK 36 / NATIVE), Roborazzi, Android Lint (`warningsAsErrors = true`).

**Spec:** `docs/superpowers/specs/2026-12-27-r10-fixes-and-settings-polish-design.md`

## Global Constraints

- 严禁改动 `appearanceSection` / `languageSection` 与任何 `android/app/src/test/snapshots/` 黄金图（绝不 `--record` 覆盖）。
- `values/settings_strings.xml` 与 `values-zh/settings_strings.xml` 严格成对增删，避免 `UnusedResources` / `ExtraTranslation`。
- `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` 必须在清单声明处标 `tools:ignore="BatteryLife"`，Helper 方法标 `@SuppressLint("BatteryLife")`，且仅用户主动点击时触发。
- `OngoingProgressNotification` 严禁调用 `builder.setColorized(true)`（硬条件 8）；只给 `ProgressStyle.Segment` 设色。
- `ic_pack_progress.xml` 单条 `pathData` 严格 `< 800` 字符（Lint `VectorPath`），纯白 `#FFFFFFFF` + `evenOdd`。
- 未获当次授权严禁连 `adb`；未经用户确认严禁 `git commit` / `git push`；变异还原一律用 `cp` + SHA-256，绝不用 `git checkout --`。

## Review Focus

1. 旧版 `SharedPreferences` 已写入 `disk_cache_auto_clean = "Off"` 或 `"Hours24"` 时升级读取 `cleanCacheOnLaunch` 应平滑迁移（`"Off"` → `false`，其余 → `true`），且保存后移除旧 key。
2. 分享多本/散图后退出回首页再到「设置 → 存储」，手动清理不得再被残留的 `activeSharePlan` 锁死，且若确实有在途 `staging` 批次返回 `0` 释放时 UI 不得虚报清零。
3. 书架批量打包选中未打开过的归档时，探测未完成前 `确认打包` 禁用；即使绕过 UI 传入 0 页卷，`PackRunner` 必须在开流前返回 `Failed` 且零字节写入。
4. 用户在 `CBZ 文件名` 输入 `"998810"`（无后缀）且目标目录已存在 `"998810.cbz"` 时，冲突探测应命中 `outputExists = true` 且 `Rename` 策略输出 `"998810 (1).cbz"`。
5. `PackTaskService` 启动新任务前旧 `4102` 终态通知必须取消；单卷 `Checking 1599/1599` 切 `Writing 145/1599` 时进度百分比必须单调递增（`30%` → `36%`）。

---

### Task 1: 磁盘缓存策略收口为「打开时自动清理缓存」开关

**Files:**
- Modify: `android/domain/src/main/kotlin/com/cyanix/pixfold/domain/settings/PixFoldSettings.kt`
- Modify: `android/domain/src/main/kotlin/com/cyanix/pixfold/domain/settings/DiskCachePolicy.kt`
- Modify: `android/app/src/main/kotlin/com/cyanix/pixfold/data/SharedPrefsSettingsStore.kt`
- Modify: `android/app/src/main/kotlin/com/cyanix/pixfold/data/DiskCacheManager.kt`
- Modify: `android/app/src/main/kotlin/com/cyanix/pixfold/data/ShareIntentParser.kt`
- Modify: `android/app/src/main/kotlin/com/cyanix/pixfold/PixFoldShareAndProbe.kt`
- Modify: `android/app/src/main/kotlin/com/cyanix/pixfold/PixFoldApp.kt`
- Modify: `android/app/src/main/kotlin/com/cyanix/pixfold/ui/settings/SettingsScreen.kt`
- Modify: `android/app/src/main/res/values/settings_strings.xml`
- Modify: `android/app/src/main/res/values-zh/settings_strings.xml`
- Test: `android/domain/src/test/kotlin/com/cyanix/pixfold/domain/settings/DiskCachePolicyTest.kt`, `android/app/src/test/kotlin/com/cyanix/pixfold/data/SharedPrefsSettingsStoreTest.kt`, `android/app/src/test/kotlin/com/cyanix/pixfold/data/DiskCacheManagerTest.kt`, `android/app/src/test/kotlin/com/cyanix/pixfold/ui/settings/SettingsScreenTest.kt`

- [ ] **Step 1: 更新上述测试为 `cleanOnLaunch: Boolean` / `cleanCacheOnLaunch: Boolean = true` 与旧 key 迁移断言，运行确认 RED**
- [ ] **Step 2: 移除 `DiskCacheAutoClean` 与 7 条 `cache_clean_*` 资源，切换领域层、`app` 数据层与 `SettingsScreen` 存储区第 0 行为 `SwitchRow`**
- [ ] **Step 3: 跑 `:domain:test` 与相关 `:app:testDebugUnitTest` 确认 GREEN**

### Task 2: 行为区新增「忽略电池优化（方式 1）」与「Don't Kill My App」

**Files:**
- Create: `android/domain/src/main/kotlin/com/cyanix/pixfold/domain/settings/BackgroundKeepAlive.kt`
- Create: `android/app/src/main/kotlin/com/cyanix/pixfold/ui/settings/BatteryOptimizationHelper.kt`
- Create: `android/app/src/main/res/drawable/ic_bolt.xml`, `android/app/src/main/res/drawable/ic_open_in_new.xml`
- Modify: `android/app/src/main/AndroidManifest.xml`
- Modify: `android/app/src/main/kotlin/com/cyanix/pixfold/ui/settings/SettingsScreen.kt`
- Modify: `android/app/src/main/res/values/settings_strings.xml`, `android/app/src/main/res/values-zh/settings_strings.xml`
- Test: `android/domain/src/test/kotlin/com/cyanix/pixfold/domain/settings/BackgroundKeepAliveTest.kt`, `android/app/src/test/kotlin/com/cyanix/pixfold/ui/settings/SettingsScreenTest.kt`

- [ ] **Step 1: 新增 `BackgroundKeepAliveTest` 与 `SettingsScreenTest` 电池优化/DKMA 用例，运行确认 RED**
- [ ] **Step 2: 实现厂商 URL 映射、电池优化权限声明与 Helper（含 `ON_RESUME` 状态刷新与详情页回退）、2 枚图标、双语字符串及 `behaviorSection` 第 2–3 行**
- [ ] **Step 3: 跑相关单测确认 GREEN**

### Task 3: 修复 `#r10-5`（空归档打包）、`#r10-1`（清理保护态泄漏）、`#r10-2`（自动补 `.cbz`）

**Files:**
- Modify: `android/domain/src/main/kotlin/com/cyanix/pixfold/domain/pack/PackRunner.kt`
- Modify: `android/domain/src/main/kotlin/com/cyanix/pixfold/domain/comic/MetaEdit.kt`
- Modify: `android/domain/src/main/kotlin/com/cyanix/pixfold/domain/plan/PackagePlan.kt`
- Modify: `android/domain/src/main/kotlin/com/cyanix/pixfold/domain/library/LibraryReconcile.kt`
- Modify: `android/domain/src/main/kotlin/com/cyanix/pixfold/domain/bench/CollectionWorkbenchState.kt`
- Modify: `android/app/src/main/kotlin/com/cyanix/pixfold/data/saf/SafPackPlatform.kt`
- Modify: `android/app/src/main/kotlin/com/cyanix/pixfold/ui/library/PackPreviewPage.kt`
- Modify: `android/app/src/main/kotlin/com/cyanix/pixfold/ui/bench/ShelfBatchPanels.kt`
- Modify: `android/app/src/main/kotlin/com/cyanix/pixfold/PixFoldBenchRoutes.kt`
- Modify: `android/app/src/main/kotlin/com/cyanix/pixfold/PixFoldApp.kt`
- Modify: `android/app/src/main/kotlin/com/cyanix/pixfold/ui/settings/SettingsScreen.kt`
- Test: `PackRunnerTest.kt`, `S4BatchOperationsTest.kt`, `SettingsScreenTest.kt`, `PackagePlanTest.kt` / `CollectionWorkbenchStateTest.kt`

- [ ] **Step 1: 为 0 页拒写、归档合并与探测禁用、退出分享后保护集合清空与真实释放 UI 更新、`normalizeCbzFileName`（含同名冲突与 Rename）写失败测试确认 RED**
- [ ] **Step 2: 实施 `#r10-5`、`#r10-1`、`#r10-2` 最小实现**
- [ ] **Step 3: 跑相关 `:domain:test` 与 `:app:testDebugUnitTest` 确认 GREEN**

### Task 4: 修复 `#r10-3`（工作流 C 条目进度 + 清旧 `4102`）、`#r10-4`（两阶段单调进度 + ProgressStyle 显式着色）与 24dp 猫耳书图标

**Files:**
- Modify: `android/domain/src/main/kotlin/com/cyanix/pixfold/domain/bench/ShelfBatchState.kt`
- Modify: `android/domain/src/main/kotlin/com/cyanix/pixfold/domain/task/LiveProgressThrottle.kt`
- Modify: `android/app/src/main/kotlin/com/cyanix/pixfold/data/task/PackTaskService.kt`
- Modify: `android/app/src/main/kotlin/com/cyanix/pixfold/data/task/OngoingProgressNotification.kt`
- Modify: `android/app/src/main/kotlin/com/cyanix/pixfold/PixFoldBenchRoutes.kt`
- Modify: `android/app/src/main/res/drawable/ic_pack_progress.xml`
- Test: `ShelfBatchStateTest.kt`, `LiveProgressThrottleTest.kt`, `PackTaskServiceTest.kt`, `OngoingProgressNotificationTest.kt`

- [ ] **Step 1: 新增 `entryCount` 填充、启动清 `4102`、两阶段单调进度、`Segment.color != 0` 与 `isNotColorized()` 断言确认 RED**
- [ ] **Step 2: 实施上述修改与 24dp 猫耳书纯白 `evenOdd` 单色矢量图标（`pathData < 800`）**
- [ ] **Step 3: 跑相关测试确认 GREEN**

### Task 5: 离线出图目视核验（`AGENTS.md` §7.4）

- [ ] **Step 1: 扩展 `SettingsShareCacheRenderTest.kt` 覆盖存储区新开关、行为区（受限/已忽略）与 24dp/48dp 猫耳书通知图标对比预览**
- [ ] **Step 2: 用 `:app:recordRoborazziDebug -Dpixfold.preview.outDir=...` 渲染并 `read_file` 目视检查全部 PNG，写入 `r10_polish_preview.md`**

### Task 6: 定向变异 M9–M14 与全量五道闸门

- [ ] **Step 1: 运行 `scratch/run_mutations_r10.py` 验证 M9–M14 全部 `KILLED` 且 SHA-256 还原**
- [ ] **Step 2: 运行 `android/gate.sh --visual --rerun-tasks` 并解析 `gate-last.rc`、`FROM-CACHE`、`UP-TO-DATE` 与 JUnit XML 总数**
- [ ] **Step 3: 汇总汇报改动、预览链接、实证读数并请示用户目视确认及 r11 真机复测授权**


## r11 追补：Live Update 方案 A、`#r11-1`/`#r11-2` 与保活行收短

1. **TDD 红→绿**：
   - `LiveProgressThrottleTest` 增 `abbreviateNotificationFileName` 与 `currentVolumeIndexOneBased` 断言；
   - `OngoingProgressNotificationTest` 断言 `EXTRA_STYLED_BY_PROGRESS == true` 且 `actions` 为空；
   - `PackTaskServiceTest` 断言方案 A 标题/正文、1-based 多卷、单卷去 `0/1`、中间省略、单卷完成文件名与无取消按钮；
   - `PackProgressDialogTest` 与 `CollectionWorkbenchDeliveryProgressTest` 同步两阶段百分比（`41%`、`30% -> 36%`、`7% -> 65%`）。
2. **离线出图**：`SettingsShareCacheRenderTest` 更新模拟方案 A 展开卡片与单行保活标题，渲染至独立预览目录并目视核验。
3. **变异与闸门**：M15（破坏文件名中间省略）、M16（退回 0-based）、M17（回退 `setStyledByProgress(false)`）3/3 击杀并 SHA-256 还原，全量五道闸门 `gate.sh --visual --rerun-tasks` 绿灯。
4. **收尾**：待用户确认预览并授权 r12 真机快验后同步 `docs/INDEX.md`、提交（不推送）并跑 `betterleaks --redact`。
