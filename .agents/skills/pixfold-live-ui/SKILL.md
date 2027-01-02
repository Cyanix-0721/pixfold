---
name: pixfold-live-ui
description: 修改 PixFold Compose UI、主题或组件后，需要免手机离线渲染静态预览图或在浏览器画廊对比像素差异时加载。
---

# PixFold 离线 UI 预览

> 原 `src/debug/` 展示页、`live_device.py` 与 Compose Preview 侧栏入口已随 `e29573c`（2026-12-07）移除；现行预览统一走以下两条离线通道。动效、动态壁纸取色与真机触控手感须按 `pixfold-device-testing` 获当次授权后上机核对。

## 通道 1：本地 SSE 画廊（`scripts/live_preview.py`）

输出至 `android/app/build/live-preview/`（已 gitignored），不改动 `src/test/snapshots/` 黄金图。

| 用途 | 命令 |
| --- | --- |
| 启动本地画廊（默认 `127.0.0.1:4173`） | `uv run scripts/live_preview.py serve --open` |
| 定向渲染并刷新浏览器 | `uv run scripts/live_preview.py render [target]` |
| 监听 `src/main` 变更自动重渲 | `uv run scripts/live_preview.py watch [target]` |

- 可用分组：`all`、`home`、`settings`、`chips`、`workflows`、`plan`、`dialogs`、`bench`、`landscape`（或直接传方法子串）。
- 判绿口径：命令退出码 `0` 且 `android/app/build/live-preview/status.json` 中 `"state": "ok"`、`"executed" > 0`。

## 通道 2：Roborazzi 定向预览出图（`-Dpixfold.preview.outDir`）

修改新 UI 或弹窗后，按 `AGENTS.md` §5.1 先出图给用户目视确认时使用，直出 PNG 至会话产物目录（不污染仓库与黄金图）：

```powershell
$outDir = "<会话产物目录>\rXX_previews"
New-Item -ItemType Directory -Force -Path $outDir | Out-Null
Push-Location android
try {
    .\run-gradle.bat :app:recordRoborazziDebug "-Dpixfold.preview.outDir=$outDir" --tests "<预览测试类>.<方法通配符>"
} finally { Pop-Location }
```

- 预览测试类须以 `Assume.assumeTrue` 门控 `pixfold.preview.outDir`（默认 `gate.sh` 下跳过，不计入失败）。
- 判绿口径：退出码 `0`、目标 PNG 已落盘且逐张目视核对无裁切/重叠/低对比度。
