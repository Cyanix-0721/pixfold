# Live Update 全量接回与磁盘缓存策略设计

- **日期**：2026-12-27
- **分支**：`d4/ui-redesign`（基于提交 `c728472`）
- **状态**：用户已批准（回复「可以」），待实施与真机复核

## 1. 背景与根因

1. **Live Update（Android 16 实时活动 / ColorOS 流体云）失效根因**
   - S1–S8 UI 重构后，唯一调用 `PackTaskService.enqueue(...)` 的入口只剩已退役的旧三步页 [LibrarySteps.kt](../../../android/app/src/main/kotlin/com/cyanix/pixfold/ui/library/LibrarySteps.kt)。
   - 新界面的图集工作台单卷打包（`CollectionWorkbenchScreen`）、书架批量打包（`BatchPackScreen`）与工作流 C 批量更新元数据（`BatchCbzUpdateSessionController`）均在页面协程内直接执行，全程未启动前台服务 `PackTaskService`，因此从未发出带 `setRequestPromotedOngoing(true)` + `ProgressStyle` 的 `pack_task_live` 通知。
   - 连带缺口：① `PackTaskService` 仅在整卷完成（`onProgress`）时调 `updateNotification`，单本 4.73 GiB 打包时流体云胶囊会停在 `0%`；② `openAppIntent()` 固定带 `EXTRA_OPEN_LIBRARY_PACK = true`，会把用户拉回已退役的旧 `LibraryRoute`。
2. **磁盘缓存策略现状**
   - Coil 磁盘缓存已关闭（`CachePolicy.DISABLED`），实际落盘目录只有 `cacheDir/shared_imports/`（硬编码 24h 清理、无容量上限）与异常中断可能残留的 `cacheDir/repack_stage/`。
   - 设置页「存储」分组此前仅有一行手动清理按钮，且副标题重复显示「24 小时自动清理」。

## 2. 目标、非目标与反目标

- **目标**
  1. 工作台单卷打包、书架批量打包、工作流 C 批量更新元数据在真实 SAF 写盘时统一经 `PackTaskService` 执行，发出 `pack_task_live` 实时活动与 `task_done` 完成通知，且共享单槽互斥。
  2. `PackTaskService` 对 `onPageChecked` / `onPageWritten` 与工作流 C 的 `onEntryWritten` 按 `250ms` 或 `2%` 节流刷新连续进度，点通知回到当前任务页。
  3. 设置页「存储」分组落地 2 个合并多选开关 + 1 行无重复副标题的手动清理：
     - **自动清理缓存**：`关闭` / `打开软件时` / `1 小时` / `6 小时` / `24 小时`（默认）/ `3 天` / `7 天`。
     - **缓存大小上限**：`不限制`（`null`，默认）/ `256 MB` / `512 MB` / `1 GB` / `2 GB` / `5 GB`。
     - **清理临时缓存**：副标题仅展示当前文件数与字节数（空态 `暂无临时缓存`），不再重复时长。
- **非目标**
  - 不改动内存缩略图 LRU 预算（继续按堆 12.5% 自动估算）。
  - 本轮不排查 `#r9-1`（4.73 GiB Zip64 归档 225 页不可读）。
- **反目标**
  - 绝不在页面协程里伪造通知而绕开前台服务（切后台会被系统杀进程并留下半成品）。
  - 冷启动外部分享时绝不误删当次正在导入的批次；打包/重写运行中绝不误删在途 `repack_stage/`。

## 3. 方案对比与选型

| 模块 | 选型（已批准） | 放弃方案与理由 |
| --- | --- | --- |
| Live Update | **方案 A：统一复用 `PackTaskService` + `PackTaskBus`**（扩充 `UpdateMetadata` 请求、连续进度节流、`ResumeCurrentScreen` 回跳；离线单测无服务注入时保留进程内回退） | 仅在页面协程发通知：切后台易被系统回收导致半成品 CBZ |
| 缓存设置 | **方案 A：2 个多选 `ChoiceRow` + 1 行 `ActionRow`**（`DiskCacheAutoClean` 合并「打开软件时」与定时档位；`DiskCacheLimitPresets` 合并「不限制」与容量档位） | 拆成 4 行（两个独立 `Switch` + 两个 `ChoiceRow`）：信息冗余且「启动清理」与「定时清理」语义重叠 |

## 4. 设置页「存储」分区结构

```text
存储
┌──────────────────────────────────────────────────────────┐
│ [图标] 自动清理缓存                             24 小时 ▾ │
├──────────────────────────────────────────────────────────┤
│ [图标] 缓存大小上限                              不限制 ▾ │
├──────────────────────────────────────────────────────────┤
│ [图标] 清理临时缓存                                       │
│        3 个文件（5.4 KB）  （空时：暂无临时缓存）          │
└──────────────────────────────────────────────────────────┘
```

## 5. 边界守卫（Review Focus）

1. **冷启动分享竞态**：`ShareImportSessionController.submit` 在进入协程前同步生成并写入 `activeBatchId`，确保冷启动 `OnLaunch` 清理不会误删当次新导入的分享批次。
2. **在途 `repack_stage/` 保护**：`PackTaskBus.isRunning()` 为真时，冷启动、设置变更与手动清理均传 `skipRepackStage = true`。
3. **超限淘汰计入受保护体积**：计算是否超出 `limitMb` 时计入受保护与跳过条目体积，优先按 `lastModifiedMillis` 升序（同时间戳按 `id` 升序）淘汰历史可删项。
4. **单槽互斥与防重复记账**：`Pack` 与 `UpdateMetadata` 共用 `PackTaskBus` 单槽互斥；UI 通过 `consumeResultFor(ownerTag)` 原子消费终态，避免旋转/重组重复写入活动历史。
5. **回跳目标隔离**：新入口使用 `TaskNotificationTarget.ResumeCurrentScreen`（不带 `EXTRA_OPEN_LIBRARY_PACK`），旧 `LibrarySteps` 测试路径继续保留 `LegacyLibrary`。

## 6. 留给实施与验证的口径

- `shared_imports/` 与 `repack_stage/` 目录各自前缀 `share:` / `repack:` 防止同名冲突。
- 所有新增/修改文案同步写入 `values-zh/` 与 `values/`，lint 保持零告警。
- 完成后按 `AGENTS.md` §7.4 先跑全量五道闸门并输出设置页「存储」分区离线预览图，待用户目视确认外观后再单独申请真机授权。
