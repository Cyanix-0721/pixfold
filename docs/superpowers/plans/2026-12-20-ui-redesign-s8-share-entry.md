# S8 分享入口（单/多本 CBZ、ZIP、多图直达工作台）实施记录

> 状态：**已完成离线实施、视觉自检、单测与双变异验证（待真机核对）**  
> 依据：[2026-12-15-d4a-d5-ui-redesign-design.md](../specs/2026-12-15-d4a-d5-ui-redesign-design.md) §4.7 / §4.9  
> 分支：`d4/ui-redesign`

## 1. 目标与边界

- 实现 `ACTION_SEND` / `ACTION_SEND_MULTIPLE` 外部只读分享入口：
  - 单个 `.cbz` / `.zip`（含 MIME 错标为 `application/zip` 或 `*/*` 的情况）跳过首页，直达图集工作台并触发中央目录异步探测；
  - 多本 `.cbz` / `.zip` 先落「收到 N 本」列表页，点选任一本进入对应工作台；
  - 一张或多张图片合并为「分享散图」集合直达工作台；
  - 全部不支持的文件给出 SAF 目录授权边界说明并引导回到工作区处理台。
- 严格遵守边界：不碰 `android/domain/{sort,naming,pack,comic}`、`SchemeEditor.kt`、`android/app/src/test/snapshots/`；不申请 `MANAGE_EXTERNAL_STORAGE`；不修改外部原文件，拷贝至 `cacheDir/shared_imports/<batchId>/` 并在顶部展示来源与只读提示条；保存导出时通过 `OpenDocumentTree` 另选 SAF 目录。

## 2. 变更清单

### 领域层（`:domain`）
- `android/domain/src/main/kotlin/com/cyanix/pixfold/domain/bench/ShareImportState.kt`：纯 Kotlin 分类器 `classifySharedItem`（扩展名优先 + MIME 兜底）、路由计划 `ShareImportPlan`、`buildShareImportPlan`。
- `android/domain/src/test/kotlin/com/cyanix/pixfold/domain/bench/ShareImportStateTest.kt`：9 项单测（`.cbz` 错标 MIME、`.zip`、图片与 SVG 排除、单本直达、多本列表、多图归组、混合计数、不支持兜底）。

### 平台层与清单（`:app`）
- `android/app/src/main/AndroidManifest.xml`：`MainActivity` 新增 `ACTION_SEND` / `ACTION_SEND_MULTIPLE` `<intent-filter>`（`application/vnd.comicbook+zip`、`application/zip`、`image/*`、`*/*`）。
- `android/app/src/main/kotlin/com/cyanix/pixfold/data/ShareIntentParser.kt`：SDK 36 类型安全 `getParcelableExtra` / `getParcelableArrayListExtra`、`ClipData` 兜底、`clearShareIntentExtras`、来源包名与标签解析、过期缓存清理、流式拷贝至暂存目录，以及无扩展名 + 泛型 MIME 时的文件头魔数嗅探兜底（ZIP 中央目录校验 `ComicInfo.xml` 区分 CBZ/ZIP + PNG/JPEG/GIF/WebP）。
- `android/app/src/main/kotlin/com/cyanix/pixfold/data/saf/ZipArchiveReader.kt` & `SafPackPlatform.kt`：支持 `file://` URI 直接通过 `ParcelFileDescriptor` / `FileInputStream` 只读访问暂存副本。
- `android/app/src/main/kotlin/com/cyanix/pixfold/MainActivity.kt` & `AndroidManifest.xml`：声明 `android:launchMode="singleTop"` 对齐 `onNewIntent` 与通知 `FLAG_ACTIVITY_CLEAR_TOP`；`onCreate`（`savedInstanceState == null`）与 `onNewIntent` 解析并清空分享参数，透传 `incomingShare` 状态。
- `android/app/src/main/kotlin/com/cyanix/pixfold/PixFoldApp.kt`：冷启动后台 `LaunchedEffect(Unit)` 顺带执行 `cleanupStaleSharedImports(context.cacheDir)` 清理超 24h 临时副本。
- `android/app/compose_stability.conf`：登记 5 个 S8 不可变领域类型。

### 界面与导航（`:app`）
- `android/app/src/main/kotlin/com/cyanix/pixfold/nav/PixFoldRoutes.kt`：新增 `ShareImportRoute`。
- `android/app/src/main/kotlin/com/cyanix/pixfold/ui/bench/ShareImportScreen.kt`：`ShareSourceBanner`、`ShareLandingScreen`（多本列表 + 不支持引导）。
- `android/app/src/main/kotlin/com/cyanix/pixfold/ui/bench/CollectionWorkbenchScreen.kt`：挂载顶部 `ShareSourceBanner`；分享未选 SAF 另存目录时在 CBZ 交付区给出引导卡。
- `android/app/src/main/kotlin/com/cyanix/pixfold/PixFoldApp.kt`：接入分享路由直达、`OpenDocumentTree` 另存目录选择、无工作区下直接探测分享归档。
- `android/app/src/main/res/values/strings_bench.xml` & `values-zh/strings_bench.xml`：新增 16 组对称中英字符串。

### 预览与测试
- `android/app/src/test/kotlin/com/cyanix/pixfold/ui/bench/S8ShareImportRenderTest.kt`：3 场景 × 纯黑/浅色 6 张离线截图（经 r1–r3 目视收紧换行与孤字）。
- `android/app/src/test/kotlin/com/cyanix/pixfold/ui/bench/S8ShareImportTest.kt`：10 项 UI 交互与平台单测（无 `@GraphicsMode(NATIVE)`，含无扩展名魔数嗅探、超 24h 暂存目录清理、缓存占用统计与全量手动清理）。
- `android/app/src/main/kotlin/com/cyanix/pixfold/ui/settings/SettingsScreen.kt`、`values*/settings_strings.xml`、`PixFoldApp.kt`：2026-12-25 新增「存储 → 清理分享临时缓存」手动入口（展示文件数与字节占用、二次确认弹窗、释放反馈、空缓存置灰）；配套 `SettingsScreenTest`（+2 用例）与 `SettingsShareCacheRenderTest`（3 场景 × 双主题，经 r1–r3 修正副标题与弹窗正文断词）。

## 3. 变异验证

- **M1**：注释 `classifySharedItem` 中 `ext == "cbz"` 分支 → `ShareImportStateTest` **4/9 失败（KILLED）** → 已恢复。
- **M2**：`buildShareImportPlan` 中 `collections.size == 1` 改为 `false` → `S8ShareImportTest.singleCbzShare_bypasses_home_shows_banner_probes_pages_and_consumes_once` **失败（KILLED）** → 已恢复。
- **M3**（加固）：`stageSingleUri` 中 `sniffFallbackMime(dest)` 改为 `null` → `S8ShareImportTest.stageSharedRequestToCache_sniffs_extensionless_cbz_zip_and_image_under_octet_stream` **失败（KILLED）** → 已恢复。
- **M4**（手动清理数据层，2026-12-25）：注释 `clearAllSharedImports` 中的 `child.deleteRecursively()` → `S8ShareImportTest.clearAllSharedImports_deletes_all_batches_and_returns_freed_stats` **失败（KILLED，`S8ShareImportTest.kt:413`）** → 已恢复。
- **M5**（手动清理 UI 层，2026-12-25）：屏蔽 `SettingsScreen` 确认弹窗中的 `onClearShareCache()` 调用 → `SettingsScreenTest.clear share cache opens confirm dialog, invokes callback, and updates feedback` **失败（KILLED，`SettingsScreenTest.kt:578`）** → 已恢复。

## 4. 待真机核对清单

- 从 QQ / 微信 / 系统文件管理器分享单个 `.cbz`（尤其 MIME 标成 `*/*` 或 `application/zip`）：确认冷启动与热启动均直接跳过首页进入图集工作台并展示来源应用名。
- 分享多本 `.cbz` / `.zip`：确认进入「收到 N 本」列表，逐本打开并查看探测页数。
- 分享多张图片：确认直达散图工作台，且选定 SAF 另存目录后可真实导出新 CBZ。
- 旋转屏幕 / 返回首页后确认不会重复触发分享导入。
- 确认分享副本在 `cacheDir/shared_imports/` 下超过 24 小时后会被自动清理。
