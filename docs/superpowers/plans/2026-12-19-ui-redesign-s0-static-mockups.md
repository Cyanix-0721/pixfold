# PixFold D4a + D5 UI 重构 · S0 静态视觉稿 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 落实 2026-12-15 UI 重设计规格的 **S0 视觉闸门** —— 在不改动任何 `src/main` 生产代码和既有黄金图的前提下，用真实 Jetpack Compose + `PixFoldTheme`（M3E `material3 1.5.0-rc01`）渲染 5 个核心界面稿（工作区处理台·待整理目录树 / 工作区处理台·书架与多选批处理 / 图集工作台·页面段 / 图集工作台·交付段双终点 / 替换清单），产出深色纯黑（用户日常配置）与浅色两套 `361×794dp @ 560dpi` 手机截图供用户目视确认，再按 S1–S9 逐阶段编制后续实施计划。

**Architecture:** 所有 S0 静态稿组件、Bookplate（「藏书票 / 纸面」）视觉原语与测试均隔离在 `android/app/src/test/kotlin/com/cyanix/pixfold/ui/redesign/s0/` 下，零侵入 `src/main` APK 与既有 30 张 Roborazzi 黄金图。通过 `S0StaticMockupA11yTest` 在纯 JVM Robolectric 下验证视口不溢出（含 `1.3f` 字体放大）、触控目标 ≥ 48dp、纯图标无障碍描述与终点切换规则；通过受 `-Dpixfold.preview.outDir` 门控的 `S0StaticMockupRenderTest` 输出 10 张高分 PNG 到 `android/app/build/live-preview/s0_*.png`，并复制到对话产物目录以视觉画廊呈现给用户。

**Tech Stack:** Kotlin 2.4 / Jetpack Compose / Material 3 Expressive (`material3 1.5.0-rc01`, `MaterialExpressiveTheme`, `PixFoldTypography`, `ColorSchemes`) / Robolectric (`@GraphicsMode(NATIVE)`) / Roborazzi (`1.79.0`).

**Spec:** [`docs/superpowers/specs/2026-12-15-d4a-d5-ui-redesign-design.md`](../specs/2026-12-15-d4a-d5-ui-redesign-design.md)（基线已更新至 `dev @ ccef94b`，含 Rust 核心迁移审查收口与 12-16 新增的已打包 `.cbz` 扫描能力 `ImageCollection.packedCbz` / `PackedPageCountProbe`）。

## S0–S9 分阶段总览（为什么先只展开 S0）

2026-12-15 规格覆盖 D4a + D5 共 10 个阶段。按 `AGENTS.md` §7.4（**UI 改动先出图给用户看，再请求真机授权，最后才补测试**）与 `writing-plans` 范围切分原则，S0 是视觉定稿闸门；待用户目视确认 S0 外观后再依次展开 S1–S9 各自的子计划：

| 阶段 | 范围 | 依赖 | 状态 |
| --- | --- | --- | --- |
| **S0** | 静态视觉稿出图（本计划）：工作区处理台（待整理 + 书架）/ 图集工作台（页面 + 交付双终点）/ 替换清单 | 无 | **本计划** |
| S1 | 工作区处理台 + 图集工作台三段骨架（搬入现有算法，逻辑零改动） | S0 外观确认 | 待出子计划 |
| S2 | 统一入口 `SourceProbe`（目录 / ZIP / 已打包 CBZ，衔接现有 `ImageCollection.packedCbz`） | S1 | 待出子计划 |
| S3 | 双终点拆分：整理到当前工作区文件夹（原地改名、不新建、文件管理器打开）↔ 打包成 CBZ | S2 | 待出子计划 |
| S4 | 多系列批处理（书架跨系列多选 + 底部批量操作条 + 批量设置修订单） | S1, S3 | 待出子计划 |
| S5 | 批量改名规则台（一屏实时预览表）+ 跨工作区命名模板 | S3 | 待出子计划 |
| S6 | 活动中心（历史列表 → 复用报告页 → 撤销 / 仅重试失败项） | S3 | 待出子计划 |
| S7 | 改书：页面添加 / 替换 / 删除 + 替换清单对拍 + 重打包 + 批量多卷更新 | S2, S3, S6 | 待出子计划 |
| S8 | 系统分享入口（`ACTION_SEND` / `ACTION_SEND_MULTIPLE`：单/多 CBZ、多图 → 工作台直达） | S2, S7 | 待出子计划 |
| S9 | 全局视觉清扫（去嵌套卡片、去胶囊墙、统一藏书票层级）+ 全量真机验收 | S1–S8 | 待出子计划 |

## Global Constraints

- **视口与字体**：对齐真机 PJX110（`zh-rCN-w361dp-h794dp-560dpi`），全部 5 屏须同时通过 `fontScale = 1.0f` 与 `1.3f` 水平不溢出校验。
- **视觉系统（「藏书票 / 纸面」× M3E `material3 1.5.0-rc01`）**：
  - 画布底色一律走 `MaterialTheme.colorScheme.surface`；最多允许一层 `surfaceContainerLow`（绝不卡片套卡片）。
  - 普通浅色/深色模式**不画容器边框**；纯黑模式（`pureBlack = true`）下通过 `pixFoldSurfaceBorder()` 自动补 `1.dp` `outlineVariant` 描边。
  - 形状只用 `MaterialTheme.shapes`（封面/缩略图用 `small` 8dp，面板/条用 `medium` 12dp 或 `large` 16dp），**严禁硬编码 `RoundedCornerShape(...)`**。
  - 排版一律用 `PixFoldTypography`（首页标题 `headlineMediumEmphasized`、工作台/组名 `titleLargeEmphasized` / `titleMedium`）；**所有数字（张数、卷号、页码 `001`、匹配比 `31/31`）启用 `fontFeatureSettings = "tnum"`**；不造小号全大写标签。
  - 长名称（系列名 / 图集名）统一单行「首尾省略」（保留开头与末尾卷号，中间单字符 `…`），不连续折两行。
  - 封面为第一视觉主角（2:3 比例）；**每屏至多一个 `Filled` 主按钮**（全宽、高度 ≥ 48dp），其余按钮降级为 `OutlinedButton` / `TextButton` / `IconButton`。
  - 状态用纯文字表达（如 `2 项待确认`、`卷号缺`），不用红黄绿彩色胶囊墙；页网格角标仅限 `新增` 与 `替换` 两种。
  - 图标只复用现有 `res/drawable/ic_*.xml` 矢量图标（18–20dp），**严禁 emoji**；每个纯图标按钮必须有非空 `contentDescription`，所有可点击节点触控目标 ≥ `48.dp × 48.dp`。
  - 标题区紧凑（≤ 88dp 高），密度遵循 4dp 基数、16dp 页边距、24dp 段距。
- **双终点硬约束（Spec §0）**：切换至 `整理到文件夹` 时，交付段**不得出现** `ComicInfo` 或 `.cbz` 输出项，明确写明「输出：当前工作区（原地改名，不新建文件夹）」。
- **S0 零生产污染**：不修改 `android/app/src/main/` 下任何 Kotlin/XML，不修改 `android/app/src/test/snapshots/` 既有黄金图，不破坏 `scripts/test_live_preview.py`（维持 27/30 既有计数）。
- **流程红线（`AGENTS.md` §7.4）**：S0 仅产出静态视觉稿供用户目视；用户未确认外观前不进 S1、不连真机。

## Review Focus

1. **`1.3f` 字体放大下的 361dp 窄屏溢出**：工作区条、目录树行右侧标签、书架 2 列封面元信息、替换清单左右双缩略图行极易在 `1.3f` 下挤出右边界 → 在 Task 3–5 的 `S0StaticMockupA11yTest` 中逐屏加 `fontScale = 1.3f` + `assertAllNodesFitViewport`。
2. **纯黑模式（`pureBlack = true`）容器融合失边界**：`withPureBlack()` 把 `surfaceContainerLow` 压成 `#000000`，若漏挂 `pixFoldSurfaceBorder()`，「继续上次」条、底部批量条、交付摘要块会隐身 → 在 Task 2 的 `S0QuietSection` 统一内置 `pixFoldSurfaceBorder()`，并在 Task 5 同时出纯黑深色与浅色两套 PNG 核对。
3. **「整理到文件夹」模式泄漏 ComicInfo/CBZ 字段**：交付段误把 CBZ 字段留在文件夹终点下直接违背 Spec §0 → 在 Task 4 增加交互切换测试，断言切到 `整理到文件夹` 后 `ComicInfo` 与 `.cbz` 节点不存在且「当前工作区（原地改名，不新建文件夹）」可见。
4. **紧凑行内动作按钮触控区小于 48dp**：目录树 `改`、系列头 `全选本系列`、工作区 `切换`、替换行操作图标容易因紧凑排版跌破 48dp → 在 Task 3–5 全部跑 `assertAccessibleTargets(rule)` 强检。
5. **常规单测或 `--visual` 闸门被 S0 草稿截图拖红**：若 `S0StaticMockupRenderTest` 无条件调用 `captureRoboImage`，未传 `-Dpixfold.preview.outDir` 时 `:app:verifyRoborazziDebug` 会因缺提交基线报错 → 在 Task 5 用 `Assume.assumeTrue(!System.getProperty(LivePreviewConfig.PROP_OUT_DIR).isNullOrBlank())` 门控，并在验证步骤显式跑一遍不带属性的 `:app:testDebugUnitTest`。

## File Structure

- Modify: `docs/superpowers/specs/2026-12-15-d4a-d5-ui-redesign-design.md` — 头部状态由「提案，未实施」更新为「已拍板，按 S0–S9 分阶段实施（S0 进行中）」，同步基线至 `dev @ ccef94b`。
- Modify: `docs/INDEX.md` — 第四层表格登记本 S0 计划文件，并同步 12-15 规格行状态。
- Create: `android/app/src/test/kotlin/com/cyanix/pixfold/ui/redesign/s0/S0BookplateTokens.kt` — Bookplate 共享原语（`s0TruncateMiddle`、`S0TnumStyle`、`S0BookplateCover`、`S0QuietSection`、`S0HairlineDivider`、`S0SegmentedSwitch`）与 S0 真实感样例数据 `S0MockFixtures`。
- Create: `android/app/src/test/kotlin/com/cyanix/pixfold/ui/redesign/s0/S0WorkspaceBenchScreen.kt` — 屏 1a（工作区处理台 · 待整理目录树）与屏 1b（工作区处理台 · 已确认书架 + 多选批处理条）。
- Create: `android/app/src/test/kotlin/com/cyanix/pixfold/ui/redesign/s0/S0CollectionWorkbenchScreen.kt` — 屏 2a（图集工作台 · 页面段 4 列网格）与屏 2b（图集工作台 · 交付段双终点拆分）。
- Create: `android/app/src/test/kotlin/com/cyanix/pixfold/ui/redesign/s0/S0ReplaceManifestScreen.kt` — 屏 3（替换清单 · 旧→新双缩略图对拍与两种匹配模式）。
- Create: `android/app/src/test/kotlin/com/cyanix/pixfold/ui/redesign/s0/S0StaticMockupA11yTest.kt` — 全部 S0 视觉原语、视口不溢出（1.0× / 1.3×）、无障碍触控与交互状态断言。
- Create: `android/app/src/test/kotlin/com/cyanix/pixfold/ui/redesign/s0/S0StaticMockupRenderTest.kt` — 受 `pixfold.preview.outDir` 门控的 Roborazzi 出图套件（5 屏 × 纯黑深色/浅色 = 10 张 PNG）。

---

### Task 1: 同步 12-15 规格状态与文档索引

**Files:**
- Modify: `docs/superpowers/specs/2026-12-15-d4a-d5-ui-redesign-design.md:1-15`
- Modify: `docs/INDEX.md:80-85`

**Interfaces:**
- Produces: 12-15 规格正式转为「已拍板，按 S0–S9 分阶段实施（当前 S0）」；`docs/INDEX.md` 第四层含本计划登记行。

- [ ] **Step 1: 更新 `docs/superpowers/specs/2026-12-15-d4a-d5-ui-redesign-design.md` 头部状态与基线说明**
  - 将第 3 行 `> **状态**：**提案，未实施**（零代码）。经用户多轮修订后的当前版本。` 更新为 `> **状态**：**已拍板，分阶段实施中（当前 S0 静态稿）**（2026-12-19 用户确认按本规格推进，分支 `d4/ui-redesign`）。`
  - 将第 8 行基线补充为 `> **基线**：原草案 `dev @ cecd747`；实施起点 `dev @ ccef94b`（已完成 Rust 核心迁移审查收口与 12-16 已打包 `.cbz` 扫描 `ImageCollection.packedCbz` / `PackedPageCountProbe`，S2/S7 直接复用）。`
  - 保留 §0–§7 正文内容不变。

- [ ] **Step 2: 在 `docs/INDEX.md` 第四层登记本计划并更新 12-15 规格行状态**
  - 更新 `2026-12-15-d4a-d5-ui-redesign-design.md` 行的状态列为 `**已拍板，S0 进行中**（D4a + D5 同轮的 UI/UX 重设计）`。
  - 紧随其后新增一行登记 [`superpowers/plans/2026-12-19-ui-redesign-s0-static-mockups.md`](superpowers/plans/2026-12-19-ui-redesign-s0-static-mockups.md)（状态：`进行中（S0 静态稿计划）`）。

- [ ] **Step 3: 核对文档差异干净**
  - Run: `git diff --stat docs/`
  - Expected: 仅修改上述 2 个文档文件，无多余变动。

---

### Task 2: 藏书票视觉原语与样例数据（`S0BookplateTokens.kt`）

**Files:**
- Create: `android/app/src/test/kotlin/com/cyanix/pixfold/ui/redesign/s0/S0BookplateTokens.kt`
- Create: `android/app/src/test/kotlin/com/cyanix/pixfold/ui/redesign/s0/S0StaticMockupA11yTest.kt`

**Interfaces:**
- Produces:
  - `internal fun s0TruncateMiddle(text: String, maxChars: Int = 18): String`
  - `internal fun TextStyle.withTnum(): TextStyle`
  - `internal data class S0CoverArt(val paletteIndex: Int, val spineLabel: String, val volumeMark: String, val sourceBadge: String? = null)`
  - `@Composable internal fun S0BookplateCover(art: S0CoverArt, modifier: Modifier = Modifier, selected: Boolean = false, cornerBadge: String? = null)`
  - `@Composable internal fun S0QuietSection(modifier: Modifier = Modifier, contentPadding: PaddingValues = PaddingValues(16.dp), content: @Composable ColumnScope.() -> Unit)`
  - `@Composable internal fun S0HairlineDivider(modifier: Modifier = Modifier)`
  - `@Composable internal fun <T> S0SegmentedSwitch(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit, modifier: Modifier = Modifier, tagPrefix: String = "s0-seg")`
  - `internal object S0MockFixtures`（提供 12-15 规格中真实感漫画系列名、目录树节点、书架条目、页面网格项与高清替换对照项）

- [ ] **Step 1: 在 `S0StaticMockupA11yTest.kt` 先写 `s0TruncateMiddle` 与 `S0QuietSection` 的失败测试**

```kotlin
@Test
fun truncateMiddle_preserves_head_and_tail_with_single_ellipsis() {
    assertEquals("短标题", s0TruncateMiddle("短标题", maxChars = 14))
    val longName = "ようこそシャイニーソープ283"
    val truncated = s0TruncateMiddle(longName, maxChars = 11)
    assertEquals(11, truncated.length)
    assertTrue(truncated.startsWith("ようこそシ"))
    assertTrue(truncated.contains("…"))
    assertTrue(truncated.endsWith("ープ283"))
}
```

- [ ] **Step 2: 跑单测确认编译失败（红）**
  - Run: `& "C:\Users\Administrator\scoop\apps\git\current\bin\bash.exe" android/gate.sh :app:testDebugUnitTest --tests com.cyanix.pixfold.ui.redesign.s0.S0StaticMockupA11yTest`
  - Expected: 编译失败（`Unresolved reference: s0TruncateMiddle`）。

- [ ] **Step 3: 实现 `S0BookplateTokens.kt`**
  - `s0TruncateMiddle(text, maxChars)`: 当 `text.length <= maxChars` 原样返回；否则 `head = (maxChars - 1 + 1) / 2`、`tail = maxChars - 1 - head`，拼 `head + "…" + tail`。
  - `TextStyle.withTnum()`: `copy(fontFeatureSettings = "tnum")`。
  - `S0BookplateCover`: 固定 2:3 裁切于 `MaterialTheme.shapes.small`（8dp），使用 6 组低饱和印刷纸墨色板（藏青、赭褐、黛绿、绛紫、炭灰、暖砂）绘制书脊色带、纸面纹样与 `tnum` 卷标（模拟真实漫画封面色块权重，替代高饱和测试格）；左下角可选微标 `sourceBadge`（`CBZ`/`ZIP`/`文件夹`），右上角可选 `cornerBadge`（仅用于 `新增`/`替换`）或 `selected` 勾选圆标（`primary`/`onPrimary` + `ic_check`）。
  - `S0QuietSection`: 使用 `Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerLow, border = pixFoldSurfaceBorder())` —— 普通模式无描边，纯黑模式自动 1dp `outlineVariant` 描边。
  - `S0HairlineDivider`: `HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))`。
  - `S0SegmentedSwitch`: 单行等宽分段切换条，底用 `surfaceContainerLow` + `pixFoldSurfaceBorder()`，选中项用 `primaryContainer`/`onPrimaryContainer`（或 `surface` 抬起），每个分段满足 `heightIn(min = 48.dp)` 且标 `selected` 语义。
  - `S0MockFixtures`: 收录规格原文样例（`[青水庵] 子産み島`、`ようこそシャイニーソープ283`、`C106のおまけ`、`[作者] みくろぺえじ`、`[一億万軒茶屋]`、`download-2024-10` 等），全部零 emoji。

- [ ] **Step 4: 跑单测验证通过（绿）**
  - Run: `& "C:\Users\Administrator\scoop\apps\git\current\bin\bash.exe" android/gate.sh :app:testDebugUnitTest --tests com.cyanix.pixfold.ui.redesign.s0.S0StaticMockupA11yTest`
  - Expected: `gate-last.rc = 0`，`BUILD SUCCESSFUL`。

---

### Task 3: 屏 1a & 1b —— 工作区处理台（待整理目录树 + 书架与多选批处理）

**Files:**
- Create: `android/app/src/test/kotlin/com/cyanix/pixfold/ui/redesign/s0/S0WorkspaceBenchScreen.kt`
- Modify: `android/app/src/test/kotlin/com/cyanix/pixfold/ui/redesign/s0/S0StaticMockupA11yTest.kt`

**Interfaces:**
- Consumes: `S0BookplateTokens.kt` 全部共享原语与 `S0MockFixtures`
- Produces:
  - `internal enum class S0WorkspaceTab { Triage, Shelf }`
  - `@Composable internal fun S0WorkspaceBenchScreen(initialTab: S0WorkspaceTab = S0WorkspaceTab.Triage, multiSelectActive: Boolean = false, modifier: Modifier = Modifier)`

- [ ] **Step 1: 在 `S0StaticMockupA11yTest.kt` 为屏 1a（待整理）与屏 1b（书架多选）写失败测试**
  - `workspaceTriage_fits_viewport_and_a11y_at_1x_and_1_3x`: 在 `fontScale = 1.0f` 与 `1.3f` 下渲染 `S0WorkspaceBenchScreen(initialTab = S0WorkspaceTab.Triage)`，断言 `assertAllNodesFitViewport(rule)` 与 `assertAccessibleTargets(rule)`，并断言「全部确认」「按目录分组」「当前工作区：test」可见。
  - `workspaceShelf_multiSelect_fits_viewport_and_a11y_at_1x_and_1_3x`: 在 `1.0f` 与 `1.3f` 下渲染 `S0WorkspaceBenchScreen(initialTab = S0WorkspaceTab.Shelf, multiSelectActive = true)`，断言 `assertAllNodesFitViewport(rule)` 与 `assertAccessibleTargets(rule)`，并断言「已选 3 项」「批量设置」「批量打包」「更新元数据」可见。

- [ ] **Step 2: 跑测试确认失败（红）**
  - Run: `& "C:\Users\Administrator\scoop\apps\git\current\bin\bash.exe" android/gate.sh :app:testDebugUnitTest --tests com.cyanix.pixfold.ui.redesign.s0.S0StaticMockupA11yTest`
  - Expected: 编译失败（`Unresolved reference: S0WorkspaceBenchScreen`）。

- [ ] **Step 3: 实现 `S0WorkspaceBenchScreen.kt`**
  - 顶栏（紧凑单行，≤ 56dp）：左侧 `PixFold`（`headlineMediumEmphasized`），右侧两个 ≥48dp 图标按钮：活动（`ic_pack_progress`，`contentDescription = "活动"`）与设置（`ic_settings`，`contentDescription = "设置"`）。
  - 工作区从属条（非大卡，紧凑一行）：`ic_folder_open` + `当前工作区：test` + 右侧 `TextButton("切换")`（触控高度 ≥48dp）。
  - 顶部分段切换：`S0SegmentedSwitch` 切换 `待整理 (4)` / `书架 (15)`。
  - **Triage 模式（屏 1a，Spec §4.1.1）**：
    - 概览 + 视图切换行：`已看 48 个目录 · 2666 张图`（`tnum`）与紧凑图标/文字切换 `封面 / 目录树`（当前高亮 `目录树`），下挂一行安静提醒（18dp `ic_warning_triangle` + `2 层嵌套 · 3 个空目录 · 1 个作者目录`，纯文字无彩色胶囊）。
    - 缩进目录假设树（纯留白 + `S0HairlineDivider`，无外层框）：展示 `[作者] みくろぺえじ`（展开态 3 项：`系列 · C106のおまけ · 1 卷`、`系列 · 性悪ギャル… · 2 卷`、`散图 · 12 张`）、`[一億万軒茶屋] …`（折叠态 `待定`）、`散图 · download-2024-10 · 31 张`；每行右侧仅保留极简假设词（`像系列` / `像散图` / `待定`）与 ≥48dp `TextButton("改")`。
    - 底部操作区：一行次级分组切换 `按目录分组` / `按前缀分组`（`TextButton`），底部唯一全宽 Filled 主按钮 `全部确认 (3)`。
  - **Shelf 模式（屏 1b，Spec §4.2 & §4.8）**：
    - 「继续上次」单层 `S0QuietSection` 轻条（32×48dp 迷你 2:3 封面 + `继续上次 · ようこそシャイニー…283 · 31 张` + `ic_chevron_right`）。
    - 24dp 留白分隔系列组头：`[青水庵] 子産み島 · 3 卷`（`titleMedium` + `tnum`）+ 右侧 `TextButton("全选本系列")`。
    - 2 列 2:3 封面墙（`S0BookplateCover`）：封面下方 1 行首尾省略标题 + 1 行 `31 张 · 卷 01`（`tnum`）+ 1 行纯文字状态（`2 项待确认` / `卷号缺 · 可交付`），无任何卡片外框或彩色胶囊。
    - 下一组 `散图 · 12 组` 预览行（带 `文件夹` 徽标与 `整理到文件夹` 轻提示）。
    - `multiSelectActive = true` 时底部浮现单层 `S0QuietSection` 批量操作坞：`已选 3 项` + 次级 `批量设置` / `更新元数据` + 唯一 Filled 主按钮 `批量打包`。

- [ ] **Step 4: 跑单测验证通过（绿）**
  - Run: `& "C:\Users\Administrator\scoop\apps\git\current\bin\bash.exe" android/gate.sh :app:testDebugUnitTest --tests com.cyanix.pixfold.ui.redesign.s0.S0StaticMockupA11yTest`
  - Expected: `gate-last.rc = 0`，全部新增用例通过。

---

### Task 4: 屏 2a & 2b —— 图集工作台（页面段 4 列网格 + 交付段双终点拆分）

**Files:**
- Create: `android/app/src/test/kotlin/com/cyanix/pixfold/ui/redesign/s0/S0CollectionWorkbenchScreen.kt`
- Modify: `android/app/src/test/kotlin/com/cyanix/pixfold/ui/redesign/s0/S0StaticMockupA11yTest.kt`

**Interfaces:**
- Consumes: `S0BookplateTokens.kt`
- Produces:
  - `internal enum class S0WorkbenchTab { Pages, Info, Delivery }`
  - `internal enum class S0DeliveryEndpoint { OrganizeFolder, PackCbz }`
  - `@Composable internal fun S0CollectionWorkbenchScreen(initialTab: S0WorkbenchTab = S0WorkbenchTab.Pages, initialEndpoint: S0DeliveryEndpoint = S0DeliveryEndpoint.PackCbz, modifier: Modifier = Modifier)`

- [ ] **Step 1: 在 `S0StaticMockupA11yTest.kt` 为工作台页面段与交付段双终点写失败测试**
  - `workbenchPages_fits_viewport_and_a11y_at_1x_and_1_3x`: 在 `1.0f` 与 `1.3f` 下验证 `S0CollectionWorkbenchScreen(initialTab = S0WorkbenchTab.Pages)` 视口不溢出、触控 ≥48dp，且包含 `预览变更（2 项待确认）`、`添加页面`、`替换所选`、`删除所选`。
  - `workbenchDelivery_switches_between_folder_and_cbz_endpoints_without_leaking_comicInfo`: 渲染 `Delivery` 段，先断言 `PackCbz` 下显示 `.cbz` 与 `ComicInfo` 摘要；点击切换至 `整理到文件夹` 后，断言显示「当前工作区（原地改名，不新建文件夹）」「在文件管理器中打开」说明且 `ComicInfo` 文案完全消失，并过 `assertAllNodesFitViewport`（含 `1.3f`）与 `assertAccessibleTargets`。

- [ ] **Step 2: 跑测试确认失败（红）**
  - Run: `& "C:\Users\Administrator\scoop\apps\git\current\bin\bash.exe" android/gate.sh :app:testDebugUnitTest --tests com.cyanix.pixfold.ui.redesign.s0.S0StaticMockupA11yTest`
  - Expected: 编译失败（`Unresolved reference: S0CollectionWorkbenchScreen`）。

- [ ] **Step 3: 实现 `S0CollectionWorkbenchScreen.kt`**
  - 紧凑身份顶栏（总高 ≤ 84dp，Spec §4.3 & §5）：`IconButton(ic_arrow_back, cd="返回书架")` + 36×54dp 迷你 2:3 封面 + 标题（`s0TruncateMiddle("ようこそシャイニーソープ283", 16)`，`titleLargeEmphasized`，单行）+ 副行 `31 张 · 卷 01 · 2 项待确认`（`tnum`）+ 右侧更多按钮（`ic_tune`，`cd="更多操作"`）。
  - 三段分段切换：`S0SegmentedSwitch`（`页面` / `信息` / `交付`）。
  - **页面段（屏 2a）**：
    - 工具副行：`长按拖动排序 · 点图看大图` + `TextButton("仅看已改 4")` + `IconButton(ic_view_column, cd="切换列数")`。
    - 4 列页面缩略图网格（间距 6dp）：每格 2:3 缩略图 + 底部居中 `tnum` 页码（`001`–`012`）；仅第 3 页标 `新增`、第 5/6 页标 `替换` 并呈多选选中态。
    - 网格下方次级页面编辑条（非 Filled，水平三项）：`添加页面`、`替换所选 (2)`、`删除所选`（`error` 色文字）。
    - 底部唯一全宽 Filled 主按钮：`预览变更（2 项待确认）`。
  - **交付段（屏 2b，Spec §0 & §4.3）**：
    - 顶部「终点」切换：`S0SegmentedSwitch`（`整理到文件夹` / `打包成 CBZ`）。
    - 当 `PackCbz`：单层 `S0QuietSection` 列出输出文件 `ようこそシャイニー…283.cbz`、页面与元数据增量 `31 张（+2 新增 · 2 替换） · ComicInfo 2 字段变更`、写入策略 `另存新文件（默认）` / `覆盖原文件（自动 .bak）`、源文件 `保留源文件（默认）`、冲突 `0 冲突`。
    - 当 `OrganizeFolder`：单层 `S0QuietSection` 列出 `输出：当前工作区（原地改名，不新建文件夹）`、`将改名 31 项 · 0 冲突`、`整理完可随时在文件管理器中打开，或回工作台继续增删替换`（绝不出现 `ComicInfo` 或 `.cbz`）。
    - 底部唯一全宽 Filled 主按钮：`预览变更`。

- [ ] **Step 4: 跑单测验证通过（绿）**
  - Run: `& "C:\Users\Administrator\scoop\apps\git\current\bin\bash.exe" android/gate.sh :app:testDebugUnitTest --tests com.cyanix.pixfold.ui.redesign.s0.S0StaticMockupA11yTest`
  - Expected: `gate-last.rc = 0`，全部用例通过。

---

### Task 5: 屏 3 替换清单 + Roborazzi 10 张出图与视觉自检交付

**Files:**
- Create: `android/app/src/test/kotlin/com/cyanix/pixfold/ui/redesign/s0/S0ReplaceManifestScreen.kt`
- Create: `android/app/src/test/kotlin/com/cyanix/pixfold/ui/redesign/s0/S0StaticMockupRenderTest.kt`
- Modify: `android/app/src/test/kotlin/com/cyanix/pixfold/ui/redesign/s0/S0StaticMockupA11yTest.kt`

**Interfaces:**
- Consumes: `S0BookplateTokens.kt`, `S0WorkspaceBenchScreen.kt`, `S0CollectionWorkbenchScreen.kt`, `LivePreviewConfig`
- Produces:
  - `internal enum class S0ReplaceMatchMode { ByPageOrder, ByFileSuffix }`
  - `@Composable internal fun S0ReplaceManifestScreen(initialMode: S0ReplaceMatchMode = S0ReplaceMatchMode.ByPageOrder, modifier: Modifier = Modifier)`
  - 10 张渲染 PNG（`android/app/build/live-preview/s0_*.png`）：
    - `s0_workspace_triage_pure_black.png` / `s0_workspace_triage_light.png`
    - `s0_workspace_shelf_pure_black.png` / `s0_workspace_shelf_light.png`
    - `s0_workbench_pages_pure_black.png` / `s0_workbench_pages_light.png`
    - `s0_workbench_delivery_pure_black.png` / `s0_workbench_delivery_light.png`
    - `s0_replace_manifest_pure_black.png` / `s0_replace_manifest_light.png`

- [ ] **Step 1: 在 `S0StaticMockupA11yTest.kt` 为屏 3 替换清单写失败测试**
  - `replaceManifest_fits_viewport_and_a11y_at_1x_and_1_3x`: 在 `1.0f` 与 `1.3f` 下验证 `S0ReplaceManifestScreen()` 视口不溢出、触控 ≥48dp，且包含 `按页序 (31/31)`、`按文件名尾号`、`替换 31 页`。

- [ ] **Step 2: 跑测试确认失败（红）**
  - Run: `& "C:\Users\Administrator\scoop\apps\git\current\bin\bash.exe" android/gate.sh :app:testDebugUnitTest --tests com.cyanix.pixfold.ui.redesign.s0.S0StaticMockupA11yTest`
  - Expected: 编译失败（`Unresolved reference: S0ReplaceManifestScreen`）。

- [ ] **Step 3: 实现 `S0ReplaceManifestScreen.kt`**
  - 紧凑顶栏（≤ 64dp）：返回按钮（`ic_arrow_back`, `cd="返回页面"`）+ 标题 `替换页面` + 副行 `ようこそシャイニー…283 · 已选 31 页`（`tnum`）。
  - 来源与匹配模式区（单层 `S0QuietSection`）：
    - 第一行：`来源：hd_scans_v2（31 张）` + `TextButton("换来源")`。
    - 第二行：`S0SegmentedSwitch`（仅两种匹配：`按页序 (31/31)` / `按文件名尾号`，严守 Spec §4.4「不搞智能」）。
  - 筛选轻行：`全部 31` | `待核对 2`（文字选中态，无彩色胶囊）。
  - `旧 → 新` 对拍列表（`S0HairlineDivider` 分隔，无逐行卡片框）：每行含 `tnum` 页码（`001`–`005`）、旧 2:3 缩略图（40×60dp）+ 旧名/尺寸（`001.jpg · 420 KB`）、`→`、新 2:3 缩略图（40×60dp）+ 新名/尺寸（`HD_001.png · 2.4 MB`）、右侧 `IconButton(ic_edit_note, cd="手动调整该页匹配")`。第 4 行展示「尾号不同 · 待核对」纯文字提示态，展示人工纠正路径。
  - 底部提示行 `仅暂存到工作台，点「预览变更」后才写入` + 唯一全宽 Filled 主按钮 `替换 31 页`。

- [ ] **Step 4: 实现 `S0StaticMockupRenderTest.kt`（受 `pixfold.preview.outDir` 门控）**
  - 类注解 `@RunWith(RobolectricTestRunner::class)`、`@Config(sdk = [36], qualifiers = PixFoldUiTestDefaults.QUALIFIER_ZH_PHONE)`、`@GraphicsMode(GraphicsMode.Mode.NATIVE)`。
  - 类顶部（或 `@Before`）用 `Assume.assumeTrue("S0 static mockups render only when pixfold.preview.outDir is set", !System.getProperty(LivePreviewConfig.PROP_OUT_DIR).isNullOrBlank())` 守住常规单测与 `--visual` 闸门。
  - 5 个 `@Test` 方法分别用纯黑深色（`ThemeMode.Dark, pureBlack = true`）与浅色（`ThemeMode.Light, pureBlack = false`）调用 `PixFoldNativeTestHost` + `rule.onRoot().captureRoboImage(filePath = LivePreviewConfig.snapshotPath("s0_..."))`，共输出 10 张 PNG。

- [ ] **Step 5: 渲染 10 张 S0 PNG 并跑验证与无污染复核**
  - 渲染命令：
    `& "C:\Users\Administrator\scoop\apps\git\current\bin\bash.exe" android/gate.sh :app:recordRoborazziDebug --tests com.cyanix.pixfold.ui.redesign.s0.S0StaticMockupRenderTest -Dpixfold.preview.outDir=build/live-preview`
    Expected: `gate-last.rc = 0`，`android/app/build/live-preview/s0_*.png` 存在全部 10 个非空 PNG。
  - 常规单测与无回归验证（不带 `pixfold.preview.outDir`）：
    `& "C:\Users\Administrator\scoop\apps\git\current\bin\bash.exe" android/gate.sh :app:lintDebug :app:testDebugUnitTest --tests "com.cyanix.pixfold.ui.redesign.s0.*"`
    Expected: `gate-last.rc = 0`，`S0StaticMockupA11yTest` 全绿、`S0StaticMockupRenderTest` 干净跳过、`lintDebug` 0 告警。
  - 确认零生产与脚本污染：`git status --short` 仅含 `docs/` 与 `android/app/src/test/kotlin/com/cyanix/pixfold/ui/redesign/s0/`；运行 `uv run python -m unittest scripts/test_live_preview.py` 全绿。

- [ ] **Step 6: 视觉自检并向用户展示 S0 截图画廊**
  - 将 10 张 PNG 复制到当前会话产物目录 `<Artifact Directory Path>/s0-mockups/`，逐张用 `read_file` 自检排版、对比度、纯黑描边、留白与中文断行（发现瑕疵立即微调并重渲）。
  - 创建用户可见产物 `<Artifact Directory Path>/s0_visual_mockups.md`（使用 `carousel` 展示纯黑深色 + 浅色两套 5 屏对比），提示用户目视确认外观后再决定是否提交 S0 及进入 S1 计划。
