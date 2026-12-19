# S4 实施计划：多系列批处理（书架多选 + 批量操作条）

> **状态**：进行中（2026-12-19，分支 `d4/ui-redesign`，基线 `8cdc398`；按 `AGENTS.md` §7.4 先实现并出 8 张双主题预览图供目视确认，确认后再补全 UI 单测与四道闸门）
> **设计权威**：[`docs/superpowers/specs/2026-12-15-d4a-d5-ui-redesign-design.md`](../specs/2026-12-15-d4a-d5-ui-redesign-design.md) §4.2 / §4.8 / §6 S4
> **产品权威**：[`docs/product/HANDBOOK.md`](../../product/HANDBOOK.md)
> **前置状态**：S0 静态稿确认；S1（`79cb7e5`）、S2（`d5d6c6b`）、S3（`8cdc398`）均已离线收口提交（待用户后续真机核对）。

## 1. 用户已拍板裁决（2026-12-19）

1. **多选触发方式（方案 A）**：长按书架卡片直接进入多选并选中该卡（系列头右侧提供 `全选本系列` / `取消本系列`）；非多选态单卡快捷菜单改由卡片右上角独立溢出按钮触发。
2. **底部批量操作条范围（方案 A）**：严格按规格 §4.8 提供三类平权动作 **`批量设置`**、**`批量打包`**、**`更新元数据`**（不含批量删除源文件；次级溢出菜单提供非破坏性的 `退回待整理`）。

## 2. 不可违背的红线

- **算法不动**：严禁修改 `domain/sort`、`domain/naming`、`domain/pack`、`domain/comic`。
- **模块边界**：`domain/` 零 `android.*` 导入（`AdapterBoundaryTest`）。
- **零 Emoji**：`app/src/main` 零 emoji（`EmojiFreeSourceTest`）。
- **文案契约**：`values/` 与 `values-zh/` 键名、类型与占位符编号/顺序逐位一致，零 unused resources（`TranslationCoverageTest` + `:app:lintDebug` `warningsAsErrors = true`）。
- **形状与主题**：仅用 `MaterialTheme.shapes`；纯黑 `1.dp` 描边；触控 ≥48dp；一屏最多一个 Filled 主按钮（同级平权动作统一用同款 `FilledTonalButton`）。
- **稳定性配置**：`compose_stability.conf` 仅列不可变值类。
- **真机与提交**：不连真机、不 `git push`；S4 先出图确认，不抢跑全量提交。

## 3. 分层落点

### 3.1 领域层（`android/domain/`，纯 Kotlin TDD）

- 新建 `domain/bench/ShelfBatchState.kt` 与 `ShelfBatchStateTest.kt`：
  - 多选操作：`toggleShelfSelection`、`isSeriesFullySelected`、`toggleSeriesSelection`、`reconcileShelfSelection`、`restoreSelectedCollectionsToTriage`。
  - 批量能力摘要：`ShelfBatchCapabilities`、`summarizeShelfBatchCapabilities`。
  - 批量设置修订单：`BatchMetaDraft`、`BatchMetaRowDiff`、`BatchMetaVolumeRevision`、`BatchMetaRevisionSheet`、`buildBatchMetaRevisionSheet`（复用既有 `batchApply`；临时置 `included = true` 执行后还原原 `included` 标志，确保书架多选的未勾选卷也能正确参与批量设置并统计例外与撞车冲突）。
  - 批量更新 CBZ 元数据修订单：`BatchCbzFieldChange`、`BatchCbzVolumeDiff`、`BatchCbzUpdateSheet`、`buildBatchCbzUpdateSheet`（复用 `ComicInfo.build` 与 `CbzMetaUpdatePlan`）。

### 3.2 UI 层与路由接线（`android/app/`）

- `res/values/strings_bench.xml` 与 `res/values-zh/strings_bench.xml`：1:1 对称新增 S4 双语文案键。
- 新建 `ui/bench/ShelfBatchPanels.kt`：
  - `BatchMetaEditPanel`（分组编辑态 ⇄ 批量修改确认单，复用 `ic_chevron_right` 旋 90° 展开按本明细）。
  - `BatchCbzUpdatePanel`（修订单 + 不可撤销提示 + 执行进度/取消 + 结果与失败重试）。
- 改造 `ui/bench/WorkspaceBenchScreen.kt`：书架多选顶栏、系列头 `全选本系列 / 取消本系列`、卡片方案 A（长按多选 + 右上角 48dp 溢出菜单 / 勾选圆点）、底部 `ShelfBatchActionBar`（3 枚统一 `FilledTonalButton` + 次级 `退回待整理`）。
- 改造 `nav/PixFoldRoutes.kt` 与 `PixFoldApp.kt`：新增 `BatchPackRoute(collectionIds: List<String>)`，复用 `PackPreviewPage(showVolumeSelector = true, showPlanSection = true)` + `SafPackExecutor` + `ExecutionReportPage`。
- 登记 `compose_stability.conf`。

## 4. S4 离线渲染预览清单（`S4BatchOperationsRenderTest`）

受 `-Dpixfold.preview.outDir` 门控，渲染 4 场景 × 双主题（纯黑 / 浅色）= 8 张 PNG：

1. `s4_shelf_multi_select`：书架跨系列多选 3 本 + 系列头「取消本系列 / 全选本系列」+ 选中描边角标 + 底部 3 按钮批量操作条
2. `s4_batch_meta_edit`：批量设置面板分组编辑态 + 实时例外保留摘要 + 唯一 `生成修订单` 主按钮
3. `s4_batch_meta_revision`：批量修改确认单（`3 本 · N 行变更 · K 冲突` + 展开的按本明细）
4. `s4_batch_cbz_update`：批量更新 CBZ 元数据修订单（`2 本 CBZ · N 项字段变更` + 不可撤销提示 + 确认更新按钮）
