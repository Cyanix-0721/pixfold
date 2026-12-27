# 夜间无人值守收口交接（S5–S9 · 2026-12-20）

> 分支：`d4/ui-redesign`（**全部提交仅保存在本地，未执行 `git push`**）  
> 依据规格：[2026-12-15-d4a-d5-ui-redesign-design.md](../superpowers/specs/2026-12-15-d4a-d5-ui-redesign-design.md)  
> 当前阶段：`D4a 进行中`（按 `AGENTS.md` §7.1 / §7.4，真机核对与用户拍板前不提前宣告完成）

## 1. 夜间完成总览（本地提交清单）

| 切片 | 本地提交 | 说明 |
| --- | --- | --- |
| S3 | `8cdc398` | 信息页与双终点交付布局打磨 + 交互测试 |
| S4 | `84f0708` | 书架多选与多系列批处理（批量设置 / 打包 / 更新元数据）+ 单测 |
| S5 | `44aedde` | 批量重命名规则台、命名模板（含 r4–r6 视觉微调、`robolectric.properties` 类加载根治）+ 单测 |
| S6 | `542147d` | 活动中心（按日分组历史、三档筛选、报告复用、撤销、仅重试失败项、完成 Snackbar 与持久化）+ 单测 |
| S7 | `2254da3` | 改书（页面替换 / 添加 / 删除、差异预览、`ArchiveEntryUri` 重打包、`pageOrder` 同步修复）+ 单测 |
| S8 | `c8b1a6a` | 分享入口（`ACTION_SEND` / `ACTION_SEND_MULTIPLE`、扩展名优先判定、单/多本 CBZ/ZIP 与多图直达、临时只读副本提示与 SAF 另存目录）+ 单测 |
| S9 | `e329224` | 视觉清扫（移除两处嵌套双描边、活动列表行去胶囊、「更新元数据报告」精准标题、全 `ui/bench` `RoundedCornerShape(` 守卫与 S6 标题断言）+ 本文档 |

**红线守卫确认**：全夜间零改动 `android/domain/{sort,naming,pack,comic}`、`SchemeEditor.kt` 与 `android/app/src/test/snapshots/`；未连接任何真机、未运行 `adb`、未执行 `git push`。

## 2. 离线验证与闸门读数

- **S9 全量四道闸门**：
  - `android/gate.sh --no-build-cache`：`gate-last.rc = 0`，`BUILD SUCCESSFUL in 1m 30s`（`:app:assembleDebug`、`:app:testDebugUnitTest`、`:app:lintDebug` 均新鲜执行）；`:domain:test` 随后单独补跑 `--no-build-cache --rerun` 新鲜通过。
  - `lint-results-debug.xml`：**0 条问题**（`warningsAsErrors = true`）。
  - `:domain:test`：**80 个测试文件 / 1104 用例 / 1104 通过 / 0 失败 / 0 错误 / 0 跳过**（含 `ShareImportStateTest 9/9`、`BookEditStateTest 7/7`、`ActivityHistoryTest 6/6`）。
  - `:app:testDebugUnitTest`：**161 个测试文件 / 1397 用例 / 1361 通过 / 0 失败 / 0 错误 / 36 跳过**（含 `CbzCodecContractTest 62/62`、`BookplateTokensTest 12/12`、`S5RenameDeskTest 6/6`、`S6ActivityCenterTest 6/6`、`S7BookEditTest 6/6`、`S8ShareImportTest 6/6`）。
- **变异验证留痕**：
  - S5 / S6 / S7 均各自完成 2 次变异击杀并恢复（详见对应 `docs/superpowers/plans/2026-12-20-*.md`）。
  - S8：M1 注释 `classifySharedItem` 的 `.cbz` 扩展名分支 → `ShareImportStateTest` 4/9 失败（KILLED）已恢复；M2 将单本归档误落 `MultiArchivePicker` → `S8ShareImportTest` 失败（KILLED）已恢复。
- **密钥扫描**：每个切片提交后均执行 `betterleaks git . --redact --revision="origin/d4/ui-redesign..HEAD" --include=merges --include=commit-messages`，S9 提交后复扫 `no leaks found`。
- **离线预览画廊（会话 Artifacts 目录）**：
  - `s5_visual_preview.md`（批量重命名规则台 r4–r6）
  - `s6_visual_preview.md`（活动中心 3 场景 × 双主题）
  - `s7_visual_preview.md`（改书 r2 3 场景 × 双主题）
  - `s8_visual_preview.md`（分享入口 r3 3 场景 × 双主题）
  - `s9_visual_preview.md`（S9 清扫对比：活动列表去胶囊、更新元数据报告标题、CBZ 交付差异去双描边）

## 3. 明早待用户拍板事项

| # | 事项 | 当前实现 | 推荐默认 |
| --- | --- | --- | --- |
| 1 | 活动历史保留上限 | `MAX_ACTIVITY_RECORDS = 100` 条（FIFO 自动裁剪） | **已裁决（2026-12-25）：维持 100 条** |
| 2 | 分享临时缓存清理策略 | `cacheDir/shared_imports/` 满 24h 自动清理（冷启动与下次分享），并已在设置页「存储 → 清理分享临时缓存」新增手动清理入口（含占用统计、二次确认弹窗与释放反馈） | **已裁决并落地（2026-12-25）** |
| 3 | S6 `ExecutionReportPage.titleOverride` | 复用同一 `ExecutionReportPage`，仅对 `UpdateMetadata` 标题显示为「更新元数据报告」 | **已裁决（2026-12-24）：保留现状** |
| 4 | S6–S9 预览画廊确认 | `s6_visual_preview.md`–`s9_visual_preview.md` + 设置页缓存清理 `settings_cache_visual_preview.md`（r3） | **已确认（2026-12-25）；待用户确认提交与择机真机核对** |
| 5 | 推送与合回 `dev` 时机 | 已有 9 个本地提交在 `d4/ui-redesign`（未推送）；本轮 MSVC + 分享缓存清理改动待用户确认提交 | 真机核对后由用户推送并合回 `dev`（遵循 `AGENTS.md` §6） |

## 4. 明早真机核对总清单（S5–S9）

> 注意：遵循 `AGENTS.md` §7.1 第 4 条与 §7.3——**每次连设备前须重新取得当次授权**，且全程使用真实 `test` 工作区数据，不写入测试/演示数据。

- **S5 批量重命名与命名模板**：
  - 顶部模板与重置按钮图标观感、长按 Tooltip 文案；排序 chip 上下箭头与 `16dp` 圆角容器观感；模板抽屉已移除多余右上角 `×`；新建/收藏/删除模板跨工作区保留。
  - 工作台文件夹交付区模板与排序整合交互。
- **S6 活动中心**：
  - 首页右上角「活动」入口打开列表；三档筛选（全部 / 可撤销 / 有失败）与去胶囊化排版；执行完成后底部 Snackbar 仅显示「查看报告 / 撤销」且动作正确。
  - 重命名撤销一次后按钮禁用并展示「已撤销 N 项」；`UpdateMetadata` 报告详情主标题显示「更新元数据报告」；失败项「仅重试失败项」不改动已成功项并生成新活动记录。
- **S7 改书**：
  - 真实 CBZ / 文件夹进入改书模式；替换匹配（按页序 / 按文件名尾号）手动改配对；添加页三种插入位置与删除页；「只看已改的」筛选；交付区差异摘要与 `ComicInfo.xml` 预览无双层描边；确认重打包产出新 CBZ 后能被阅读器正常打开且页数/页序一致。
- **S8 分享入口**：
  - 从 QQ / 微信 / 系统文件管理器分享单个 `.cbz`（尤其 MIME 为 `*/*` 或 `application/zip`）：确认冷启动与热启动均跳过首页直达工作台并正确显示来源应用名。
  - 分享多本 `.cbz` / `.zip`：确认进入「收到 N 本」列表，逐本打开并看到探测页数。
  - 分享多张图片：确认直达「分享散图」工作台；选择 SAF 另存目录后可真实导出新 CBZ；旋转屏幕不重复触发导入。
- **S9 全局视觉**：
  - 纯黑 OLED 深色模式、普通深色模式与浅色模式下核对无嵌套双描边、无胶囊堆叠、数字等宽对齐（`tnum`）、边缘无多余框线。

## 5. 2026-12-24 / 2026-12-25 追记

1. **Rust 工具链切 MSVC 接线迁移（已完成 · 2026-12-25）**：
   - [android/app/build.gradle.kts](../../android/app/build.gradle.kts) 3 处 `windows-gnu` 默认值及注释已全部迁为 `stable-x86_64-pc-windows-msvc` / `x86_64-pc-windows-msvc`；[environment.md](environment.md) §12.9、[rust-core-migration.md](rust-core-migration.md) 与 [INDEX.md](../INDEX.md) 已同步。
   - 实测 `:app:cargoBuildHost :app:cargoBuildAndroid --no-build-cache --rerun` 通过（`BUILD SUCCESSFUL in 41s`）：产出 `pixfold_core.dll`（393,216 B）、`arm64-v8a/libpixfold_core.so`（559,184 B）、`x86_64/libpixfold_core.so`（620,096 B）；`cargo test --target x86_64-pc-windows-msvc` **101 项全绿**（22 unit + 2 golden + 3 jni_guards + 55 rewrite + 19 writer）。
2. **S8 加固与 README 已先提交（2026-12-25）**：
   - S8 三项加固（`86311a1`）与 Rust Windows MSVC 工具链与 `README.md` 同步（`2a466f3`）已独立提交至本地 `d4/ui-redesign`（未推送）。
3. **设置页「存储 → 清理分享临时缓存」已落地（2026-12-25，待用户确认提交）**：
   - 新增 `SharedImportsCacheStats` / `measureSharedImportsCache` / `clearAllSharedImports`、中英资源与 `SettingsScreen`「存储」分区 + 二次确认弹窗，已完成 r1–r3 离线预览自检与 2 次变异击杀。

