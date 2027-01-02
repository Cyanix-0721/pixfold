# CI 与发版签名及五包 ABI 拆分设计

> **日期**：2027-01-02
> **分支**：`d4/ci-release`
> **状态**：已确认实施（GitHub `release` Environment 已就绪）

## 1. 意图与范围

为 PixFold 接入完整的 GitHub Actions 持续集成与自动签名发版流水线，同时保持本地默认构建、调试单测与真机验证流程不变：

- 新增 `.github/workflows/ci.yml`：PR / push 自动跑 Python 脚本单测、Rust `cargo test` 及 Android 四道闸门（`:app:lintDebug :app:testDebugUnitTest :domain:test :app:assembleDebug`）。
- 新增 `.github/workflows/release.yml`：推送 `v*` 标签自动完成验证、签名打包（`universal` + `arm64-v8a` + `armeabi-v7a` + `x86_64` + `x86`）、硬校验与创建 GitHub Release；支持 `workflow_dispatch` 演练模式（只上传 Artifact，不发公开 Release）。
- 新增 `.github/dependabot.yml`：覆盖 `github-actions`（`/`）、`gradle`（`/android`）、`cargo`（`/rust`，忽略 `jni >= 0.22.0`），全部 `target-branch: "dev"`、每周一 09:00（`Asia/Shanghai`）按组提 PR。
- 固定已核验的最新版 GitHub Actions（2027-01-02 通过 GitHub API 实查）：
  - `actions/checkout@v7`（最新 `v7.0.1`）
  - `actions/setup-java@v6`（最新 `v6.3.0`）
  - `actions/upload-artifact@v7`（最新 `v7.0.2`）
  - `gradle/actions/setup-gradle@v6`（最新 `v6.5.0`；本仓库为 `public`，默认 `enhanced` 缓存免费可用）
  - `Swatinem/rust-cache@v2`（最新 `v2.9.3`）
  - `dtolnay/rust-toolchain@stable`（官方滚动稳定分支）
- 改造 [android/app/build.gradle.kts](../../../android/app/build.gradle.kts)：Gradle 9 Configuration Cache 安全的环境变量签名、按属性注入版本号、可选四架构 ABI 拆包、Rust 构建任务跨平台适配（含 `armv7-linux-androideabi` → `armv7a-linux-androideabi` clang wrapper 映射）。
- 改造 [SettingsScreen.kt](../../../android/app/src/main/kotlin/com/cyanix/pixfold/ui/settings/SettingsScreen.kt)：关于页版本号仅在 `isDevBuild = true`（默认 `BuildConfig.DEBUG`）时追加 `· 开发版` / `· dev build`。
- 补充 `.gitignore`（`*.p12`、`keystore.properties`）并修复 `android/gradlew`、`android/gate.sh` 的 Git 可执行位（`100755`）。

## 2. 版本号方案对比（Approaches）

| 方案 | 计算方式 | 权衡 | 结论 |
| --- | --- | --- | --- |
| **方案 A：SemVer 数学编码** | `MAJOR * 10_000_000 + MINOR * 100_000 + PATCH * 1_000 + STAGE` | 纯函数、零历史依赖（浅克隆准确）；预发布到正式版天然单调递增；无需额外 bump 提交 | **已选** |
| 方案 B：Git 提交计数 | `git rev-list --count HEAD` | 任意标签格式可用，但需全量历史，多分支易撞号且看不出版本对应关系 | 未选 |
| 方案 C：手动修改 + CI 校验 | 每次发版前手改 `build.gradle.kts` 并提交 | 本地代码即反映当前版本，但每次发版多一次手动提交 | 未选 |

`STAGE` 编码（由 `scripts/parse_release_tag.py` 唯一解析与校验）：

- `alpha.N`（`1..199`）→ `100 + N`（`101..299`）
- `beta.N`（`1..199`）→ `300 + N`（`301..499`）
- `rc.N`（`1..498`）→ `500 + N`（`501..998`）
- 正式版（无后缀）→ `999`
- 边界：`0 <= MAJOR <= 209`，`0 <= MINOR <= 99`，`0 <= PATCH <= 99`；拒绝前导零、`N = 0`、空白/换行、缺失 `v` 前缀或非白名单后缀；最大值 `v209.99.99` → `2099999999`（小于 Android `Int` 上限 `2_100_000_000`）。

递增示例：`v0.1.0-alpha.1`（`100101`）< `v0.1.0-beta.1`（`100301`）< `v0.1.0-rc.1`（`100501`）< `v0.1.0`（`100999`）< `v0.1.1`（`101999`）< `v1.0.0`（`10000999`）。

本地默认未传入 `-Ppixfold.versionName` / `-Ppixfold.versionCode` 时维持 `0.1.0-dev` / `1`。

### 2.1 Debug / Release 并存包名（2027-01-02 增补）

- `buildTypes.debug` 配置 `applicationIdSuffix = ".debug"`，并在 `android/app/src/debug/res/values/strings.xml` 将桌面名覆写为 `PixFold Dev`，与正式签名版 `com.cyanix.pixfold`（桌面名 `PixFold`）在同一设备并存、互不冲突。
- `ConfigBackupCodec.BACKUP_APP_ID` 维持 `"com.cyanix.pixfold"` 不变，正式版与开发版 JSON 备份互通。

## 3. ABI 拆包与四架构支持（2027-01-02 扩展）

- 由 `-Ppixfold.enableAbiSplits=true` 开关控制；**本地默认关闭**，继续产出单个 `app-debug.apk` / `app-release-unsigned.apk`（含全部 4 个 ABI），兼容现有 `gate.sh` 与真机装包流程。
- 开启后 `splits.abi` 产出 `arm64-v8a`、`armeabi-v7a`、`x86_64`、`x86` 与 `universal` 五个 APK，共用同一 `versionCode`（GitHub 侧载互切 `universal` 与单架构包不报降级）；不设 `defaultConfig.ndk.abiFilters` 以避免与 `splits.abi` 冲突。
- **2027-01-02 扩展**：初版 `v0.1.0` 仅编译 64 位并通过 `packaging.jniLibs.excludes` 排除 32 位 `.so`；现已移除排除块，Rust 为全部 4 个目标交叉编译 `libpixfold_core.so`（`armv7-linux-androideabi` 映射 NDK wrapper `armv7a-linux-androideabi`），保持 `minSdk = 36`；暂不支持 `riscv64`（stable 无预编译 stdlib 且 `androidx.graphics:graphics-path` 无 `riscv64` `.so`）。

## 4. 安全边界与校验

- **凭据隔离**：正式签名密钥仅存 GitHub `release` Environment Secrets（`ANDROID_KEYSTORE_BASE64`、`ANDROID_KEYSTORE_PASSWORD`、`ANDROID_KEY_ALIAS`），受 `main` + `v*` 保护规则限制；`verify` job 不绑定 `environment`，无法读取签名凭据。
- **临时文件最小暴露**：解码后的 `.p12` 写入 `${{ runner.temp }}/pixfold-release.p12`（`chmod 600`），工作区外落盘并在末尾 `if: always()` 强制删除。
- **Gradle 配置缓存与完整性守卫**：仅用 `providers.environmentVariable(...)` 读取签名变量（不 `.trim()` 密码）；三项变量须同时设置或同时留空，部分缺失直接失败。
- **发布前硬校验**：对五包逐一执行 `apksigner verify --verbose`、`zipalign -c -P 16 -v 4`、ZIP `lib/` ABI 精确隔离断言、`aapt2 dump badging` 版本号核对，确认 `mapping.txt` 保留 `StoredBackupEnvelope` 与 `PixFoldNative`，并生成校验 `SHA256SUMS.txt`。
- **密钥扫描**：提交前/后执行 `betterleaks --redact` 确认零泄露。

## 5. 非目标

- 暂不在 Linux CI 上运行 Roborazzi 视觉回归（现有黄金图录制于 Windows，待首次真实 Actions 跑通后再评估跨系统字形一致性）。
- 不向仓库提交含本机绝对路径（如 `.kdbx` 路径）的签名打包脚本。
- 暂不启用 Google Play App Bundle（`.aab`）。
