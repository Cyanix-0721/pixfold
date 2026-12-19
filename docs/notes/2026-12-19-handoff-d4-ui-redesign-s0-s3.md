# 交接：PixFold UI 重构（`d4/ui-redesign` S0–S3 → S4–S9）

> **写于**：2026-12-19 20:58 (+08:00)
> **时效提醒**：本文所有结论在写下那一刻为真，之后可能已变 —— **动手前先核对 `git status`、`git log -n 5 --oneline`、当前分支、PR / issue 实况，勿盲信旧读数**。
> **性质**：临时跨机交接笔记（非产品权威）。产品决策唯一权威仍是 [`docs/product/HANDBOOK.md`](../product/HANDBOOK.md)；UI 重构规格权威见 [`docs/superpowers/specs/2026-12-15-d4a-d5-ui-redesign-design.md`](../superpowers/specs/2026-12-15-d4a-d5-ui-redesign-design.md)。

## 1. 新机器接续命令

- 分支：`d4/ui-redesign`（基线 `origin/dev = ccef94b`，远端仅推 `d4/ui-redesign`；本机临时 `swarm-*` 分支未推且无需拉取）
- 拉取与切换：
  ```bash
  git fetch origin d4/ui-redesign
  git checkout -b d4/ui-redesign origin/d4/ui-redesign   # 若已有本地分支则 git checkout d4/ui-redesign && git pull --ff-only origin d4/ui-redesign
  git status --short && git log -n 5 --oneline
  ```
- 推送纪律：平时仍由用户或 SSH 代理推送；本轮远程机未解锁 KeePassXC，仅临时使用一次性的 HTTPS + `gh auth git-credential` 推送 `d4/ui-redesign`，**未修改本地 `origin` SSH URL**。

## 2. 当前进度（截至 `108fffd` + 本次测试/交接提交，见 `git log -n 5`）

| 阶段 | 状态 | 关键提交与实施计划 |
| --- | --- | --- |
| **S0** 静态视觉稿 | 已完成确认 | `4836928`；[`2026-12-19-ui-redesign-s0-static-mockups.md`](../superpowers/plans/2026-12-19-ui-redesign-s0-static-mockups.md) |
| **S1** 工作区处理台与图集工作台骨架 | 已离线收口提交（待真机核对） | `a047227` / `77252d4` / `533a08d` / `08d490d` / `79cb7e5`；[`2026-12-19-ui-redesign-s1-bench-and-workbench.md`](../superpowers/plans/2026-12-19-ui-redesign-s1-bench-and-workbench.md) |
| **S2** 统一导入 `SourceProbe` 与归档只读预览 | 已离线收口提交（待真机核对） | `08ba414` / `6cba22c` / `f1461d5` / `2212507` / `d5d6c6b`；[`2026-12-19-ui-redesign-s2-source-probe.md`](../superpowers/plans/2026-12-19-ui-redesign-s2-source-probe.md) |
| **S3** 双终点彻底拆分（文件夹 ↔ CBZ） | 离线代码与四道闸门已绿，**待用户视觉确认与微调决定**（待真机核对） | `8543f19` / `f23aa3e` / `47c3870` / `108fffd` + 紧随其后的 `S3DualEndpointsRenderTest.kt` 与 `ChipRowWrappingTest.kt` 提交；[`2026-12-19-ui-redesign-s3-dual-endpoints.md`](../superpowers/plans/2026-12-19-ui-redesign-s3-dual-endpoints.md) |
| **S4–S9** | 未开始 | 顺序见 [`2026-12-15-d4a-d5-ui-redesign-design.md`](../superpowers/specs/2026-12-15-d4a-d5-ui-redesign-design.md) §6（S4 多系列批处理 → S5 批量改名规则台+模板 → S6 活动中心 → S7 改书 → S8 分享直达 → S9 视觉清扫） |

### 最新四道闸门实测读数（S3 收口）
- `android/build/gate-last.rc = 0`，`BUILD SUCCESSFUL in 2m 24s`
- `:app:lintDebug`（实跑非缓存）：`0 issues`
- `:app:testDebugUnitTest`（实跑非缓存）：`151` 文件 / `1347` 通过 / `19` 跳过（门控渲染套件）/ `0` 失败 / `0` 错误
- `:domain:test`：`UP-TO-DATE`（`s3-domain` 同码实跑：`74` 文件 / `1070` 通过 / `0` 跳过 / `0` 失败 / `0` 错误）
- `:app:assembleDebug`：`app-debug.apk` `43,045,368 B`
- `domain/{sort,naming,pack,comic}` 算法代码零改动；`android/app/src/test/snapshots/` 零污染

## 3. 已拍板的视觉与交互裁决（勿推翻重来）

1. **书架默认 3 列**，卡片标题 **2 行**（视觉宽度中段省略，避免窄卡双省略）；默认封面取当前页序/自然序第 1 张。
2. **未选工作区空态**对齐 S0：隐藏无效分段，开放画布 Hero + 唯一全宽 `选择文件夹` + 单层 `QuietSection` `最近工作区`（仅内部分隔线，未授权图标为 `primary`）+ 底部分享提示。
3. **待整理区**：统一使用线性 `ic_chevron_right`（展开旋转 90°）；已**去掉** `[封面] [目录树]` 视图切换；按 `A1` 裁决把 **`按目录分组 | 按前缀分组`** 上移至摘要正下方等宽铺满（次级 `secondaryContainer`），底栏只留唯一主按钮 `全部确认 (N)`。
4. **归档与文案**：同名 `seriesKey` 的已确认 ZIP/CBZ 并入书架同名系列行（≥2 个纯归档独立成系列，孤立归档回落散图组并按 `collectionOrder` 保序）；`triage_kind_zip` 统一为 `ZIP`（与 `CBZ` 对称）；顶部摘要与父目录头均计入已探测归档页数。
5. **列数按钮（`1a`）**：已由固定三竖条 `ic_view_column` 改为紧凑 `FilledTonalButton`（2×2 `ic_grid_view` + 当前列数数字，外层播报 `N 列`、数字清除语义）。
6. **右上角活动入口（`ic_history`）**：保留占位页，留待 **S6** 接真实执行历史。
7. **过渡兼容性**：`PixFoldApp(..., useLegacyHome: Boolean = false)` 默认走新工作台；既有 11 个旧首页测试显式传 `useLegacyHome = true`。

## 4. 待决策事项（换机后先对齐）

1. **S3 渲染图待用户目视确认 + 2 处轻微冗余待拍板**（可在新机器跑 `:app:recordRoborazziDebug --tests com.cyanix.pixfold.ui.bench.S3DualEndpointsRenderTest '-Dpixfold.preview.outDir=build/live-preview'` 重建 8 张图；`s3_visual_preview.md` 在旧机器会话 brain 目录，不随仓库同步）：
   - `s3_workbench_delivery_cbz`：`CbzDeliverySummary` 卡片与下方 `PackPreviewPage` 头卡重复展示了输出路径、冲突提示与 `待确认：卷号缺失`。
   - `s3_workbench_delivery_folder`：摘要右上 `生成预览` 与下方 `命名规则 | 改名计划`、底栏 `下一步：执行计划` 同指改名计划视图。
2. **真机核对仍待补**：S1–S3 均**未连真机**（旧轮用户暂没空）。后续动设备前必须按 `AGENTS.md` §7.1 #4 与 `pixfold-device-testing` **每次单独拿当次授权**，且严禁往用户真实 `test` 工作区写入测试数据。
3. **两个既有基线漂移（勿误判为 S0–S3 回归，除非用户要求否则别动）**：
   - `VisualRegressionSnapshotTest.libraryPage_dark`（`gate.sh --visual`，源自 `930b90d`）
   - `scripts/test_live_preview.py` 3/7 失败（源自 `5f4a2aa`）
4. **本地测试/构建注意点**：在 PowerShell 调用 Gradle 传系统属性必须单引号包裹 `'-Dpixfold.preview.outDir=build/live-preview'`；跑 `gate.sh` 严禁接 `| tail`；出图须跑 `:app:recordRoborazziDebug`（`:app:testDebugUnitTest` 下 `finalizeTestRoborazziDebug SKIPPED` 不落图）；`compose_stability.conf` 只列不可变值类，严禁列阻塞端口接口（如 `ArchiveIndexProbe`）。

## 5. 不可违背红线

- 不修改 `domain/sort`、`domain/naming`、`domain/pack`、`domain/comic` 核心算法；`domain/` 零 `android.*` 导入。
- `app/src/main` 零 emoji；`values/` 与 `values-zh/` 占位符编号/类型/顺序逐位一致；仅用 `MaterialTheme.shapes`；触控 ≥48dp；一屏最多一个 Filled 主按钮。
- 提交遵循 Conventional Commits（中文描述）；每次 commit/merge 后及推送前跑 `betterleaks git . --redact --revision=... --include=merges --include=commit-messages`；默认只提交不推送。
- **UI 顺序（`AGENTS.md` §7.4）**：改完先出图给用户确认外观，再申请真机授权，最后补强测试。

## 6. Suggested skills

新会话接手时按场景调用以下技能（均无 `superpower-` 前缀）：
- `using-superpowers`（启动协议）
- `brainstorming`（进入 S4 或决定 S3 冗余收拢方案前）
- `writing-plans`（落盘 S4+ 分阶段计划）
- `test-driven-development`（实现 S4+ 领域函数与单测）
- `verification-before-completion`（声明阶段完成或提交前）
- `pixfold-build-gates`（跑 `gate.sh` 四道闸门与 `betterleaks` 扫描）
- `pixfold-live-ui`（重建 S3/S4+ 离线预览图）
- `pixfold-device-testing`（获当次真机授权后核对 S1–S3/S4+）
- 若用户继续允许 `/swarm`，按需加载 `swarm_pane`（协调者）与 `swarm_monitor`（巡检）。
