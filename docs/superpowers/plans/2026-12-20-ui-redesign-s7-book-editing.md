# S7 改书（页面替换 / 添加 / 删除与重打包） —— 实施计划

> **分支**：`d4/ui-redesign`（基线 S6 `542147d`）
> **规格依据**：[`docs/superpowers/specs/2026-12-15-d4a-d5-ui-redesign-design.md`](../specs/2026-12-15-d4a-d5-ui-redesign-design.md) §4.4
> **状态**：**已离线收口**（含 6 张 r2 离线截图目视检查、`BookEditStateTest` 7/7、`S7BookEditTest` 6/6 与 M1/M2 变异验证，待真机核对）

## 目标

1. **领域层（`BookEditState.kt`）**：`PageBadgeKind`（`None`/`Added`/`Replaced`）、`ReplaceMatchMode`（`ByPageOrder`/`ByTrailingNumber`）、`AddPagePlacement`（`AfterSelection`/`AtEnd`/`ByNaturalName`）、`BookEditDraft` 及 `applyReplacePairs`/`applyAddPages`/`applyDeletePages`/`applyBookEditToVolume`（同步 `pages` 与 `pageOrder`）。
2. **平台层（`SafPackPlatform.kt`）**：`SafPageBytes` 支持 `ArchiveEntryUri` 读取归档内图片字节流，支撑已打包 CBZ/ZIP 改书后重打包。
3. **UI（`BookEditPanels.kt` + `CollectionWorkbenchScreen.kt`）**：
   - `BookEditPagesPanel`（4 列缩略图 + `新增`/`替换` 角标 + `只看已改的` 筛选 + 底部差异摘要与 `去交付重打包`）；
   - `ReplacePagesSheet`（双模式匹配 + `旧 → 新` 双缩略图 + 手动调整候选/保留原页）；
   - `AddPagesSheet`（3 种插入位置 + `全部页码将按新顺序重新编号为 001…` 提示）；
   - 交付页 `CbzDeliverySummaryCard` 展示 `已改页：N 张（+A 新增 · R 替换 · -D 删除）`。
4. **顺带修复**：
   - 目视检查与单测共同发现 `applyBookEditToVolume` 未同步 `pageOrder` 导致交付页误报页序不一致与空页打包漏拦，已修复并补强断言；
   - 将 `CollectionWorkbenchScreen.kt` 中 22 处连续 `remember(collection?.id)` 收口为单一 `val colId = collection?.id` 并抽出 `baseBookPagesOf`，消除 Kotlin FIR DFA OOM（编译时间从 8m+/OOM 降至 ~14s）。
