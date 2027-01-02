---
name: pixfold-build-gates
description: 在 PixFold 中执行 Gradle 构建、单测、lint、Roborazzi 视觉回归、PITest、代码变异验证、Release R8 产物校验，或提交后推送前执行 betterleaks 密钥扫描时加载。
---

# PixFold 构建、变异与提交闸门

## 1. Gradle 闸门（构建始终在 Windows 侧执行）

经 `android/gate.sh` 调用 Windows 侧 `run-gradle.bat`，避免管道吞退出码与 `tail` 死等 EOF；**勿在外部再套 `| tail`**。

| 宿主 | 调用入口 |
| --- | --- |
| Windows | `& "C:\Users\Administrator\scoop\apps\git\current\bin\bash.exe" android/gate.sh [档位] [参数]`（勿用裸 `bash`，常被 `System32\bash.exe` 占用；`gate.sh` 已设 `MSYS_NO_PATHCONV=1` 防 `/c` 假绿） |
| WSL | `bash -lc 'cd <repo>/android && ./gate.sh [档位] [参数]'`（默认 shell 为 fish，须显式用 bash；若从 Windows 侧调 WSL 则前置 `wsl -d Debian --`） |

| 档位 | 实际执行任务 | 用途 |
| --- | --- | --- |
| `./gate.sh`（可加 `--rerun-tasks`） | `:app:lintDebug :app:testDebugUnitTest :domain:test :app:assembleDebug` | 默认四道闸门 |
| `./gate.sh --visual`（可加 `--rerun-tasks`） | 默认四道闸门 + `:app:verifyRoborazziDebug` | 五道闸门（含视觉回归黄金图） |
| `./gate.sh --record` | `:app:recordRoborazziDebug` | 全量录制黄金图（仅全量更新时使用） |
| `./gate.sh --mutate` | `:domain:pitest` | `:domain` 自动变异测试（报告在 `android/domain/build/reports/pitest/`） |
| `./gate.sh :app:assembleRelease --rerun-tasks` | `:app:assembleRelease --rerun-tasks` | Release R8 构建与混淆产物检查 |

### 判绿三条硬判据
1. 只认 `android/build/gate-last.rc`（为 `0`）与 `android/build/gate-last.log` 的 `BUILD SUCCESSFUL|BUILD FAILED`，**不看后台作业状态**（`cmd.exe` 子进程句柄不关会导致作业常驻 running）。
2. 相关 task 须实际执行（非 `UP-TO-DATE` / `FROM-CACHE`）；涉及关键验收或怀疑缓存时加 `--rerun-tasks`。
3. lint 须零告警（`warningsAsErrors = true` + `abortOnError = true`），判绿看 `rc` 与 `android/app/build/reports/lint-results-debug.xml` 问题数为 `0`，而非 `grep -c warning`。

### 测试计数口径
- 只认 JUnit XML（用 `uv run python` 解析）：`android/domain/build/test-results/test/TEST-*.xml` 与 `android/app/build/test-results/testDebugUnitTest/TEST-*.xml`。
- `:app` 的 `@Test` 总数比 XML 多 1 属正常：`NegativeControlTest` 默认排除，仅 `-PincludeNegativeControl` 运行。

## 2. 定向单测与选择性重录黄金图（PowerShell）

**`cmd.exe` 下禁用 `--tests`**（易静默 0 测试假绿）。需要定向跑单测或只重录少量预期漂移黄金图时，在 PowerShell 直接调用 `run-gradle.bat`：

```powershell
Push-Location android
try {
    .\run-gradle.bat :app:recordRoborazziDebug --tests "com.cyanix.pixfold.ui.VisualRegressionSnapshotTest.settingsScreen_colorSpec2025"
} finally { Pop-Location }
```

- **跑后双核对**：定向测试须确认对应 XML 中 `tests > 0`；选择性重录须立刻核对 `git status --short`，确认仅预期 `.png` 变动。

## 3. Release R8 产物校验

1. 跑 `gate.sh :app:assembleRelease --rerun-tasks` 确认 `rc=0` 与 `0` Kotlin 告警。
2. 用 SDK `build-tools\<版本>\apksigner.bat`（当前 `38.0.0-rc1`）与 `debug.keystore`（`pass:android` / `androiddebugkey`）将 `app-release-unsigned.apk` 签为 `app-release-debugsigned.apk`，并执行 `apksigner verify --verbose`。
3. 检查 `android/app/build/outputs/mapping/release/mapping.txt`：确认 `kotlinx.serialization` DTO（如 `StoredBackup*`、`Companion`、`$$serializer`）与关键路由未误混淆或丢失。

## 4. 变异验证纪律

- **执行顺序**：派给子代理时 commit 须早于变异；主会话自己在提交前完成「变异不足 → 补断言 → 重跑」。
- **备份与还原**：变异前记录目标文件原始 bytes 或 SHA-256，并在同一脚本 `try/finally` 内按原字节还原并核对 SHA-256；**禁止用 `git checkout --` 还原**（会误删未提交改动）。
- **判红口径**：变异前用断言确认目标旧串唯一存在且已替换，运行前删除目标 JUnit XML 防读旧结果；确认 `tests > 0 && (failures + errors) > 0` 才算 `KILLED`。变异存活说明断言无杀伤力，须补强或删掉并注明原因。

## 5. 提交后、推送前密钥扫描（`betterleaks 2.0.2`）

```text
betterleaks git . --redact --revision="origin/dev..HEAD" --include=merges --include=commit-messages
```

- **必须在提交之后执行**（读 git 对象，未提交改动不在范围内；扫工作树需另用 `betterleaks filesystem <path>`）。
- 合并到 `dev` 后把范围换成 `--revision="origin/dev..dev"` 复扫一次。
- **必带 `--redact`**；回报只报 `rule_id` / 路径 / 行号，不复述命中值。
- **判绿口径**：退出码 `0`、`no leaks found`，且输出含非零 `INF scanned ~NNNN bytes`（`scanned ~0 bytes` 或 `incomplete scan` 一律判失败）。通用 flag 与边界见全局 `betterleaks-scanning` 技能。
