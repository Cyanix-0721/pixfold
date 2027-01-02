# S6 活动中心 —— 实施计划

> **分支**：`d4/ui-redesign`（基线 S5 `44aedde`）
> **规格依据**：[`docs/superpowers/specs/2026-12-15-d4a-d5-ui-redesign-design.md`](../specs/2026-12-15-d4a-d5-ui-redesign-design.md) §4.6
> **状态**：**已离线收口**（含 6 张离线截图自检、`ActivityHistoryTest` 6/6、`S6ActivityCenterTest` 6/6 与 M1/M2 变异验证，待真机核对）

## 目标

1. **领域层（`ActivityHistory.kt`）**：
   - `ActivityKind`（`Rename` / `Package` / `UpdateMetadata`）、`ActivityFilter`（`All` / `Undoable` / `WithFailures`）、`ActivityRecord`、`ActivityDayGroup`；
   - `appendActivityRecord`（倒序 + 上限 100）、`filterActivityRecords`、`groupActivityByDay`（尊重 UTC 偏移）、`markActivityUndone`、`failedEntriesOf`、`buildCbzUpdateReport`（严守 `ExecEntry` 不变式）；
   - `UpdateMetadata` 永不可撤销；已撤销记录禁止重复撤销。
2. **持久化（`SharedPrefsActivityHistoryStore`）**：`pixfold_activity_history` + `records_v1`，完整序列化 `Msg` 参数与 `uri`，损坏 JSON 与违反不变式单行容错回退。
3. **UI 与接线（`ActivityCenterScreen` + 4 处执行入口 + Snackbar）**：
   - 替换 `ActivityRoute` 为 `ActivityCenterScreen`：三档筛选 + 按日分组 M3E 分段列表 + 空态；
   - 点击或从完成 Snackbar（仅 `查看报告` / `撤销` 2 动作）直达 `ExecutionReportPage` 详情态；
   - `ExecutionReportPage` 增 `undoEnabled: Boolean = report.canUndo`；
   - 失败重试只重跑 `failedEntriesOf(record)`，原记录保留、新结果以 `retriedFromId` 追加为新活动。
4. **离线视觉与验证**：`S6ActivityCenterRenderTest` 3 场景 × 双主题 = 6 张 PNG（已逐张目视核验，画廊 `s6_visual_preview.md`）；M1（放开 `UpdateMetadata` 撤销）与 M2（`failedEntriesOf` 未过滤成功项）均 KILLED 并干净恢复。
