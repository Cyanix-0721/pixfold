---
name: pixfold-device-testing
description: 在 PixFold 中需要连接 Android 真机（PJX110）验证 UI 布局、视觉、动效、SAF 或 Live Updates，或判断某项结论能否离线验证时加载；未取得用户当次授权前不得连接设备。
---

# PixFold 真机核对规约

真机核对是「修复自证三层」（领域单测 → UI 层断言 → 真机实证）的第三层。

## 授权（硬约束）

动设备前必须先取得用户明确授权。**授权粒度是「每一次真机操作」**——不继承上一轮，也不继承同一轮内更早那次操作的授权。未获当次授权时仅执行离线层并汇报。

## 设备与安装入口

- **入口**：Windows 宿主直接 `adb ...`；WSL 宿主经 `cmd.exe /c adb.bat ...`（WSL 不装 adb）。
- **固定设备**：`adb connect 192.168.8.3:4444`；`PJX110` / Android 16 / `1264×2780px` / `560dpi`（`361dp × 794dp`），系统 locale `zh-CN`。
- **唤醒常亮**：`input keyevent KEYCODE_WAKEUP` → `input keyevent 82` → `svc power stayon true` → `logcat -b crash -c`。
- **安装**：
  - 最终验收首选 Release R8 签名包：`adb -s <serial> install -r android/app/build/outputs/apk/release/app-release-debugsigned.apk`
  - 日常调试用 Debug 包：`adb -s <serial> install -r android/app/build/outputs/apk/debug/app-debug.apk`（包名 `com.cyanix.pixfold.debug`、桌面名 `PixFold Dev`，可与正式签名版 `com.cyanix.pixfold` 并存）
- **启动**：`adb -s <serial> shell monkey -p com.cyanix.pixfold -c android.intent.category.LAUNCHER 1`（Debug 并存包改用 `com.cyanix.pixfold.debug`；`input keyevent 4` 可能直接退出应用）。

## 取证与产物路径

- 设备端临时产物仅写 `/data/local/tmp/`（**绝不写 `/sdcard` / `/storage/emulated`**）。
- 宿主机拉取至当前会话产物目录（或已 gitignored 的 `android/artifacts/`，`android\dumpui.bat NAME`），**不写入被跟踪的仓库目录**。
- 每次点击前重新 dump UI XML 读取实时 `bounds`；汇报须给出坐标、尺寸、状态与日志读数。

## 已知 ADB 坑

- **手势边缘**：`input swipe` 起点 `x=1200` 会触发系统返回手势，应用内滑动用 **`x ≤ 1000`**。
- **中文 IME**：`adb shell input text` 抛 `NullPointerException`，只能输 ASCII；点击按钮前先按 ESC（`input keyevent 111`）收起键盘。
- **长按**：`input swipe` 不触发长按，改用 `input draganddrop`。
- **管道**：WSL 经 `cmd.exe /c "adb.bat … | grep …"` 会被吞管道，把管道放在宿主 shell 侧。
- **真实数据安全**：`test` 工作区存真实漫画，核对只读不造假数据；任何写盘动作前先确认（见 `AGENTS.md` §5.3）。

## 收尾（每次必做）

1. 记录 `adb -s <serial> logcat -b crash -d`（确认零 PixFold 崩溃行）。
2. `adb -s <serial> shell "rm -f /data/local/tmp/*.xml /data/local/tmp/*.png"` 并校验 `ls ... | wc -l` 返回 `0`。
3. `adb -s <serial> shell svc power stayon false` 与 `adb -s <serial> shell am force-stop com.cyanix.pixfold`。

## 离线 vs 真机判定表

| 结论类型 | 能否离线断 | 说明 |
| --- | --- | --- |
| 领域逻辑（排序 / 命名 / 元数据 / `ZipFile` 兼容） | ✅ `:domain:test` | 第一层 |
| 结构 / 接线（节点存在、点击推进、槽位顺序） | ✅ Compose UI 测试 | `getBoundsInRoot()` 可反映 `graphicsLayer` 缩放 |
| 日常布局「放得下 / 折行 / 溢出 / `fontScale` / `>=48dp`」 | ✅ `@GraphicsMode(NATIVE)` | Skia + Minikin 真实测宽（`zh-rCN`/`en-w361dp-h794dp-560dpi`）；LEGACY 模式 ~0 宽打桩属假保障 |
| 近边缘（`<5%` 视口裕度）OEM 字体临界布局 | ❌ 需真机抽验 | ColorOS `OnePlus Sans` 与 AOSP `NotoSansCJK` 存在字宽差 |
| 视觉规格（底色 / 描边 / OLED 纯黑 / 动态取色） | ⚠️ NATIVE 黄金图 + 真机 | 壁纸动态取色与 OLED 观感须真机确认 |
| 大体积流式打包与内存压测（1 GB+ Zip64 / 堆限制） | ❌ 只能真机 | 需真实存储与堆限制 |
| OEM SAF 怪癖（自动改名 / 权限持久 / `StatFs`） | ❌ 只能真机 | 离线测试无法替代真实 DocumentsProvider |
| Android 16 Live Updates 通知渲染 | ❌ 只能真机 | 需真实 SystemUI 渲染 |
| 中文 IME 软键盘 / 边缘手势冲突 | ❌ 只能真机 | 需真实输入法与系统手势 |
| 动画观感 / 60·120Hz 流畅度 | ❌ 只能真机（用户判定） | 观感由用户拍板 |
