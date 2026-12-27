# Live Update 全量接回与磁盘缓存策略 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 将图集工作台单卷打包、书架批量打包与工作流 C 批量更新元数据全部接回 `PackTaskService`（含页/条目级节流流体云实时活动与回跳当前页），并在设置页「存储」落地 2 项合并磁盘缓存策略开关 + 无重复副标题的手动清理。

**Architecture:** 领域层新增 `DiskCacheAutoClean`、`DiskCacheLimitPresets`、`DiskCachePolicy` 与 `LiveProgressThrottle` 纯函数；平台层新增 `DiskCacheManager` 统一管理 `shared_imports/` 与残留 `repack_stage/`，并扩展 `PackTaskBus` / `PackTaskService` 支持 `Pack` 与 `UpdateMetadata` 单槽互斥、连续进度节流通知与 `ResumeCurrentScreen` 回跳；UI 层保留无服务注入时的进程内回退以确保既有离线测试零破坏。

**Tech Stack:** Kotlin、Jetpack Compose（Material 3 Expressive `1.5.0-rc01`）、Android 16（`minSdk 36`）`NotificationCompat.ProgressStyle` / Live Updates、JUnit / Robolectric / Roborazzi。

**Spec:** `docs/superpowers/specs/2026-12-27-live-update-and-disk-cache-design.md`

## Global Constraints

- 分支：`d4/ui-redesign`（基于 `c728472`）；本轮严禁 `adb` 连真机、严禁 `git commit` / `git push`、严禁 `git checkout --`。
- 文案规范：所有新增/修改文案须同步写入 `values-zh/` 与 `values/`，lint `warningsAsErrors = true` 零告警。
- 命名与默认值：`diskCacheAutoClean = DiskCacheAutoClean.Hours24`（7 档：`Off` / `OnLaunch` / `Hours1` / `Hours6` / `Hours24` / `Days3` / `Days7`）；`diskCacheLimitMb = null`（6 档：`null` / `256` / `512` / `1024` / `2048` / `5120`）；手动清理副标题不含任何自动清理时长。
- 兼容约束：`PackTaskRequest`、`PackTaskState.Running/Settled`、`updateNotificationForTest`、`notifyFinal` 与 `stageSharedRequestToCache` 新增参数均提供默认值，保证既有调用与测试源码兼容。

## Review Focus

1. 冷启动分享与 `OnLaunch` 清理竞态：若 `batchId` 在协程内才赋值，冷启清理可能误删刚提交的分享批次 → 在 `ShareImportSessionController.submit` 内同步赋值并加单测（T2）。
2. 在途重打包暂存误删：`PackTaskBus.isRunning()` 为真时绝不能清 `repack_stage/` → `applyDiskCachePolicy` / `clearDiskCache` 尊重 `skipRepackStage` 并加单测（T2）。
3. 容量超限淘汰顺序与受保护项体积：受保护批次不可删但其体积须计入总占用以触发淘汰更旧批次 → `DiskCachePolicyTest` 钉住（T1）。
4. `Pack` 与 `UpdateMetadata` 并发写盘 + 终态重复记账：共用单槽互斥且 `consumeResultFor(ownerTag)` 仅返回一次 → `PackTaskServiceTest` / `CollectionWorkbenchDeliveryProgressTest` 钉住（T5 / T6）。
5. 通知回跳目标串线：`ResumeCurrentScreen` 通知绝不能带 `EXTRA_OPEN_LIBRARY_PACK = true`，否则把用户拉回已退役的旧 `LibraryRoute` → `PackTaskServiceTest` 钉住（T5）。

---

### Task 1: 磁盘缓存领域模型与纯策略决策 (`:domain`)

**Files:**
- Modify: `android/domain/src/main/kotlin/com/cyanix/pixfold/domain/settings/PixFoldSettings.kt`
- Create: `android/domain/src/main/kotlin/com/cyanix/pixfold/domain/settings/DiskCachePolicy.kt`
- Test: `android/domain/src/test/kotlin/com/cyanix/pixfold/domain/settings/DiskCachePolicyTest.kt`

**Interfaces:**
- Produces: `DiskCacheAutoClean(val maxAgeMillis: Long?)`、`DiskCacheLimitPresets.optionsMb`、`PixFoldSettings.diskCacheAutoClean`、`PixFoldSettings.diskCacheLimitMb`、`DiskCacheEntryKind`、`DiskCacheEntry`、`selectDiskCacheEntriesToDelete(...)`

- [ ] **Step 1:** 编写失败单测 `DiskCachePolicyTest`，覆盖 `Off`、`OnLaunch`（冷启 vs 非冷启）、5 个时长档位精确边界（`==` 保留 / `>` 删除）、`protectedIds` 保护且体积计入总额、`skipIds` 保护、旧到新 LRU 淘汰（同时间戳按 `id` 升序）及 `limitMb == null` 不限制。
- [ ] **Step 2:** 运行 `:domain:test` 确认编译/红测失败。
- [ ] **Step 3:** 在 `PixFoldSettings.kt` 新增 `DiskCacheAutoClean`、`DiskCacheLimitPresets` 与两字段；创建 `DiskCachePolicy.kt` 实现 `selectDiskCacheEntriesToDelete`。
- [ ] **Step 4:** 复跑 `:domain:test` 确认全绿。

### Task 2: `DiskCacheManager` 与分享入口竞态保护 (`:app`)

**Files:**
- Create: `android/app/src/main/kotlin/com/cyanix/pixfold/data/DiskCacheManager.kt`
- Modify: `android/app/src/main/kotlin/com/cyanix/pixfold/data/ShareIntentParser.kt`
- Modify: `android/app/src/main/kotlin/com/cyanix/pixfold/PixFoldShareAndProbe.kt`
- Modify: `android/app/src/main/kotlin/com/cyanix/pixfold/MainActivity.kt`
- Test: `android/app/src/test/kotlin/com/cyanix/pixfold/data/DiskCacheManagerTest.kt`

**Interfaces:**
- Consumes: `DiskCacheAutoClean`、`DiskCacheEntry`、`DiskCacheEntryKind`、`selectDiskCacheEntriesToDelete`
- Produces: `measureDiskCache(cacheDir)`、`clearDiskCache(cacheDir, protectedShareBatchIds, skipRepackStage)`、`applyDiskCachePolicy(...)`、`ShareImportSessionController.activeBatchId`

- [ ] **Step 1:** 编写失败单测 `DiskCacheManagerTest`，覆盖双目录（`shared_imports/` + `repack_stage/`）统计、`OnLaunch` 保护 `protectedShareBatchIds` 与 `skipRepackStage`、超限淘汰最旧项、`ShareImportSessionController.submit` 同步设置 `activeBatchId`。
- [ ] **Step 2:** 运行单测确认红测失败。
- [ ] **Step 3:** 创建 `DiskCacheManager.kt`（ID 前缀 `share:` / `repack:`），接入 `ShareIntentParser.kt`、`PixFoldShareAndProbe.kt` 与 `MainActivity.kt`。
- [ ] **Step 4:** 复跑 `DiskCacheManagerTest` 确认全绿。

### Task 3: 设置持久化 (`SharedPrefsSettingsStore`)

**Files:**
- Modify: `android/app/src/main/kotlin/com/cyanix/pixfold/data/SharedPrefsSettingsStore.kt`
- Test: `android/app/src/test/kotlin/com/cyanix/pixfold/data/SharedPrefsSettingsStoreTest.kt`

- [ ] **Step 1:** 在 `SharedPrefsSettingsStoreTest` 补齐两新字段样本与 `null` 删 key / 非法值 / 未知枚举回退断言。
- [ ] **Step 2:** 运行 `SharedPrefsSettingsStoreTest` 确认失败。
- [ ] **Step 3:** 在 `SharedPrefsSettingsStore.kt` 实现 `disk_cache_auto_clean` 与 `disk_cache_limit_mb` 读写。
- [ ] **Step 4:** 复跑 `SharedPrefsSettingsStoreTest` 确认全绿。

### Task 4: 设置页「存储」3 行 UI、双语资源与即时清理接线

**Files:**
- Modify: `android/app/src/main/res/values-zh/settings_strings.xml`
- Modify: `android/app/src/main/res/values/settings_strings.xml`
- Modify: `android/app/src/main/kotlin/com/cyanix/pixfold/ui/settings/SettingsScreen.kt`
- Modify: `android/app/src/main/kotlin/com/cyanix/pixfold/PixFoldApp.kt`
- Test: `android/app/src/test/kotlin/com/cyanix/pixfold/ui/settings/SettingsScreenTest.kt`

**Interfaces:**
- Produces: `TAG_SETTINGS_DISK_CACHE_AUTO_CLEAN`、`TAG_SETTINGS_DISK_CACHE_LIMIT`

- [ ] **Step 1:** 在 `SettingsScreenTest` 添加断言：3 行 tag 存在、手动清理副标题不含 `24h` / `24 小时` / `after 24h`、切换定时/上限触发 `onChange`、恢复默认复位为 `Hours24` 与 `null`。
- [ ] **Step 2:** 运行 `SettingsScreenTest` 确认失败。
- [ ] **Step 3:** 更新中英字符串资源、`SettingsScreen.kt` 存储分组 3 行以及 `PixFoldApp.kt` 冷启动与设置变更即时清理逻辑。
- [ ] **Step 4:** 复跑 `SettingsScreenTest` 确认全绿。

### Task 5: 连续进度节流、`PackTaskBus` 单槽互斥与 `PackTaskService` 扩展

**Files:**
- Create: `android/domain/src/main/kotlin/com/cyanix/pixfold/domain/task/LiveProgressThrottle.kt`
- Test: `android/domain/src/test/kotlin/com/cyanix/pixfold/domain/task/LiveProgressThrottleTest.kt`
- Modify: `android/app/src/main/res/values-zh/strings_pack_notify.xml`
- Modify: `android/app/src/main/res/values/strings_pack_notify.xml`
- Modify: `android/app/src/main/kotlin/com/cyanix/pixfold/data/task/PackTaskBus.kt`
- Modify: `android/app/src/main/kotlin/com/cyanix/pixfold/data/task/PackTaskService.kt`
- Test: `android/app/src/test/kotlin/com/cyanix/pixfold/data/task/PackTaskServiceTest.kt`

**Interfaces:**
- Produces: `computeContinuousFraction`、`shouldEmitLiveNotification`、`TaskNotificationTarget`、`ForegroundTaskKind`、`UpdateMetadataTaskRequest`、`PendingForegroundTask`、`PackTaskSettled.MetaUpdateDone`、`PackTaskBus.requestStartMetaUpdateToken`、`PackTaskBus.takePendingTask`、`PackTaskBus.publishMetaProgress`、`PackTaskBus.consumeResultFor`、`PackTaskService.enqueueMetaUpdate`

- [ ] **Step 1:** 先写 `LiveProgressThrottleTest` 失败用例与 `PackTaskServiceTest` 新增用例（单卷页级节流刷新百分比、`ResumeCurrentScreen` 不带 `EXTRA_OPEN_LIBRARY_PACK`、`Pack`/`UpdateMetadata` 互斥、`UpdateMetadata` 进度/取消通知、`consumeResultFor` 单次消费）。
- [ ] **Step 2:** 运行对应测试确认失败。
- [ ] **Step 3:** 实现 `LiveProgressThrottle.kt`、双语文案、`PackTaskBus.kt` 与 `PackTaskService.kt`。
- [ ] **Step 4:** 复跑 `:domain:test` 与 `PackTaskServiceTest` 确认全绿。

### Task 6: 三处新 UI 入口接入前台服务 Live Update

**Files:**
- Modify: `android/app/src/main/kotlin/com/cyanix/pixfold/ui/library/PackPreviewPage.kt`（定义 `ForegroundPackLauncher`）
- Modify: `android/app/src/main/kotlin/com/cyanix/pixfold/ui/bench/CollectionWorkbenchScreen.kt`
- Modify: `android/app/src/main/kotlin/com/cyanix/pixfold/ui/bench/CollectionWorkbenchDeliveryTab.kt`
- Modify: `android/app/src/main/kotlin/com/cyanix/pixfold/ui/bench/ShelfBatchPanels.kt`
- Modify: `android/app/src/main/kotlin/com/cyanix/pixfold/PixFoldBenchRoutes.kt`
- Modify: `android/app/src/main/kotlin/com/cyanix/pixfold/PixFoldSession.kt`
- Modify: `android/app/src/main/kotlin/com/cyanix/pixfold/PixFoldApp.kt`
- Modify: `android/app/src/main/kotlin/com/cyanix/pixfold/ui/bench/WorkspaceBenchScreen.kt`
- Test: `android/app/src/test/kotlin/com/cyanix/pixfold/ui/bench/CollectionWorkbenchDeliveryProgressTest.kt`
- Test: `android/app/src/test/kotlin/com/cyanix/pixfold/ui/bench/S4BatchOperationsTest.kt`

- [ ] **Step 1:** 在 `CollectionWorkbenchDeliveryProgressTest` 与 `S4BatchOperationsTest` 编写失败用例：验证单卷工作台、`BatchPackScreen` 与 `BatchCbzUpdateSessionController` 在注入前台入队器时走 `PackTaskBus` / `enqueue`、推进进度、支持取消、一次性消费终态与忙碌报错。
- [ ] **Step 2:** 运行相关测试确认失败。
- [ ] **Step 3:** 抽取 `CollectionWorkbenchDeliveryTab.kt` 公共打包启动逻辑并接入三处入口与 `PixFoldApp` / `PixFoldBenchRoutes`。
- [ ] **Step 4:** 复跑测试确认全绿。

### Task 7: 变异验证、五道闸门与离线出图

- [ ] **Step 1:** 按 `cp` 备份 + SHA-256 还原纪律完成 M1–M5 定向变异验证并全部击杀。
- [ ] **Step 2:** 经 Git Bash 运行 `android/gate.sh --visual --rerun-tasks`，校验 `gate-last.rc == 0`、`BUILD SUCCESSFUL`、零缓存命中、零 lint 告警、零黄金图漂移并解析 JUnit XML。
- [ ] **Step 3:** 更新 `SettingsShareCacheRenderTest.kt` 并渲染设置页「存储」分区双主题（及双栏）预览图，目视核验后写入 preview artifact。
- [ ] **Step 4:** 向用户汇报读数与预览图，请示外观确认、真机授权与提交决策。
