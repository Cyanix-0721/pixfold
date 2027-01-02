# 交接：核心迁移（IO+zip → Rust）→ UI 重构

> **性质**：交接笔记（非产品权威；产品决策唯一权威仍以 [`docs/product/HANDBOOK.md`](../product/HANDBOOK.md) 为准）。
> **写于**：2026-12-15 21:58 (+08:00)。本文所有结论在写下那一刻为真，之后可能已变 —— **动手前先核对 `git status` / `git log` / 分支是否还在 / 待办是否已完成**。
> **关联**：[`docs/superpowers/specs/2026-12-15-d4a-d5-ui-redesign-design.md`](../superpowers/specs/2026-12-15-d4a-d5-ui-redesign-design.md)（第二步的 UI 设计规格）
>
> **2026-12-16 更新**：第 1 步**核心迁移 ✅ 已完成**（见 `docs/notes/rust-core-migration.md` §9）。**现在从第 2 步 UI 重构开始**（S0–S9，与 D5 同轮）。
> 动手前先 `git log --oneline -5` / `git status` 核对（`dev` 应含 `c42d32a`）。

---

## 一、执行顺序（两步，不可颠倒）

1. **核心迁移**：把 `domain/pack` 的 zip 读写 + `java.io.File` 那一处抽成 port，然后实现一份 **Rust 版 `ZipCodec`**，安卓端通过 UniFFI 接上。**只迁 IO + zip，不迁纯逻辑。**
2. **UI 重构**：按 `docs/superpowers/specs/2026-12-15-d4a-d5-ui-redesign-design.md` 做（S0–S9）。

用户明确裁决（2026-12-15）：「**只迁 IO + zip：桌面 CLI 复用 Rust 那层，纯逻辑仍用 Kotlin/JVM，迭代快**」。这是选定方案，不是候选。

---

## 二、仓库状态（写本文时）

- 分支 `dev`，领先 `origin/dev` **27 个提交，未推送**（推送归用户，agent 只提交不推送）
- 最新提交 `cecd747 docs(index): 回写 N1 死代码清理的提交号与合并(41f2f90)`
- `git branch --no-merged dev` 为空，无遗留阶段分支

开工第一件事按项目 `AGENTS.md` §0.1 第 4 条开分支（`git branch --show-current` 不能是 `dev`），前缀按 HANDBOOK §9.2 取。

---

## 三、核心迁移的具体范围（已勘明，不要重新调研）

### 3.1 现状读数

| 项 | 数值 |
|---|---|
| `domain` 总行数 / 文件数 | 7743 行 / 60 文件 |
| `domain` 对 `android.*` 的依赖 | **零**（`AdapterBoundaryTest` 每次闸门都守） |
| `app` 总行数 / 文件数 | 26434 行 / 93 文件 |
| `app` 里 `import android.*` 的文件 | **83 个** |
| 测试总行数 | 47765 行（app 141 文件 + domain 66 文件），34 张 Roborazzi 黄金图 |
| `domain` 已有 port 接口 | **12 个** |

### 3.2 需要 Rust 化的只有三个文件

`android/domain/src/main/kotlin/com/cyanix/pixfold/domain/pack/`：

| 文件 | 行数 | 用了什么 |
|---|---|---|
| `CbzWriter.kt` | 257 | `ZipOutputStream` / `ZipEntry` / `CRC32` / `java.io.OutputStream` |
| `CbzMetaRewriter.kt` | 262 | `ZipInputStream` / `ZipOutputStream` / `CRC32` / **`java.io.File`（全 domain 唯一一处）** / `File.createTempFile` |
| `CbzMetaUpdate.kt` | 162 | 同上，含 `CbzMetaUpdater` 接口 |

其余 7 个 `pack` 文件（`PackRunner` / `PackExecutor` / `PackGate` / `PackPreflight` / `PackReportBridge` / `Zip64Assessment` / `CbzWritePlan`）是纯逻辑或已有 port，**不需要 Rust 化**。

**已存在的 port（Rust 直接实现这几个，不改 Kotlin 侧接口）**：
- `PageByteSource`（`CbzWritePlan.kt:72`）— 页字节来源
- `CbzOutputSink`（`PackRunner.kt:30`）— 输出落点
- `CbzMetaUpdater`（`CbzMetaUpdate.kt:146`）— 元数据重写

**要新建的 port**：`SpillStore` —— 替掉 `CbzMetaRewriter` 里唯一那处 `java.io.File spillDir` + `File.createTempFile`（`CbzMetaRewriter.kt:6,93,153,187,202`）。

### 3.3 关键实现约束（改之前必须知道）

- **全部 STORED，不压缩**（`zip.setLevel(0)`），与参考脚本一致。STORED 要求预先给出 size 与 CRC —— 这正好强制「内容已在手里」，与领域层无副作用相合。
- **`ComicInfo.xml` 恒为第 0 条**，页序紧随其后。
- **`timeMillis` 必须为正**，由调用方显式给定以保证可复现（`CbzWriter.write` 里有 `require`）。
- **Zip64**：大归档走 Zip64 EOCD，`version_needed=45`。已有 `Zip64Assessment.kt` 处理判定。
- **`domain` 零三方依赖是刻意约定**（HANDBOOK §8.1）。引入 Rust crate 属破例，需在文档里写明理由。

### 3.4 验收判据（现成的，直接用）

- `CbzReaderCompatTest.kt`（263 行，9 项）：全走 `ZipFile`（读中央目录，和真实阅读器一样），断言条目顺序、STORED、CRC、size、JPEG SOI/EOI、XML 可解析。
- `CbzStreamingTest.kt`（379 行）：覆盖生产流式路径。
- `PackEndToEndTest.kt`（377 行）：端到端。
- 真机：产出的 `.cbz` 能在 Kuro Reader 打开（历史已验过 4.73 GiB / 1599 页）。

**Rust 版必须让这些测试原样通过** —— 这是最强的等价性证明。

### 3.5 一个已知的坑

项目里**目前没有任何 NDK / Cargo 配置**（已核：无 `Cargo.toml`、无 `externalNativeBuild`、无 `abiFilters`）。Rust 接入要从零搭工具链。

---

## 四、UI 重构（第二步）

完整方案见 [`docs/superpowers/specs/2026-12-15-d4a-d5-ui-redesign-design.md`](../superpowers/specs/2026-12-15-d4a-d5-ui-redesign-design.md)。**不要重新设计，直接读它。**

要点速览（细节以规格为准）：
- 主对象是**图集 Collection**；两条终点：`整理到文件夹`（当前工作区原地，不新建）｜`打包成 CBZ`
- 首页 = 工作区处理台（默认落「待整理」，书架是确认态）；顶层三块：工作区 / 图集工作台 / 活动
- 图集工作台三段：页面 / 信息 / 交付，底部只有一个「预览变更」
- 落地顺序 S0–S9：S0 先出图 → S1 骨架 → S2 SourceProbe → S3 两种终点拆分 → S4 多系列批处理 → S5 规则台+模板 → S6 活动中心 → S7 改书 → S8 分享入口 → S9 视觉清扫

**`AGENTS.md` §7.4 硬约束**：UI 改动**先出图给用户看**，用户确认后再请求真机授权，最后才补测试。

---

## 五、这一轮已澄清、不要重问的事

用户在本会话中逐条裁决过：

1. **D4a 与 D5 同轮一起做**，UI 按最终形态一次设计到位，不为 D5 二次返工。
2. **现阶段完全不考虑 iOS**，但设计时注意抽象，为可能的 iOS 端留余地。
3. **不要 Compose Desktop**。桌面 GUI 如果真做，倾向 Tauri（Rust 后端 + Web 前端），不复用 Android UI 代码。
4. **MCP 部分不包括移动端**，只在桌面 / 服务端。
5. **主战场是「一个工作区里一堆没处理的系列」的批处理**；单独改 1 本很少，且多从系统分享直入。
6. **图片整理不会打包 CBZ**，产出就是整理好的文件夹；后期还会加/删/换，要在文件管理器里随手能拿到。
7. **产出文件夹 = 当前工作区**，不新建文件夹、不搬目录、不改层级。文件层面的初步整理用户自己在文件管理器做。
8. **分享文件夹不可行**（Android 没有分享目录树的 Action）；文件夹走 app 内现有的「切换工作区 → 添加文件夹…」。用户已明确：「不能算了，直接打开应用选工作区也可以」。
9. **「书架」= 当前工作区的已确认图集总览，不跨工作区**。工作区是唯一的范围/权限边界。
10. **CB7 / CBR / CBT 不做**。用户下载源几乎都是 zip。只需在遇到时给一句「这个格式暂不支持，先解压成文件夹」的明确提示。
11. **`＋ 导入` 是提案里自造的新入口名，不是现状**。现状入口是「当前工作区 [切换]」→ 工作区弹窗 →「添加文件夹…」（`PixFoldApp.kt:285` 的 `ActivityResultContracts.OpenDocumentTree()`）。规格已改回现成入口。

---

## 六、环境与工具

- 宿主 Windows；Gradle 经 Git Bash 调 gate.sh：
  `& "C:\Users\Administrator\scoop\apps\git\current\bin\bash.exe" android/gate.sh --visual --rerun-tasks`
- 设备 PJX110 / Android 16 / 1264×2780 / 560dpi（361×794dp），无线 `192.168.1.1:4444`，adb 在 Windows PATH
- **真机授权粒度 = 每一次真机操作**，同一轮内第二次连设备也要重新问
- 真机工作区 `test` 是**真实未整理漫画**，不写演示数据；会动设备文件的动作（打包、改名、更新元数据）动手前先问

---

## 七、建议加载的 skills

开工前按顺序调用 `skill` 工具：

1. **`using-superpowers`** — 会话开始先建立技能查找规范
2. **`brainstorming`** — 迁移的具体切法（Rust 边界画在哪、UniFFI 还是手写 JNI、错误类型怎么映射）还需设计讨论
3. **`writing-plans`** — 迁移是多步骤任务，需要可执行计划
4. **`using-git-worktrees`** — 多文件改动，开工第一个动作是开分支
5. **`test-driven-development`** — 迁移必须红→绿
6. **`pixfold-build-gates`** — 四道闸门的跑法与判绿口径（只看 `android/build/gate-last.rc` 与 `BUILD SUCCESSFUL`，不看作业状态）
7. **`pixfold-device-testing`** — 需要真机核对时（每次单独授权）
8. **`pixfold-live-ui`** — 做 UI 重构时要出图给用户看
9. **`verification-before-completion`** — 声称完成前
10. **`finishing-a-development-branch`** — 收尾合并

UI 重构阶段额外需要 **`frontend-design`**。

---

## 八、还没做、别当成已完成

- **V0 真机核对**：主体已验完并回写任务面板，但**文档（`docs/notes/d4-m3e-ui-polish.md` §5 + `docs/INDEX.md` 台账）尚未回写**。用户当时指示跳过第三趟与单独两项，已在任务面板标 `retired`（**不等于通过**），回写时要写明「用户指示跳过，未验」。
- **UI 重构**：只有设计规格，零代码。**← 下一步（与 D5 同轮）**
- ✅ **核心迁移**：**已完成（2026-12-16）**，见 `docs/notes/rust-core-migration.md` §9（真机 isAvailable / rewriteCbz / writeCbz 通过）。

---

## 九、用户沟通偏好

- 中文，短句，先给结论
- 不接受「我以为」——判断错了当面说，撤回结论
- 不要为了显得能干而编造已执行的操作
- 每次完成任务主动提醒提交，但**不得在真机核对前宣布完成**
- 任务面板每完成一步立刻更新，不攒批
