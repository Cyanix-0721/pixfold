# S8 分享导入加载态与 `singleTask` 收口设计规格

> **日期**：2026-12-26  
> **状态**：已实现并通过离线预览、真机复核（含 `test/` / `test2/` 写盘 E2E 与 `#r7-4`/`#r7-5` P0 顺手修复）、5/5 变异、五道闸门与 Release R8（已提交 `ea08b1e`，未推送）  
> **分支**：`d4/ui-redesign`

## 1. 意图与背景

r6 真机验收（PJX110 / Android 16，经 MiXplorer 分享 `4.73 GiB` `.cbz`）暴露了两项 P1 体验与生命周期问题：

- **#r6-2（用户实报）**：`PixFoldShareAndProbe.kt` 在 `Dispatchers.IO` 调用 `stageSharedRequestToCache()`（原 `32 KiB` 缓冲）将外部 `content://` 流完整拷入 `cacheDir/shared_imports/<batchId>/` 后才跳转工作台，大文件期间（约 6–10 秒）首页/当前页无任何加载反馈；且 `pendingShareRequest` 挂在 `MainActivity` 且消费时即清空 Intent extras，复制途中旋转屏幕会取消协程并丢失本次分享。
- **#r6-1**：`AndroidManifest.xml` 原声明 `android:launchMode="singleTop"`，而 Android 16 / ColorOS `intentresolver`（`mCallingUid=10069`）发送 `flg=0x1b0800c3`（含 `FLAG_ACTIVITY_NEW_TASK | FLAG_ACTIVITY_MULTIPLE_TASK`、`mScenario=1` 自由小窗 `Rect(182, 323 - 1446, 2570)`），热启动分享时在原有 `Task #66970` 之外新建了第二个 `Task #66973` 与重复 `MainActivity`。

## 2. 目标、非目标与约束

### 目标
1. 分享文件暂存期间提供清晰的 M3E 模态进度弹窗（支持确定态百分比 + 字节进度、未知大小不确定态、`取消`并清理半成品目录）。
2. 将暂存缓冲从 `32 KiB` 提升至 `256 KiB` 以降低大文件 syscall 开销。
3. 将分享导入状态与协程生命周期上移至 `PixFoldSession.shareImportController`，避免复制途中旋转/重建丢失本次分享。
4. 将 `MainActivity` 改为 `android:launchMode="singleTask"`，收口热启动分享双任务栈。
5. 增加 `150ms` 防闪延迟，极小文件秒完时不闪烁弹窗。

### 非目标
- 不改变「复制至应用缓存再只读探测」的 SAF 权限安全模型（不依赖一次性 `FLAG_GRANT_READ_URI_PERMISSION`）。
- 不新增任何 Gradle 依赖；不触碰 `domain/bench` 的 `compose_stability.conf` 白名单（`ShareStagingProgress` 放 `data/` 并标 `@Immutable`）。
- 不在未获用户确认预览图与当次真机授权前连接设备。

### 约束
- 遵循 `material3 1.5.0-rc01` M3E 视觉规范：复用 `PixFoldDialogShell` + `DialogBlurHost`（`12dp` 背景模糊与压暗）。
- `ui/bench/` 禁止出现 `RoundedCornerShape(`（由 `HygieneAndShapeTokensTest` 守卫）。
- 触控目标 ≥ `48dp`、动态数字启用 `tnum`、中英双语字符串零缺失/零多余翻译（`warningsAsErrors = true`）。
- `minSdk = 36` / `compileSdk = 37`。

## 3. 方案比选（Approaches）

| 方案 | 做法 | 取舍 |
| --- | --- | --- |
| **方案 A（已选）** | 复用全站 `PixFoldDialogShell` + `DialogBlurHost` 模态进度弹窗。已知总大小用 `CircularWavyProgressIndicator` + `%` + `已复制 / 总大小`；未知总大小退化为 `88dp` `ContainedLoadingIndicator` + 已复制字节数；提供 `取消` 按钮。 | 冷/热启动体验一致、与打包/更新元数据进度弹窗语言统一、12dp 模糊防误触底层按钮。 |
| 方案 B | 独立全屏过渡页（收到分享立即推入 `ShareImportRoute` 加载态，复制完毕替换栈顶进工作台）。 | 不露出底层页面，但热启动会打断原页面上下文且与全站进度弹窗风格割裂。 |

## 4. 详细设计

### 4.1 进度模型与暂存管线（`data/ShareIntentParser.kt`）
- `COPY_BUFFER_BYTES`：`32 * 1024` → `256 * 1024`。
- 节流常量：`PROGRESS_EMIT_MIN_BYTES = 2 MiB`、`PROGRESS_EMIT_MIN_NANOS = 60ms`（外加文件开始与完成时刻必报）。
- `@Immutable data class ShareStagingProgress(sourceAppLabel, currentFileIndex, totalFiles, currentFileName, copiedBytes, totalBytes)`，提供 `val fraction: Float?`（`totalBytes > 0L` 时夹在 `[0f, 1f]`，否则 `null`）。
- `stageSharedRequestToCache(...)` 末尾追加默认参数 `onProgress: (ShareStagingProgress) -> Unit = {}`（兼容既有调用）。预查所有非私有 URI 的 `OpenableMeta`，仅当所有 URI 均上报 `sizeBytes > 0L` 时汇总 `totalBytes`，否则传 `0L` 进入不确定态。取消时（`isCancelled()` 或 `CancellationException`）一律删掉整个 `batchDir`。

### 4.2 会话级控制器（`PixFoldShareAndProbe.kt` + `PixFoldSession.kt`）
- 新增 `@Stable class ShareImportSessionController(scope, ioDispatcher, dialogDelayMillis = 150L, stager = ::stageSharedRequestToCache)`，挂载于 `PixFoldSession.shareImportController`，并在 `PixFoldSession.close()` 中释放。
- 持 Compose 状态：`staging`、`showDialog`、`cancelling`、`progress`、`completedPlan`。
- 以 `generation: Long` + `AtomicBoolean` 隔离连续分享：新请求立即取消旧任务并递增代数，旧任务 `finally` 仅在 `generation == myGen` 时收尾，绝不误清新任务状态。
- `MainActivity` 改为 `launchMode="singleTask"`，移除 `pendingShareRequest`，在 `consumeShareIntent` 中直接调用 `sessionViewModel.session.shareImportController.submit(...)` 并立即 `clearShareIntentExtras`。
- `ShareImportLaunchedEffect` 兼容测试注入的 `incomingShare` / `incomingSharePlan`，并在 `completedPlan` 就绪后清理旧 `share:*` 路由、直达目标工作台或落地页，随后调用 `consumeCompletedPlan`。

### 4.3 模态进度弹窗（`ui/bench/ShareImportProgressDialog.kt`）
- 复用 `PixFoldDialogShell(dismissOnOutside = false, tag = TAG_SHARE_PROGRESS_DIALOG)`（自动接入 `DialogBlurHost`）。
- 确定态（`fraction != null`）：居中 `96.dp` `CircularWavyProgressIndicator` + 中心百分比（`titleMediumEmphasized.withTnum()`）+ 下方 `已复制 / 总大小`（`copiedBytes.coerceAtMost(totalBytes)` 防 provider 虚报超 100%）。
- 不确定态（`fraction == null`）：居中 `88.dp` `ContainedLoadingIndicator`（不叠字遮挡形变几何）+ 下方 `已复制 %1$s`（`copiedBytes > 0L` 时显示）。
- 副标题：来源应用名 / 多文件序号 `第 i / N 个` + 当前文件名（`maxLines = 2`、`MiddleEllipsis`、`LineBreak.Heading`）。
- 底部按钮：`FilledTonalButton`（`ButtonDefaults.shapes()`，`min 120×48dp`）居中「取消」，取消中切换标题为「正在取消导入…」并禁用按钮。
- 复用 `ShareImportScreen.kt` 中的 `formatBytesCompact`（改为 `internal`）。
