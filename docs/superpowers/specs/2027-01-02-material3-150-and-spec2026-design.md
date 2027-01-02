# 升级 `material3@1.5.0` / `material-color-utilities@6.1.0` 与 `CMF` / `SPEC_2026` 简短设计

> **日期**：2027-01-02  
> **分支**：`d4/material3-150-and-spec2026`  
> **用户裁决**：`1A2只显示可用的`（方案 A + 仅显示当前风格真正可用的 `SPEC_*` 档位）

## 1. 意图与范围

- 将 `androidx.compose.material3` 由 `1.5.0-rc01` 升至 **`1.5.0` 正式版**。
- 将纯算法子库 `com.materialkolor:material-color-utilities` 由 `5.0.1` 升至 **`6.1.0`**（自 `6.0.0` 起直接由 Google 上游 `material-foundation/material-color-utilities` Kotlin 源码 `0f07b68` 自动生成，与上游逐像素 ARGB 一致）。
- 新增 `ColorStyle.Cmf`（单种子色接入）与 `ColorSpecVersion.V2026`，并将设置页「色彩标准」显示文案统一为 `SPEC_2021` / `SPEC_2025` / `SPEC_2026`。
- **非目标**：本轮不新增 CMF 双种子色 UI（第二种子色留待后续有诉求再加）；不引入 `material-kolor` Compose 包装库或 MDC-Android。

## 2. 依赖选型对比（Approaches）

- **方案 A（已选）**：保留并升级 `com.materialkolor:material-color-utilities@6.1.0`（纯 Kotlin 算法子库，零 UI 框架绑定、体积最小、跟进上游只需改一行版本号）。
- **方案 B（未选）**：将 Google 上游 `material-foundation/material-color-utilities` Java/Kotlin 源码（Apache-2.0）直接 vendor 进仓库（零第三方依赖，但多出数十个上游文件且后续需手动同步并适配零警告 lint）。
- **方案 C（否决）**：引入 Google 官方 `com.google.android.material:material`（MDC-Android），会拖入整套旧 View/AppCompat 依赖树，且 `DynamicScheme`/`ColorSpec` 标有 `@RestrictTo(LIBRARY_GROUP)`，与本项目 `warningsAsErrors = true` 冲突。

## 3. 色彩标准 → 色彩风格层级与原名（一手上游源码核验）

按用户裁决将设置页顺序反转：**「色彩标准」在上（始终可点），「色彩风格」在下（按当前标准仅显示可用风格）**；风格名直接显示上游原名不翻译（`TonalSpot` / `Vibrant` / `Expressive` / `Neutral` / `Monochrome` / `Fidelity` / `Content` / `Rainbow` / `FruitSalad` / `CMF`）。

依据上游 `DynamicScheme.java`（`maybeFallbackSpecVersion`）与 `SchemeCmf.java`：

| `ColorSpecVersion` | `supportedColorStyles()` | 设置页「色彩风格」行为 |
| --- | --- | --- |
| `SPEC_2021` | 9 种（不含 `CMF`） | 可点，弹窗显示 9 种原名 |
| `SPEC_2025` | `[TonalSpot, Vibrant, Expressive, Neutral]` | 可点，弹窗仅显示 4 种原名 |
| `SPEC_2026` | `[Cmf]`（`SchemeCmf` 强制要求 2026） | 显示 `CMF`，置灰（仅 1 档可用） |

- 切换「色彩标准」时，若当前 `colorStyle` 在新标准下仍可用则保持不变；否则经 `nextSpec.effectiveColorStyle(settings.colorStyle)` 自动收敛为新标准默认项（`supported.first()`）。
- `ColorSchemes.fromSeed(...)` 统一经 `spec.effectiveColorStyle(style)` 解析，确保 `SchemeCmf` 永不因传入非 `SPEC_2026` 崩溃。

## 4. 留给实施与验证

- 先按 `AGENTS.md §7.4` 出 `r20_v2_*` 预览图（纯黑 `SPEC_2025`、纯黑 `SPEC_2026 + CMF`、浅色「色彩标准」3 项菜单、浅色 `SPEC_2025`「色彩风格」4 项原名菜单）供用户确认外观。
- 确认后再执行全量测试更新、定向变异、选择性黄金图重录、五道闸门、Release R8 核对、真机复核与文档（`HANDBOOK.md §6.5` / `AGENTS.md §2 #7` / `README.md`）同步。
