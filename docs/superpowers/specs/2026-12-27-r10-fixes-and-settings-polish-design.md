# r10 真机缺陷修复与设置页打磨设计规格

> 日期：2026-12-27 · 状态：已获用户拍板（方案 A + 缓存开关收口 + 电池优化方式 1 + 24dp 猫耳书通知图标）

## 1. 背景与意图

r10 真机核对（PJX110 / `192.168.8.3:4444`）验证通过 `#r9-1`、`#r8-3`、`#r8-7` 与 Live Update 升格后，新检出 3 处实质缺陷（`#r10-5` P0 空包静默成功、`#r10-1` 分享返回设置后手动清理 0 释放、`#r10-3` 工作流 C 进度停在 `0%` 与旧 `4102` 并存）及 2 处观察项（`#r10-2` 无 `.cbz` 后缀、`#r10-4` 检查→写入进度回落与进度条视觉偏灰）。用户同轮拍板：

1. **磁盘缓存策略收口**：本地工具不挂后台，且进程重启后旧 `shared_imports/` 无法重开，去掉 `1h / 6h / 24h / 3 天 / 7 天` 档位，改为「打开时自动清理缓存」开/关（默认开）+ 保留「缓存大小上限」6 档 + 手动清理。
2. **后台保活入口**：在设置页「行为」分区末尾增加「忽略电池优化」（方式 1：声明 `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`，按需一键弹窗并自动回退应用详情页）与「后台保活指南（Don't Kill My App）」（按 `Build.MANUFACTURER` 直达对应厂商页）。
3. **r10 方案 A**：一次性修复 `#r10-5` + `#r10-1` + `#r10-3` + `#r10-2` + `#r10-4`。
4. **通知栏小图标**：将原 `download` 箭头 `ic_pack_progress.xml` 替换为紧裁至 `24×24dp` 的单色纯白猫耳书剪影（源自 `ic_launcher_monochrome.xml`）。

## 2. 目标与非目标

### 目标
- 杜绝未加载页的归档经 `BatchPackScreen` 静默打出 419 B 空 CBZ（P0）。
- 退出分享工作台进入设置后手动「清理临时缓存」能准确释放非在途暂存并真实反映剩余字节。
- 工作流 C 批量更新元数据通知正确显示条目级进度，且启动新任务时清除旧 `4102` 终态通知。
- 输出文件名规划/冲突检查/预览统一自动补齐 `.cbz` 后缀。
- 单本打包通知使用两阶段单调进度（检查 `0–30%` / 写入 `30–100%`）并给 `ProgressStyle.Segment` 显式设色（绝不调 `setColorized(true)`）。
- 磁盘缓存策略收敛为 `cleanCacheOnLaunch: Boolean = true`（平滑迁移旧 key `disk_cache_auto_clean`）+ `diskCacheLimitMb: Int? = null`。
- 设置页「行为」分区新增实时刷新状态的电池优化入口与 DKMA 厂商指南跳转。
- `ic_pack_progress.xml` 改为 24dp 单色纯白猫耳书剪影，满足 Lint `VectorPath`。

### 非目标
- 不新增 `WorkManager` 周期后台任务，不引入持久化缩略图磁盘缓存。
- 不改动 `appearanceSection` / `languageSection` 与任何 `src/test/snapshots/` 黄金图。
- 不新增 `POST_NOTIFICATIONS` 或首次启动弹窗打扰（电池优化仅由用户主动点击触发）。

## 3. 方案选型（Approaches）

| 决策项 | 候选方案 | 结论与理由 |
| --- | --- | --- |
| 磁盘缓存自动清理 | A. 保留 7 档时间间隔<br>B. 「打开时自动清理」布尔开关 + 6 档大小上限 | **选 B**：懒清理模型下时间间隔只会留存重启后打不开的死垃圾 |
| 忽略电池优化 | 1. 声明权限弹原生一键窗 + 详情页兜底<br>2. 零权限跳系统设置 | **选 1**：自用 / GitHub Release 体验最优，`tools:ignore="BatteryLife"` 显式记录 |
| 通知进度条色 | 1. `builder.setColorized(true)`<br>2. `ProgressStyle.Segment.setColor(...)` | **选 2**：`setColorized(true)` 会破坏 Live Update 升格硬条件 8 |
| 通知栏图标 | 1. 通用书本/压缩包图标<br>2. 24dp 单色猫耳书剪影 | **选 2**：与 PixFold 桌面主题化图标同源，高辨识度 |

## 4. 核心契约

1. **`cleanCacheOnLaunch: Boolean = true`**：替代 `DiskCacheAutoClean`。`SharedPrefsSettingsStore` 读取新 key `clean_cache_on_launch`；缺失时迁移旧 key `disk_cache_auto_clean`（`"Off"` → `false`，其余 → `true`）；写入时保存新布尔 key 并移除旧 key。`selectDiskCacheEntriesToDelete` 移除 `nowEpochMillis` 与 `maxAgeMillis`。
2. **`BackgroundKeepAlive`（`:domain`）**：`dontKillMyAppUrlFor(manufacturer: String): String` 与 `dontKillMyAppVendorLabel(manufacturer: String): String?` 映射 `OnePlus / OPPO / Xiaomi / Redmi / Samsung / Huawei / Honor / vivo / realme / Nothing / Google`，未知厂商回退 `https://dontkillmyapp.com/` 与 `null`。
3. **`#r10-5`**：
   - `PackRunner.writeOne`：若 `cbzPlan.pages.isEmpty()`，在开流前立即返回 `PackRunOutcome.Failed("该卷没有可打包的图片页")`。
   - `BatchPackRouteContent`：注入 `collections` 与 `resolvedArchiveIndexProbe`，进入页面时对选中的归档触发 `archiveProbeLoader.probeSingle(...)`，通过 `mergeProbedArchivePagesForBatchPack` 将探测到的页列表合并入 `targetVolumes`；存在未探测完成的归档时 `probingArchives = true`，禁用 `确认打包`。
4. **`#r10-1`**：
   - `CollectionWorkbenchRoute` 的 `onBack` 在 `backStack` 不含 `ShareImportRoute` 时同步清理 `activeSharePlan = null` 与 `shareVolumesById = emptyMap()`。
   - `resolveProtectedShareBatchIds(staging, activeBatchId, activeSharePlan, hasShareRouteOnBackStack)` 仅在 `staging` 时保护 `activeBatchId`，仅在 `hasShareRouteOnBackStack` 时保护 `activeSharePlan` 批次。
   - `SettingsScreen` 手动清理完成后不硬编码把 `currentCacheStats` 置零，而按真实剩余统计更新。
5. **`#r10-2`**：`normalizeCbzFileName(raw: String): String`（空白返回 `""`，已含 `.cbz` 忽略大小写原样保留，否则补 `.cbz`），接入 `buildPackagePlans`、`refreshOutputExistsForName`、`LibraryReconcile`、`CollectionWorkbenchState`、`PackPreviewPage`、`SafVolumeProbeSession.exists`。输入框本身不强行改写光标文本。
6. **`#r10-3` & `#r10-4`**：
   - `buildBatchCbzUpdateSheet` 为 `plan.entryCount` 填入 `probedById[volume.id]?.pages?.size`（>0）或回退 `volume.pageCount`。
   - `PackTaskService` 启动 `runPackTask` / `runMetaUpdateTask` 时先 `notifications.cancel(FINAL_NOTIFICATION_ID)`。
   - `computeTwoPhaseVolumeFraction` 将单卷 `Checking` 映射到 `0..0.30`、`Writing` 映射到 `0.30..1.0`；多卷连续按 `(processed + stageFraction) / total`。
   - `OngoingProgressNotification` 给 `ProgressStyle.Segment(100)` 显式设置 `system_accent1_300`（异常回退 `0xFF7B93FF`），**不**调用 `setColorized(true)`。
7. **`ic_pack_progress.xml`**：`24dp × 24dp`，纯白 `#FFFFFFFF` + `evenOdd` 猫耳书剪影，紧裁缩放并简化细碎星芒/微点，单条 `pathData < 800` 字符。

## 5. 验收要求

- 全部新增/变更逻辑遵循红→绿 TDD，并过定向变异 M9–M14（全部 `KILLED` + SHA-256 还原）。
- 离线重渲染存储区、行为区（已忽略/受限）与 24dp 猫耳书通知图标预览，目视通过（`AGENTS.md` §7.4）。
- 全量五道闸门 `android/gate.sh --visual --rerun-tasks`：`gate-last.rc == 0`、`FROM-CACHE == 0`、零 lint 告警（无 `BatteryLife` / `UnusedResources` / `ExtraTranslation` / `VectorPath`）、零黄金图漂移。
- 完成后请求用户当次 `192.168.8.3:4444` 真机授权做 r11 复测（补采通道 2 + 全部修复项验证）。


## r11 追补：Live Update 方案 A、`#r11-1`/`#r11-2` 与保活行收短

> 依据：PJX110 r11 实拍核验 + 用户裁决（不加通知栏取消按钮、收短竖屏「后台保活指南」、其余按方案 A 推荐执行）。

1. **方案 A 通知信息层级（大字标题 = 当前目标文件名，次行 = 动作 + 卷/页进度 + 百分比）**：
   - `onPageChecked` / `onPageWritten` 透传 `volumeIndex`，取 `request.plans.getOrNull(volumeIndex)?.outputDisplay`；工作流 C 透传 `entry.plan.targetDisplayName`；启动准备通知优先取首项目标文件名，缺省回退 `pack_notify_title` / `meta_update_notify_title`。
   - 超长文件名经领域函数 `abbreviateNotificationFileName(raw, maxChars = 24)` 做首尾中间省略（保留末尾 `.cbz`）。
   - 单卷省略 `0/1`，多卷改为 1-based `currentVolumeIndexOneBased(done, total)`（如 `2/5`）；单卷全部成功时完成通知正文显示 `已保存：<文件名>` / `已更新：<文件名>`，多卷保留 `task_done_summary`。
   - **明确不加**通知栏 `addAction` 取消按钮（防下拉误触）。
2. **`#r11-1` 双态进度条**：`OngoingProgressNotification` 改为 `.setStyledByProgress(true)`（r11 实拍证实 `false` 会使 ColorOS 16 把整段 `Segment(100)` 静态染成纯粉，无法区分 `11%` / `45%` / `100%`），仍保留单段着色且绝不调 `setColorized(true)`。
3. **`#r11-2` 应用内弹窗口径一致**：`PackProgressDialog` 中心百分比改用 `computeTwoPhaseVolumeFraction`（检查 `0..30%`、写入 `30..100%`），缺页数据时回退 `progress.percent`。
4. **设置页竖屏保活指南收短为单行**：标题改为 `后台保活指南` / `Background keep-alive guide`，`Don't Kill My App` 移入副标题。

## 2027-01-02 追补：忽略电池优化回退页调整

- `BatteryOptimizationHelper.openBatteryOptimizationRequest` 保持未忽略时优先发起一键忽略弹窗（`ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` + `package:` URI）。
- 已忽略或一键弹窗不可用时，优先跳转**系统电池优化设置页**（`Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS`，不带 data URI，避免部分 ROM 抛 `ActivityNotFoundException`）；原应用详情页（`ACTION_APPLICATION_DETAILS_SETTINGS`）降为次级兜底，全失败仍弹 Toast。
