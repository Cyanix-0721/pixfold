# S8 分享导入加载态与 `singleTask` Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 为外部分享暂存导入补齐 M3E 模态进度弹窗、256 KiB 缓冲、会话级抗旋转控制器与 `MainActivity` `singleTask` 单任务栈收口。

**Architecture:** 在 `ShareIntentParser.kt` 输出带节流的 `ShareStagingProgress`；在 `PixFoldShareAndProbe.kt` 与 `PixFoldSession.kt` 以 `ShareImportSessionController` 接管复制协程与 `150ms` 防闪延迟；在 `ui/bench/ShareImportProgressDialog.kt` 复用 `PixFoldDialogShell` + `DialogBlurHost` 展示确定态/不确定态进度并支持取消清理；`MainActivity` 改为 `singleTask` 直接向会话控制器投递。

**Tech Stack:** Kotlin、Jetpack Compose、material3 `1.5.0-rc01` (M3E)、Coroutines、Roborazzi (`GraphicsMode.NATIVE`)

**Spec:** [`docs/superpowers/specs/2026-12-26-share-import-loading-design.md`](../specs/2026-12-26-share-import-loading-design.md)

## Global Constraints

- M3E 规范：复用 `PixFoldDialogShell` + `DialogBlurHost`，零 `RoundedCornerShape(` 于 `ui/bench/`。
- 触控目标 ≥ `48dp`、数字 `tnum`、零新增 Gradle 依赖、中英双语零缺失/零多余翻译（`warningsAsErrors = true`）。
- 遵循 `AGENTS.md` §7.4：先完成实现并出图预览给用户确认，再请求当次真机授权验证（含 `test/` / `test2/` 写盘 E2E），最后补齐单测、变异验证与全量五道闸门。
- 不触碰 `compose_stability.conf` `domain.bench` 列表；不执行 `git push`。

## Review Focus

1. **Provider 未上报文件大小（`SIZE <= 0` 或多文件中任一大小未知）**：`totalBytes` 必须置 `0L`，UI 退化为 `88dp` `ContainedLoadingIndicator` 且不叠加百分比文字。
2. **Provider 低报文件大小（`copiedBytes > totalBytes`）**：`fraction` 夹在 `[0f, 1f]`，展示的已复制字节夹在 `<= totalBytes`（绝不出现 `105%` 或 `5.00 GB / 4.73 GB`）。
3. **复制中途取消**：中断读取循环、`batchDir` 与未完成文件被彻底删除，且不向工作台或落地页导航。
4. **复制中途旋转屏幕 / Activity 重建**：`ShareImportSessionController` 存活在 `PixFoldSession`，IO 持续推进且完成后将 `completedPlan` 投递给新 Activity 正常跳页。
5. **连续快速发起第二次分享**：旧代际协程被取消，其 `finally` 不得覆盖新代际的 `staging` / `showDialog` / `progress` 状态。

---

### Task 1: 暂存管线进度回调与 256 KiB 缓冲

**Files:**
- Modify: `android/app/src/main/kotlin/com/cyanix/pixfold/data/ShareIntentParser.kt`

- [x] **Step 1:** 提升 `COPY_BUFFER_BYTES = 256 * 1024`，新增 `PROGRESS_EMIT_MIN_BYTES = 2L * 1024L * 1024L` 与 `PROGRESS_EMIT_MIN_NANOS = 60_000_000L`。
- [x] **Step 2:** 新增 `@Immutable data class ShareStagingProgress`（含 `fraction: Float?`）。
- [x] **Step 3:** 为 `stageSharedRequestToCache` 增加末尾默认参数 `onProgress: (ShareStagingProgress) -> Unit = {}`，预查 `OpenableMeta` 汇总 `totalBytes`，在首文件开始、节流阈值与完成时回调，取消/异常时确保删除 `batchDir`。

### Task 2: 会话级控制器与 `MainActivity` `singleTask`

**Files:**
- Modify: `android/app/src/main/kotlin/com/cyanix/pixfold/PixFoldShareAndProbe.kt`
- Modify: `android/app/src/main/kotlin/com/cyanix/pixfold/PixFoldSession.kt`
- Modify: `android/app/src/main/kotlin/com/cyanix/pixfold/MainActivity.kt`
- Modify: `android/app/src/main/AndroidManifest.xml`

- [x] **Step 1:** 实现 `ShareImportSessionController`（`generation`、`AtomicBoolean`、`150ms` 防闪、`submit`/`cancel`/`consumeCompletedPlan`/`close`）。
- [x] **Step 2:** 在 `PixFoldSession` 挂载并随 `close()` 释放。
- [x] **Step 3:** `ShareImportLaunchedEffect` 改由 `incomingShare` 投递控制器，并消费 `incomingSharePlan ?: completedPlan` 执行导航。
- [x] **Step 4:** `AndroidManifest.xml` 将 `MainActivity` 改为 `android:launchMode="singleTask"`；`MainActivity` 直接向 `sessionViewModel.session.shareImportController.submit(...)` 投递并清理 Intent extras。

### Task 3: 双语资源与 `ShareImportProgressDialog`

**Files:**
- Modify: `android/app/src/main/res/values-zh/strings_bench.xml`
- Modify: `android/app/src/main/res/values/strings_bench.xml`
- Modify: `android/app/src/main/kotlin/com/cyanix/pixfold/ui/bench/ShareImportScreen.kt`
- Create: `android/app/src/main/kotlin/com/cyanix/pixfold/ui/bench/ShareImportProgressDialog.kt`
- Modify: `android/app/src/main/kotlin/com/cyanix/pixfold/PixFoldApp.kt`

- [x] **Step 1:** 补齐 6 组中英双语 `share_progress_*` 字符串。
- [x] **Step 2:** 将 `ShareImportScreen.kt` 的 `formatBytesCompact` 改为 `internal`。
- [x] **Step 3:** 新建 `ShareImportProgressDialog.kt`（确定态 `CircularWavyProgressIndicator` + `%` + `copied/total`；不确定态 `88dp` `ContainedLoadingIndicator` + `copied`；居中 tonal `取消` 按钮）。
- [x] **Step 4:** 在 `PixFoldApp.kt` 的 `DialogBlurHost` 内按 `showDialog && progress != null` 挂载弹窗。

### Task 4: 离线视觉预览与 lint（§7.4 前置）

**Files:**
- Modify: `android/app/src/test/kotlin/com/cyanix/pixfold/ui/bench/S8ShareImportRenderTest.kt`

- [x] **Step 1:** 新增确定态与不确定态 × 纯黑/浅色 4 张弹窗渲染入口。
- [x] **Step 2:** 跑 `gate.sh :app:lintDebug` 与 `recordRoborazziDebug`（验证 XML 全部执行且 0 失败）。
- [x] **Step 3:** 自检全部 4 张 PNG 并生成预览报告 artifact，交由用户确认外观并授予当次真机授权。

### Task 5: 真机核对（含 `test/` 与 `test2/` 写盘 E2E）

- [x] 装新包复测 MiXplorer 4.73 GiB `.cbz` 冷/热分享进度弹窗、取消清理、单任务栈（`singleTask`）与复制中旋转保活。
- [x] 按用户已授权范围执行 `test/` / `test2/` 写盘级 E2E（重命名/撤销/冷启、保留源打包、S7 删页原地覆盖重打包、S4 批量更新元数据、S8 SAF 导出；过程中捕获并修复 `#r7-4` 与 `#r7-5`）。

### Task 6: 回归单测、变异验证、五道闸门与收尾提交

- [x] 补齐 `Review Focus` 全部 5 条用例及弹窗 UI/无障碍测试（`S8ShareImportLoadingTest` 7/7 + `SafPackPlatformOfflineTest` 9/9 + `BookEditStateTest` 8/8）。
- [x] 逐条执行定向变异验证并确认击杀（`M1`–`M5` 5/5 KILLED + SHA-256 还原校验）。
- [x] 跑 `gate.sh --visual --rerun-tasks`（`RC=0`，`:app` `1608` / `:domain` `1166`，`0 failures / 0 errors`）与 `:app:assembleRelease --rerun-tasks`（`RC=0`）全绿。
- [x] 回写台账与清单并提交（`ea08b1e`，未推送），提交后通过 `betterleaks --redact` 扫描。
