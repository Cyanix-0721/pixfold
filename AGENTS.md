# AGENTS.md — PixFold（项目级）

> PixFold：图片整理与 CBZ 制作工作台（**GUI 只做 Android**，Windows / Linux 仅作 CLI）。产品定位、约束、领域模型、路线与验收的唯一权威是 [`docs/product/HANDBOOK.md`](docs/product/HANDBOOK.md)；当前阶段以 HANDBOOK §9.1 为准。
>
> **当前阶段：MVP（D0–D4 + D5 核心增强）已完成，发版就绪**（CI 签名发版链已接入，`dev → main` 准备发布首个正式版）。逐轮裁决、缺陷、闸门读数与变异结果查 [`docs/INDEX.md`](docs/INDEX.md)「历轮台账」，阶段留痕查 `docs/phases/`。
>
> 头部只放「当前阶段一句话 + 指针」；会话 / 换机交接用 `/handoff` 生成临时文档，历史进度不进头部。

## 0. 开工前置与机械锚点

动手前的第一个动作是加载对口 skill（调用技能工具或直接读对应 `SKILL.md`），先于读写代码或执行命令。读源码、建任务面板或用户已拍板，均不替代加载对口 skill。技能名无 `superpower-` 前缀（如 `brainstorming`、`writing-plans`、`executing-plans`、`test-driven-development`、`systematic-debugging`、`verification-before-completion`、`finishing-a-development-branch`、`using-git-worktrees`）。仅用户当回合明确说「跳过 skill」时豁免。

1. **任务面板**（`update_steps` / `todo_write`）：开工建全量清单，**第 1 项写明本轮使用的 skill 名**；每步完成后立即更新面板再启动下一步；用户当回合要求的收尾命令（如关机）挂进最后一项并实际发出。
2. **先开分支**（`using-git-worktrees`）：任何多文件、功能或文档改动前先从 `dev` 开 `d4/<topic>` 分支（`git branch --show-current` 不得是 `dev`）；唯一豁免是用户当回合明说直接在 `dev` 上改。
3. **真机按次授权**：每次连接真机单独请求当次授权，不跨轮或同轮沿用（详见 `pixfold-device-testing`）。
4. **闸门判绿三硬判据**：看 `android/build/gate-last.rc` 与 `BUILD SUCCESSFUL|BUILD FAILED`（不看后台作业状态）；相关 task 非 `UP-TO-DATE`/`FROM-CACHE`（必要时加 `--rerun-tasks`）；lint 看 `rc` 与 `lint-results-debug.xml` 零问题（详见 `pixfold-build-gates`）。
5. **子代理与后台任务收口**：派发前记下 ID / 范围，等待期保持工作树只读，以终态通知为准（勿凭 `git status`/mtime 判断死亡），同一 Task 不重复派发；派给子代理时 commit 早于变异；收工前确认子代理与后台任务清单已清空（`manage_subagents`/`manage_task` 或宿主等价工具）。

> 历年失效案例与裁决依据归档在 [`docs/notes/pixfold-agent-纪律台账.md`](docs/notes/pixfold-agent-纪律台账.md)；正文只保留可执行规则。

## 1. 文档层级与变更路由

- [`docs/product/HANDBOOK.md`](docs/product/HANDBOOK.md)：产品决策唯一权威（定位 / 约束 / 工作流 / 领域模型 §5 / 技术栈 §8 / 路线 §9 / 验收 §10）。
- [`README.md`](README.md)（中文默认）/ [`README.en.md`](README.en.md)（英文镜像）：项目门面，须与 HANDBOOK 一致。
- [`docs/INDEX.md`](docs/INDEX.md)：文档地图与历轮台账，新增文档须在此登记一行。
- `docs/phases/`：各阶段实现留痕；`docs/notes/`：调研、环境实况（`environment.md` §12）、裁决归档（`decisions-archive.md`）与纪律台账。
- `docs/superpowers/`：D1–D5 设计规格（`specs/`）与实施计划（`plans/`）。
- `android/`：Android 原生工程（`com.cyanix.pixfold`），`domain/` 纯 Kotlin JVM + `app/` Compose。
- `rust/pixfold-core/`：Rust 核心库（ZIP 写入、CBZ 流式重写、CRC32、JNI 桥）。
- `scripts/`：`live_preview.py`（离线预览画廊）、`parse_release_tag.py`（SemVer 发版标签解析）及两个非规范参考 Python 脚本（`batch_*.py`）。
- `.mise.toml`：工具版本声明（纯配置，说明见 `docs/notes/environment.md` §12.2）。
- 归档分支 `archive-flutter-verify`：旧原型整树快照（仅溯源用）。

**变更路由**：领域术语 / 决策 / 约束先回写 `docs/product/HANDBOOK.md`；凡改变「当前阶段 / 状态 / 主栈基准」，同步更新本文件头部与 `README.md` + `README.en.md`；环境变动回写 `docs/notes/environment.md` §12；每轮完成结果记入 `docs/INDEX.md` 历轮台账。

## 2. 不可违背的产品约束

1. **扫描、决策、执行分离**：扫描/预览阶段不改文件；执行前给出完整计划供用户确认。
2. **建议 ≠ 事实**：自动识别的排序、名称、卷号、语言必须可见、可改。
3. **预览是主工作区，不是日志**。
4. **批次统一 + 逐项例外**：批量设置后允许单项覆盖。
5. **破坏性动作可解释**：默认保留源文件；删除须独立确认并列出影响范围。
6. **Android SAF 优先验证**：目录授权、遍历、读写、缩略图、后台任务。
7. **UI 符合最新 Material Design**（HANDBOOK §6.5）：使用 material3 语义角色（颜色/排版/形状），不硬编码；支持深色/纯黑模式；动态取色；触控 ≥48dp；纯图标按钮给 `contentDescription`。当前应用 **`minSdk = 36`（Android 16）**，`material3 1.5.0` 正式版显式覆盖 BOM 启用 M3E（构件自身支持 minSdk 24），配色算法用 `material-color-utilities 6.1.0`（支持 `SPEC_2021`/`SPEC_2025`/`SPEC_2026` 与 `CMF`）。

## 3. 领域词汇与当前阶段红线

- 设计与实现讨论统一使用 `HANDBOOK.md` §5 领域词汇；术语冲突先与用户确认再回写 HANDBOOK。
- `android/` 即 MVP 基座，**就地演进**，不另起新工程；不把 `scripts/batch_*.py` 当作最终规范照搬；不用 `mise use -g` 改全局工具声明。
- 交互与数据改动须过「**修复自证三层**」：领域单测 → UI 层断言 → 真机实证。

## 4. 脚本与仓库约定

- **脚本**：Python ≥3.10，PEP 723 内联依赖，用 `uv run scripts/<名>.py …` 运行；含文件操作的脚本先说明影响范围并优先 dry-run。
- **语言**：与用户交流用中文；`README.md` 中文默认 + `README.en.md` 英文镜像，修改门面须两份同步；其余仓库文档与 Conventional Commits 描述用中文。
- **忽略项**：`.agents/*`（白名单放行 `!.agents/skills/`）。
- **分支模型**：`dev` 为开发主线 → `d4/<topic>` 功能分支（完成即 `--no-ff` 合回 `dev` 并删除）；`dev` 达标后合入 `main` 发版。**agent 只提交不推送**，推送由用户自行执行。

## 5. 每轮固定流程与真机规约

用户可当回合覆盖；未覆盖时按改动类型选对应序列执行：

### 5.1 两类改动流程

- **逻辑 / 数据 / 缺陷修复**：
  `1. 对齐依据（HANDBOOK + docs/INDEX 对应规格） → 2. 红→绿（TDD + 闸门） → 3. 变异验证 → 4. 真机核对（当次授权） → 5. 回写文档 → 6. 展示改动集并主动问提交 → 7. 提交 → 提交后扫密钥 → 合回 dev 并删分支 → 回写合并提交号`
- **UI 外观 / 布局改动**（2026-12-08 裁决：避免先写断言固化未审阅外观）：
  `1. 对齐依据 → 2. 改码并离线出图给用户目视确认（pixfold-live-ui） → 3. 真机核对（当次授权） → 4. 补测（红→绿 + 黄金图） → 5. 变异验证 → 6. 回写文档 → 7. 展示改动集并主动问提交 → 8. 提交 → 提交后扫密钥 → 合回 dev 并删分支 → 回写合并提交号`

**汇报与提醒边界**：前置未绿（含待真机核对）时说明还差什么；前置全绿时列出改动集与行数，主动询问「现在提交，还是继续下一个需求一起提交？」，不替用户决定攒批。

### 5.2 项目级 skill（`.agents/skills/`）

- **`pixfold-build-gates`**：Gradle 四/五道闸门、定向测试与选择性重录黄金图、Release R8 / `mapping.txt` 校验、变异验证纪律、提交后 `betterleaks` 扫描。
- **`pixfold-device-testing`**：Android 真机（`PJX110`）当次授权、ADB 坑、收尾清理、离线 vs 真机判定表。
- **`pixfold-live-ui`**：免手机浏览器画廊（`live_preview.py`）与 Roborazzi `-Dpixfold.preview.outDir` 定向预览出图。

### 5.3 真机工作区真实数据守则（2026-12-06 裁决）

1. 设备 `test` 工作区存真实漫画，真机核对一律使用真实数据，**不往设备写入测试/演示数据**。
2. 规模测试数据仅在仓库测试夹具（`domain/src/testFixtures`）构造。
3. 打包、改名、更新元数据等写设备文件的动作，动手前先向用户确认。
4. 装 APK、点按、截图与 `/data/local/tmp` 临时产物属只读核对，收尾按 `pixfold-device-testing` 清理。
