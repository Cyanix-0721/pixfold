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
| S9 | 本次提交 | 视觉清扫（移除两处嵌套双描边、活动列表行去胶囊、「更新元数据报告」精准标题、全 `ui/bench` `RoundedCornerShape(` 守卫与 S6 标题断言）+ 本文档 |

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
| 1 | 活动历史保留上限 | `MAX_ACTIVITY_RECORDS = 100` 条（FIFO 自动裁剪） | 维持 100 条；若希望按天保留（如 30 天）可另行调整 |
| 2 | 分享临时缓存清理策略 | `cacheDir/shared_imports/` 满 24 小时在下次分享时自动清理 | 维持自动清理；若经常分享大体积 CBZ 可在设置页补手动清理按钮 |
| 3 | S6 / S7 / S8 / S9 视觉画廊复核 | 已全部通过离线逐图目视检查并完成 S9 细节清扫 | 明早浏览画廊，提出任何文案/间距/配色微调意见 |
| 4 | 推送与合回 `dev` 时机 | 7 个提交均在本地 `d4/ui-redesign`（未推送） | 真机核对通过后由用户推送并合回 `dev`（遵循 `AGENTS.md` §6） |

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
