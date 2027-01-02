# S5 批量改名规则台与命名模板 —— 实施计划

> **分支**：`d4/ui-redesign`（基线 S4 `84f0708`）
> **状态**：**已离线收口**（含 r1–r6 视觉打磨、领域单测、`S5RenameDeskTest` 6/6 UI 交互测试与 M1/M2 变异验证，待真机核对）
> **规格依据**：[`docs/superpowers/specs/2026-12-15-d4a-d5-ui-redesign-design.md`](../specs/2026-12-15-d4a-d5-ui-redesign-design.md) §4.5
> **红线**：不修改 `domain/{sort,naming,pack,comic}` 核心算法；`android/app/src/test/snapshots/` 零改动；模板仅存规则不存数据（`rootDirName` 强制置空）；全宽常驻底栏严禁四边描边。

## 目标

1. **独立批量改名规则台（`BatchRenameScreen` / `BatchRenameRoute`）**：
   - 单屏：`← 批量改名 · N 张` + `[模板 ▾]` + `[重置规则]`；
   - 可滚动头部：`范围：本集合 / 全部 M 组` 切换、`排序：… ⌄`（弹出 `SortRuleEditor` `BottomUpSheet`）、`SchemeSummaryBar`（弹出 `SchemeEditor` `BottomUpSheet`）；
   - 吸顶状态条：`N 张中 M 张有变化 · C 冲突` + 问题筛选；
   - 实时 `原 → 新` 虚拟列表（复用 `ProposalRow(compact = true)`，支持单行展开覆盖与重置）；
   - 零态守卫：无启用命名组件时显示「先写一条命名规则」并禁用主按钮 `预览变更`；
   - 底栏 `PageActionBar` 仅顶部细线，唯一主按钮 `预览变更` → `RenamePlanPage` → `ExecutionReportPage`（含 `在文件管理器中打开` + `撤销` + `完成`）。
2. **命名模板（跨工作区共享，`SharedPrefsNamingTemplateStore`）**：
   - 4 个内置预设（`根目录_三位序号`、`三位序号`、`根目录_两位序号`、`根目录_原文件名`）；
   - 分区抽屉 `NamingTemplateSheet`：`默认` / `收藏` / `最近` / `自定义`；
   - 支持「把当前规则另存为模板…」、收藏/取消收藏、删除自定义模板；
   - 套用模板与重置规则均保留逐项覆盖（`overrides`）。
3. **工作台与书架入口接线**：
   - `CollectionWorkbenchScreen`（`交付 · 整理到文件夹`）内集成紧凑 `排序 / 模板 ▾ / 重置规则` 工具条，不破坏 `S3DualEndpointsTest` 既有断言；
   - `WorkspaceBenchScreen` 书架多选溢出菜单新增 `批量改名`（含至少 1 个非归档文件夹时可见），单卡菜单 `批量改名` 直达 `BatchRenameRoute`。

## 验证策略（`AGENTS.md` §7.4）

1. 先跑 `:domain:test --rerun` 验证 `NamingTemplateTest` 与 `BatchRenameStateTest` 全绿；
2. 跑 `:app:lintDebug` 与 S1–S4 及卫生/翻译定向回归全绿；
3. 渲染 `S5RenameDeskRenderTest` 4 场景 × 双主题共 8 张离线 PNG，目视核对并输出 `s5_visual_preview.md` 供用户确认；
4. 2026-12-20 用户确认 r6 外观后补全 `S5RenameDeskTest`（6/6，含 SharedPreferences 容错与单卡/多选导航接线）、完成 M1/M2 变异验证（双双 KILLED），跑全量四道闸门后离线提交；真机核对随 S6–S9 一并由用户晨间授权。
