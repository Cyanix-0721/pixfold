# S2 实施计划：统一导入 SourceProbe 与归档封面/页面只读预览

> **状态**：已提交离线收口（2026-12-19，分支 `d4/ui-redesign`，基线 `79cb7e5`，待用户后续真机核对）
> **设计权威**：[`docs/superpowers/specs/2026-12-15-d4a-d5-ui-redesign-design.md`](../specs/2026-12-15-d4a-d5-ui-redesign-design.md) §4.1 / §4.2 / §4.3 / §6 S2
> **产品权威**：[`docs/product/HANDBOOK.md`](../../product/HANDBOOK.md)
> **前置状态**：S1 已离线收口提交（`79cb7e5`，四道闸门全绿，待用户后续真机核对）；本轮用户裁决跳过真机先推进 S2。

## 1. 目标

落地统一导入与只读归档预览管线（**不改动现有 `domain/sort`、`domain/naming`、`domain/pack` 算法**）：

1. **统一 `ArchiveEntryUri` 与 `SourceProbe`（纯 Kotlin，`domain/`）**：
   - `SourceDoc.kt` 新增 `isZipFile`（`.zip`，大小写不敏感）。
   - `ImageCollection.kt` 新增 `sourceZip: SourceItem? = null`、`isZipArchive`、`archiveItem`、`isArchive`（保留 `packedCbz` 兼容性）。
   - `SourceGroups.kt` 抽出 `zipArchiveCollectionOf(...)` 识别 `.zip` 归档集合（保留现有图片与 `.cbz` 分组语义及 `naturalCompare` 排序）。
   - `ComicVolumesFrom.kt` 兼容 `sourceZip != null`，且 `included = collection.images.isNotEmpty()`（归档未探测出图片前不误标 included）。
   - `ArchiveEntryUri.kt` 定义 `SCHEME = "pixfold-archive"` 与纯 Kotlin UTF-8 RFC3986 百分号编解码（`ArchiveEntryRef`、`encode`、`parse`、`isArchiveEntryUri`）。
   - `SourceProbe.kt` 定义 `ArchiveEntryInfo`、`ArchiveIndexResult`、`ArchiveIndexProbe`、`isArchiveImageEntry`、`archiveEntriesToSourceItems`、`ProbedSourceKind`、`ProbedRole`、`ProbedSource`、`probeCollection`、`probeWorkspaceCollections`（统一 Folder / `.zip` / `.cbz` → LooseImages / Series / Collection 投影）。
   - `BenchModels.kt` 新增 `CollectionSourceKind.Zip`、`CandidateKind.ZipArchive`、`ShelfStatusKind.MissingComicInfo`、`BenchSummary.zipArchiveCount = 0`。
   - `TriageTreeBuilder.kt` 在两种分组模式（`ByDirectory` / `ByFilenamePrefix`）下均识别 `ZipArchive` 并统计 `zipArchiveCount`。
   - `WorkspaceBenchState.kt` 的 `buildShelfGroups(..., probedByCollectionId = emptyMap())` 接入探测结果（封面、页数、缺 `ComicInfo.xml` 状态词）。
   - `CollectionWorkbenchState.kt` 的 `defaultDeliveryEndpointFor(...)` 对 `isPackedCbz || isZipArchive || seriesKey.isNotEmpty()` 默认落 `PackToCbz`。

2. **ZIP/CBZ 中央目录探测与单条字节解码（`app/data/saf/`）**：
   - 新建 `ZipArchiveReader.kt`：
     - 数据模型：`ZipEntryDescriptor`、`ZipArchiveIndex`。
     - 纯 JVM 读端：`readZipCentralDirectory`（复用并扩展标准 EOCD + Zip64 EOCD 中央目录定位）、`readZipEntryBytes`（支持 `STORED=0` 与 `DEFLATED=8`，`maxBytes = 32MB` 守卫）、`readZipEntryBytesByName`。
     - SAF 封装：`SafArchiveReader(context)`，带线程安全 64 项 LRU 索引缓存、`clearCache()`；优先可 seek FD 读中央目录，必要时走有界 `ZipInputStream` 回退。
   - 双语资源 `values/strings_bench.xml` 与 `values-zh/strings_bench.xml` 补齐 8 个 S2 文案键：
     `triage_kind_zip`、`shelf_status_missing_comicinfo`、`workbench_archive_loading`、`workbench_archive_empty_title`、`workbench_archive_empty_body`、`workbench_archive_readonly_hint`、`workbench_missing_comicinfo_banner`、`workbench_go_fill_metadata`（零 emoji、占位符逐位一致）。

3. **异步探测加载、Coil 归档缩略图解码与工作台接线（Wave 2）**：
   - `SafArchiveIndexProbe.kt`：实现 `ArchiveIndexProbe`，委派 `SafArchiveReader.indexOf`。
   - `ArchiveProbeLoader.kt`：镜像 `LibraryVolumeLoader` 契约（零 Android 依赖、`generation` 代次守卫、`syncWorkspace`、`probeArchives`、`probeSingle`、`cancelAll`）。
   - `CoilThumbnailSource.kt`：增加可选参数 `archiveEntryBytes: (suspend (archiveUri: String, entryPath: String) -> ByteArray?)? = null`，在 `Dispatchers.IO` 解析 `ArchiveEntryUri.parse(data)` 后将字节交给 Coil 解码（沿用 `CachingThumbnailSource` 单层 LRU）。
   - `PixFoldSession.kt`：持有 `safArchiveReader`、`archiveIndexProbe`、`archiveProbeLoader`，工作区切换与 `close()` 时清理缓存/取消在途任务。
   - `PixFoldApp.kt`：整理队列排除归档（`organizeCollections = collections.filterNot { it.isArchive }`），新增可选 `archiveIndexProbe` 测试注入缝，并在 `HomeRoute` 与 `CollectionWorkbenchRoute` 挂载异步探测。
   - `WorkspaceBenchScreen.kt`：接收可选 `probedByCollectionId`，渲染 `ZipArchive` 待整理行与 3 列书架 `ZIP`/`CBZ`/`缺元数据` 状态词、封面与页数。
   - `CollectionWorkbenchScreen.kt`：接收可选 `probedSource` 与 `isProbingArchive`；头部显示探测封面与页数；归档集合在 `页面` 分段展示只读提示条、缺 `ComicInfo.xml` 横幅（带 `去补全` 直跳 `信息` 分段）、4 列 `SortAndPreviewPage` 与只读 `ImagePreview(rename = null)`，以及加载中/空归档安静态。
   - 移除 `values/strings_bench.xml` 中 `bench_source_zip` 及本次已接线文案键的 `tools:ignore="UnusedResources"`。
   - `compose_stability.conf` 补充 `ArchiveEntryRef`、`ArchiveEntryInfo`、`ArchiveIndexResult`、`ProbedSourceKind`、`ProbedRole`、`ProbedSource`（**绝不**将端口接口 `ArchiveIndexProbe` 列入稳定类）。

## 2. 不可违背的红线

- **算法不动**：不修改 `domain/sort`、`domain/naming`、`domain/pack` 现有算法。
- **模块边界**：`domain/` 零 `android.*` 导入（`AdapterBoundaryTest`）；`ZipArchiveReader` 放在 `app/data/saf/`。
- **零 Emoji**：`app/src/main` 零 emoji（`EmojiFreeSourceTest`）。
- **文案契约**：`values/` 与 `values-zh/` 占位符编号/类型/顺序逐位一致（`TranslationCoverageTest`）。
- **形状与主题**：仅用 `MaterialTheme.shapes`，禁止硬编码 `RoundedCornerShape(...)`（`HygieneAndShapeTokensTest`）。
- **稳定性配置**：`compose_stability.conf` 只列不可变值类，不列端口接口。
- **真机与提交**：不主动连真机、不 `git push`；每次 commit/merge 后立即跑 `betterleaks git . --redact --revision=... --include=merges --include=commit-messages`。

## 3. Swarm 波次与文件所有权

### Wave 1（并行，`workspace: "share"`）

| Worker | 文件所有权 | 交付与验证 |
| --- | --- | --- |
| `domain-probe` | `SourceDoc.kt`、`ImageCollection.kt`、`SourceGroups.kt`、`ComicVolumesFrom.kt`、`BenchModels.kt`、`TriageTreeBuilder.kt`、`WorkspaceBenchState.kt`、`CollectionWorkbenchState.kt`、新建 `ArchiveEntryUri.kt` & `SourceProbe.kt`、新建 `ArchiveEntryUriTest.kt` & `SourceProbeTest.kt`、扩展 `PackedCbzCollectTest.kt` / `TriageTreeBuilderTest.kt` / `WorkspaceBenchStateTest.kt` / `CollectionWorkbenchStateTest.kt` | TDD 红→绿；`android/gate.sh :domain:test` 全绿（含 `AdapterBoundaryTest`） |
| `saf-archive` | 新建 `ZipArchiveReader.kt` & `ZipArchiveReaderTest.kt`、修改 `values/strings_bench.xml` & `values-zh/strings_bench.xml` | 真实 `ZipOutputStream` 单测（STORED/DEFLATED/嵌套目录/`ComicInfo.xml`/`__MACOSX/`/非 ZIP 返回 `null`/`maxBytes` 守卫）；`:app:lintDebug` + `ZipArchiveReaderTest` + `EmojiFreeSourceTest` 全绿 |
| `monitor` | 只读（`inherit`） | 仅在 Swarm 卡住时发声 |

### Wave 2（Wave 1 合入 `d4/ui-redesign` 后启动）

| Worker | 文件所有权 | 交付与验证 |
| --- | --- | --- |
| `s2-integration` | 新建 `SafArchiveIndexProbe.kt`、`ArchiveProbeLoader.kt`、`ArchiveProbeLoaderTest.kt`、`S2ArchiveWorkbenchTest.kt`；修改 `CoilThumbnailSource.kt`、`PixFoldSession.kt`、`PixFoldApp.kt`、`WorkspaceBenchScreen.kt`、`CollectionWorkbenchScreen.kt`、`values/strings_bench.xml`、`compose_stability.conf` | 定向 lint + 新增及受影响单测全绿 |
| `verifier` | 新建 `S2SourceProbeRenderTest.kt`（其他文件只读，`inherit`） | 渲染 6 张 S2 PNG（`s2_triage_mixed`、`s2_shelf_mixed`、`s2_workbench_archive_pages` × `pure_black`/`light`）并目视自检 + 完整四道闸门（`:app:lintDebug :domain:test :app:testDebugUnitTest :app:assembleDebug`）+ 确认 `domain/{sort,naming,pack}` 零改动 |

## 4. S2 渲染预览清单（`S2SourceProbeRenderTest`）

受 `@Before Assume.assumeTrue(!System.getProperty(LivePreviewConfig.PROP_OUT_DIR).isNullOrBlank())` 门控：

1. `s2_triage_mixed`（纯黑深色 / 浅色）：混排目录 / ZIP / CBZ 候选
2. `s2_shelf_mixed`（纯黑深色 / 浅色）：3 列书架混排文件夹 / ZIP / CBZ（含缺元数据静默状态词与页数）
3. `s2_workbench_archive_pages`（纯黑深色 / 浅色）：归档工作台 `页面` 分段（只读提示条 + 缺 `ComicInfo.xml` 横幅 + `去补全` + 4 列页面网格）

## 5. S2 视觉打磨与用户裁决（2026-12-19）

1. **同名系列归档合并**：`buildShelfGroups` 将同 `seriesKey` 的已确认归档并入同名系列行（≥2 个纯归档同 `seriesKey` 独立成系列；孤立归档回落散图组并按 `collectionOrder` 保序）。
2. **文案统一与页数汇总**：`triage_kind_zip` 改为 `translatable="false">ZIP` 并移除 `values-zh` 冗余译文；`computeBenchSummary` 与 `buildTriageTree` 均接入可选 `probedByCollectionId`，计入已探测归档页数。
3. **回退封面留白与废弃键清理**：`BookplateTokens.ProceduralCoverTypography` 增大带左上角标时的顶部内边距（`24dp → 34dp` / `30dp → 38dp`）；双语同步删除旧占位键 `workbench_packed_cbz_title` / `workbench_packed_cbz_body`。
4. **A1 分组切换条**：`BookplateSegmentedSwitch` 增加可选选中色角色，待整理分组切换移至摘要正下方并等宽铺满（次级 `secondaryContainer`），移除 `ConnectedTogglePair`，底栏仅留全宽 `全部确认`。
5. **1a 列数按钮**：新增 `ic_grid_view.xml`、删除 `ic_view_column.xml`，`ColumnCountButton` 改为紧凑 `FilledTonalButton`（`⊞ N`，外层播报 `N 列`、数字清除语义），同步更新 `S0CollectionWorkbenchScreen.kt`。右上角活动入口图标（`ic_history`）维持占位，留待 S6 接入。
