# PixFold

简体中文 | [English](README.en.md)

图片整理与 CBZ 制作工作台（**GUI 只做 Android 16+ 原生应用**，`minSdk = 36`；Windows / Linux 仅作命令行退路）。

PixFold 把「图片排序、命名结构、漫画分组、CBZ 元数据、输出策略」这些需要人工判断的步骤，做成可预览、可逐项编辑、可批量设置后单项覆盖、执行前可审阅完整计划的流程；自动化只提出建议，最终结果由用户确认。

> 当前状态：**Android MVP 与核心增强已全部完成（发版就绪）**——D0–D4（含 D4a UI 闭环与 D4b 真实文件闭环）、工作流 A/B/C、Rust 核心迁移、D5 核心增强项与 GitHub Actions 自动签名发版链均已完成验收。逐轮台账见 [`docs/INDEX.md`](docs/INDEX.md)，产品权威见 [`docs/product/HANDBOOK.md`](docs/product/HANDBOOK.md)。

## 功能概览

- **扫描 / 决策 / 执行分离**：扫描阶段不改文件，确认完整计划后才执行；默认保留源文件，删除须独立确认并列出影响范围。
- **双终点工作台与多系列批处理**：待整理目录树与 3 列书架联动，清晰拆分「整理到文件夹」与「打包为 CBZ」两条终点，支持多选、系列全选、批量设置/打包/更新元数据。
- **图片排序与命名模板**：缩略图预览、自然排序、拖拽重排、逐项固定位置；可编排命名组件并跨工作区保存/收藏命名模板。
- **CBZ 元数据、格式与 Zip64**：支持 12 种常见图片格式与 32B 魔数嗅探；逐卷编辑 `ComicInfo.xml`（含 `<Tags>`、`<PageCount>` 与第三方未知标签无损保真）、常用标签库及就地更新元数据（工作流 C），支持 Zip64 流式大包写入与重写。
- **改书重打包与系统分享**：支持已有 CBZ 的页面添加、替换、删除与差异重打包；支持系统 `ACTION_SEND` / `ACTION_SEND_MULTIPLE` 单/多本 CBZ 与多图流式导入、临时缓存管理。
- **书架筛选、活动历史与备份**：放大镜折叠四维筛选（关键词 / 状态 / 系列 / 标签 AND 交集）并按需探测 CBZ；按日分组活动历史、撤销与仅重试失败项；JSON 导出/导入设置、命名模板与标签库（合并保留 / 完全覆盖），统一恢复默认设置。
- **Android 16 体验与 Material 3 Expressive**：`material3 1.5.0` 正式版 + `material-color-utilities 6.1.0`（支持 `SPEC_2021`/`SPEC_2025`/`SPEC_2026` 与 `CMF` 联动）、深色与纯黑 OLED 模式、动态取色、Live Updates 实时进度通知、横屏/平板双栏与全局忽略挖孔留白开关。

## 路线（ROADMAP）

- **D0 需求与样例固化** — ✅ 完成
- **D1 交互原型** — ✅ 完成（就地演进为 D4 基座）
- **D2 平台能力（Android SAF）** — ✅ 完成
- **D3 领域核心与打包** — ✅ 完成
- **D4b 真实 CBZ 产出** — ✅ 完成
- **工作流 A/B/C**（整理 / 打包 / 就地更新 CBZ 元数据）— ✅ 完成
- **Rust 核心迁移（IO + ZIP）** — ✅ 完成
- **D5 核心增强项**（批处理、模板、活动中心、改书、分享、标签库、检索筛选、JSON 备份、忽略挖孔）— ✅ 完成（远期留待桌面正式 CLI + MCP 与跨设备云同步）
- **D4a UI 闭环与打磨** — ✅ 完成（2027-01-02）
- **发版（`dev` → `main`）** — 🚀 已发布 `v0.1.0`（后续版本已扩展为四架构 `arm64-v8a`/`armeabi-v7a`/`x86_64`/`x86` + `universal` 五包 ABI 拆分）

## 架构

- **`android/`**：Android 工程（`com.cyanix.pixfold`，`compileSdk = 37.2`、`minSdk = 36`）。`domain/` 为纯 Kotlin JVM（排序、命名、元数据、打包与计划等领域逻辑，零 Android 依赖）；`app/` 为 Jetpack Compose UI 与平台层（SAF、Coil 缩略图、Live Updates 服务、JSON 备份）。
- **`rust/pixfold-core/`**：Rust 核心库，负责 ZIP 写入、CBZ 流式重写、CRC32 计算与 JNI 桥接（含 `proptest` 属性对抗测试）。
- **`scripts/`**：`live_preview.py`（免手机 SSE UI 预览画廊）、`parse_release_tag.py`（SemVer 发版标签解析）及两个历史 Python 参考脚本（`batch_rename_images.py`、`batch_pack_cbz.py`，非最终规范）。
- **`docs/`**：产品权威、阶段留痕、调研与规格计划（详见文末）。

## 构建与验证

构建、Android SDK 与 adb 统一运行在 **Windows 侧**：

```powershell
# 编译 Debug APK
.\android\run-gradle.bat :app:assembleDebug

# 跑 Rust 宿主核心单测
cargo test --manifest-path rust/pixfold-core/Cargo.toml

# 跑五道闸门（lint + app/domain 单测 + Debug APK + Roborazzi 黄金图校验）
& "<Git>\bin\bash.exe" android/gate.sh --visual --rerun-tasks
```

- **开发环境前置**：JDK 21（`.mise.toml` 管理 `temurin-21`）、Android Studio / SDK（`android-36`/`37.2`、platform-tools、NDK r30 `30.0.16248370`）、Rust `stable`（`aarch64-linux-android`、`armv7-linux-androideabi`、`x86_64-linux-android`、`i686-linux-android`）及 Windows 下的 **Visual Studio Build Tools 2026**（VCTools）。完整安装步骤、环境变量与踩坑详见 [`docs/notes/environment.md`](docs/notes/environment.md) §12。

## 文档

- [`docs/INDEX.md`](docs/INDEX.md)：文档地图与历轮台账。
- [`docs/product/HANDBOOK.md`](docs/product/HANDBOOK.md)：产品决策唯一权威（定位、约束、工作流、领域模型、路线与验收）。
- [`docs/notes/environment.md`](docs/notes/environment.md)：开发环境实况与工具链说明（§12）。
- [`docs/notes/decisions-archive.md`](docs/notes/decisions-archive.md)：已裁决问题台账（§11 第 1–18 条）。
- [`docs/notes/rust-core-migration.md`](docs/notes/rust-core-migration.md)：Rust 核心迁移实施笔记。
- [`docs/phases/`](docs/phases/) / [`docs/superpowers/`](docs/superpowers/)：各阶段留痕、设计规格与实施计划。

## License

[MIT](LICENSE) © Cyanix-0721
