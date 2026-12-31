# 更丰富的图片格式、`<Tags>` / `<PageCount>` 元数据与常用标签库 · 实施计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 收口全链路 12 种图片格式判定与 32B 魔数嗅探，新增 `ComicInfo.xml` 的 `<Tags>` 编辑（含 `BottomUpSheet` 跨工作区常用标签库抽屉与书架批量追加/覆盖）、`<PageCount>` 自动写入与第三方未知 XML 元素无损保真（含书架按需探测与 S8 分享 CBZ 探测），并完成验收清单三项收尾。

**Architecture:** 在纯 Kotlin `:domain` 模块沉淀唯一图片格式判定（`ImageFormats.kt`）、标签规范化（`ComicTags.kt`）、标签库状态（`TagLibrary.kt`）以及无损 DOM 序列化与 `ComicInfo` v2.1 规范序合并；`:app` 层补齐 `SharedPrefsTagLibraryStore`（含 R8 keep 规则）、`file://` 与 SAF 按需 `ComicInfo.xml` 探测、`TagLibrarySheet` 抽屉及单本/批量 `Tags` UI。严格按 `AGENTS.md §7.4` 分 Phase 1（实现 + 离线双主题出图待确认）与 Phase 2（补测 + 变异 + 黄金图重录 + 五道闸门 + Release R8 + 清单收口）推进。

**Tech Stack:** Kotlin、Jetpack Compose、Material 3 Expressive (`1.5.0-rc01`)、kotlinx.serialization、Coil 3、Roborazzi / Robolectric SDK 36、Gradle + R8。

**Spec:** [`docs/superpowers/specs/2026-12-30-rich-formats-and-metadata-design.md`](../specs/2026-12-30-rich-formats-and-metadata-design.md)

## Global Constraints

- 零新增第三方依赖（不引 `libjxl` / TIFF 解码库，不改 `android/gradle/libs.versions.toml`）。
- `:domain` 保持零 Android 依赖（`AdapterBoundaryTest` 全绿）；`TagLibraryStore` 为平台持久化接口，不得列入 `android/app/compose_stability.conf`。
- 严守 `AGENTS.md §7.4`：Phase 1（Tasks 1–5）完成后先通过 `:app:recordRoborazziDebug` 输出双主题离线预览图供用户目视确认外观，确认后再进入 Phase 2（Task 6）补测、变异、重录受影响既有黄金图与五道闸门。
- 所有用户文案同步提供英文 `values/` 与中文 `values-zh/`；`MetaField.Tags` 资源 `domain_meta_field_tags` 标 `translatable="false"`、值 `"Tags"` 并登记到 `TranslationCoverageTest.kt` 白名单；`lintDebug` 零告警 / 零错误。
- 当前分支 `d4/rich-formats-and-metadata`（基于 `dev @ af47071`）不连 `adb`（真机核对须另获当次授权）、不执行 `git push`、不合入 `main`。
- 批量 `Tags`（追加/覆盖 + 标签库抽屉）仅落在书架多选 `BatchMetaEditPanel`；工作流 B 旧 `MetadataPage.BatchSection` 维持现有 `Series` / `Writer` / `OutputDir` 不变。

## Review Focus

1. `HomeRoute` 书架多选未曾进过工作台或 `LibraryRoute` 时直接打开 `BatchMetaEditPanel`（`Append`）或 `BatchCbzUpdatePanel`，必须先按需探测选中 CBZ 的 `ComicInfo.xml`，防止原有 `<Tags>` 与第三方 `<Summary>` / `<Pages>` 被静默清空（→ Task 4、Task 6 断言）。
2. S8 分享第三方 CBZ 并在工作台选定 SAF 导出目录后，必须从暂存 `file://` CBZ 读取自身 `ComicInfo.xml`，且 `CollectionWorkbenchRouteContent` 探测导出目录时不得覆盖或丢弃源 CBZ 的 `tagsSug` / `extraComicInfoElements` / `sourcePageCount` / `comicInfoProbed`（→ Task 4 断言）。
3. 含命名空间前缀（`<ci:ComicInfo xmlns:ci="urn:x">`、`<ci:Title>`、`<ci:Custom attr="a&amp;b">`）、CDATA（`<Summary><![CDATA[x<y]]></Summary>`）与嵌套 `<Pages><Page .../></Pages>` 的第三方 XML 往返必须合法且幂等（`withComicInfoValues(v, ComicInfo.build(v)) == v` 对 `pageCount == 0` 与 `pageCount > 0` 均成立）（→ Task 2 断言）。
4. `pageCount == 0` 且无 `sourcePageCount`（含 S7 `applyBookEditToVolume` 删光所有页后）绝不写出 `<PageCount />` 或 `<PageCount>0</PageCount>`；`pageCount > 0` 始终优先于陈旧 `sourcePageCount`（→ Task 2 断言）。
5. 无后缀文件 `ftyp` major brand 为 `mif1` 且 compatible brand 含 `avif` 时须嗅探为 `"image/avif"`（而非 `"image/heif"`）；`SourceDoc.isImage` 须同时保证 `day1/fake.jpg`（`text/plain`）被拒、`day1/photo.webp`（`application/octet-stream`）被收、`day1/icon.svg`（`image/svg+xml`）被拒（→ Task 1 断言）。

---

## Phase 1：领域、平台、UI 接线与离线双主题出图

### Task 1：统一图片格式常量与 32B 魔数嗅探（TDD）

**Files:**
- Create: `android/domain/src/main/kotlin/com/cyanix/pixfold/domain/source/ImageFormats.kt`
- Modify: `android/domain/src/main/kotlin/com/cyanix/pixfold/domain/source/SourceDoc.kt`
- Modify: `android/domain/src/main/kotlin/com/cyanix/pixfold/domain/source/SourceProbe.kt`
- Modify: `android/domain/src/main/kotlin/com/cyanix/pixfold/domain/bench/ShareImportState.kt`
- Modify: `android/app/src/main/kotlin/com/cyanix/pixfold/data/ShareIntentParser.kt`
- Test: `android/domain/src/test/kotlin/com/cyanix/pixfold/domain/source/ImageFormatsTest.kt`
- Test: `android/domain/src/test/kotlin/com/cyanix/pixfold/domain/source/SourceGroupsTest.kt`
- Test: `android/domain/src/test/kotlin/com/cyanix/pixfold/domain/bench/ShareImportStateTest.kt`
- Test: `android/app/src/test/kotlin/com/cyanix/pixfold/data/ShareIntentParserTest.kt`

**Interfaces:**
- Produces:
  - `SUPPORTED_IMAGE_EXTENSIONS: Set<String>`（`jpg`, `jpeg`, `png`, `webp`, `gif`, `bmp`, `avif`, `jxl`, `tif`, `tiff`, `heic`, `heif`）
  - `isSupportedImageExtension(fileName: String): Boolean`
  - `isSupportedImageMime(mimeType: String?): Boolean`
  - `isGenericOrBlankMime(mimeType: String?): Boolean`（仅匹配空白、`*/*`、`application/octet-stream`、`application/binary`）

- [x] **Step 1: 编写失败单测**
  - `ImageFormatsTest.kt`：断言 12 种后缀大小写不敏感命中；拒绝隐藏文件 `.jpg`、无后缀 `cover`、末尾点 `cover.`、非位图 `icon.svg` 与 `image/svg+xml`；`isGenericOrBlankMime` 对 `""`、`null`、`*/*`、`application/octet-stream`、`application/binary` 返回 `true`，对 `text/plain`、`video/mp4` 返回 `false`。
  - `SourceGroupsTest.kt`：保留既有 `day1/fake.jpg`（`text/plain`）被拒测试，新增 `day1/photo.webp`（`application/octet-stream`）被收、`day1/empty.avif`（`""`）被收、`day1/icon.svg`（`image/svg+xml`）被拒、`dir.jpg`（目录 MIME）被拒。
  - `ShareImportStateTest.kt`：断言 `image/avif`、`image/heic`、`image/heif`、`image/jxl`、`image/tiff`、`image/bmp` 经无后缀导入时产出正确扩展名（`image/jpeg` 仍为 `jpg`），`image/svg+xml` 仍判 `Unsupported`。
  - `ShareIntentParserTest.kt`：新增临时无后缀文件魔数断言：`BMP`（`BM`）、`TIFF` LE（`II*\0`）与 BE（`MM\0*`）、`JXL` 裸流（`FF 0A`）与容器（`00 00 00 0C 4A 58 4C 20 0D 0A 87 0A`）、`AVIF`（`ftypavif`）、`HEIC`（`ftypheic`）、`HEIF`（`ftypmif1`）、以及 **`mif1` + compatible brand 含 `avif` 时返回 `"image/avif"`**。
- [x] **Step 2: 运行定向单测确认红灯**
  - Run: `cmd.exe /c "cd android && run-gradle.bat :domain:test :app:testDebugUnitTest"`（核查上述测试失败于符号未定义或断言不匹配；Windows cmd.exe 下避免依赖 `--tests` 静默假绿）。
- [x] **Step 3: 实现 `ImageFormats.kt` 并完成 4 处去重与 32B 魔数嗅探**
  - `SourceDoc.isImage` 改写为 `!isDirectory && (isSupportedImageMime(mimeType) || (isGenericOrBlankMime(mimeType) && isSupportedImageExtension(displayName)))`。
  - `SourceProbe.kt` 与 `ShareImportState.kt` 删除各自私有后缀集合，统一引用 `ImageFormats.kt`；补齐 `imageExtFromMime`。
  - `ShareIntentParser.sniffFallbackMime` 头部缓冲扩至 32 字节（循环读取至 EOF 或满 32B），按 Spec §4.1.3 顺序实现 BMP / TIFF / JXL / ISO BMFF brand 判定。
- [x] **Step 4: 复跑单测确认全绿**
  - Run: `:domain:test` 与 `ShareIntentParserTest` 对应 JUnit XML 核查 `failures=0 errors=0`。

---

### Task 2：`ComicTags`、`ComicVolume` 模型、`ComicInfo.xml` 规范序生成与未知元素无损保真（TDD）

**Files:**
- Create: `android/domain/src/main/kotlin/com/cyanix/pixfold/domain/comic/ComicTags.kt`
- Modify: `android/domain/src/main/kotlin/com/cyanix/pixfold/domain/text/TextKey.kt`
- Modify: `android/domain/src/main/kotlin/com/cyanix/pixfold/domain/model/Metadata.kt`
- Modify: `android/domain/src/main/kotlin/com/cyanix/pixfold/domain/comic/MetaEdit.kt`
- Modify: `android/domain/src/main/kotlin/com/cyanix/pixfold/domain/comic/ComicInfoXml.kt`
- Modify: `android/domain/src/main/kotlin/com/cyanix/pixfold/domain/comic/ComicInfoReader.kt`
- Modify: `android/domain/src/main/kotlin/com/cyanix/pixfold/domain/library/LibraryReconcile.kt`
- Modify: `android/domain/src/main/kotlin/com/cyanix/pixfold/domain/bench/BookEditState.kt`
- Modify: `android/domain/src/main/kotlin/com/cyanix/pixfold/domain/bench/CollectionWorkbenchState.kt`
- Modify: `android/domain/src/main/kotlin/com/cyanix/pixfold/domain/plan/PackagePlan.kt`
- Modify: `android/domain/src/main/kotlin/com/cyanix/pixfold/domain/bench/ShelfBatchState.kt`
- Modify: `android/app/src/main/kotlin/com/cyanix/pixfold/ui/text/PixFoldText.kt`
- Modify: `android/app/src/main/res/values/domain_strings.xml`
- Modify: `android/app/src/main/res/values-zh/domain_strings.xml`
- Modify: `android/app/src/test/kotlin/com/cyanix/pixfold/ui/text/TranslationCoverageTest.kt`
- Test: `android/domain/src/test/kotlin/com/cyanix/pixfold/domain/comic/ComicTagsTest.kt`
- Test: `android/domain/src/test/kotlin/com/cyanix/pixfold/domain/comic/ComicInfoReaderTest.kt`
- Test: `android/domain/src/test/kotlin/com/cyanix/pixfold/domain/comic/ComicMetadataTest.kt`
- Test: `android/domain/src/test/kotlin/com/cyanix/pixfold/domain/comic/WithComicInfoValuesTest.kt`
- Test: `android/domain/src/test/kotlin/com/cyanix/pixfold/domain/library/LibraryReconcileTest.kt`
- Test: `android/domain/src/test/kotlin/com/cyanix/pixfold/domain/bench/ShelfBatchStateTest.kt`
- Test: `android/app/src/test/kotlin/com/cyanix/pixfold/ui/library/LibraryUiPolishTest.kt`（如有断言硬编码旧 5 标签整份 XML，同步补 `<Tags />` 与 `<PageCount>` 预期）

**Interfaces:**
- Produces:
  - `ComicTags.kt`：`parseTagsInput(raw: String): List<String>`、`normalizeTags(tags: List<String>): List<String>`、`formatTagsXmlValue(tags: List<String>): String`、`mergeAppendedTags(existing: List<String>, toAdd: List<String>): List<String>`、`sameTagSet(a: List<String>, b: List<String>): Boolean`
  - `PreservedXmlElement(val localName: String, val xml: String)`
  - `MetaField.Tags(TextKey.MetaFieldTags)`、`MetaValue.Tags(val tags: List<String>)`
  - `TextKey.MetaFieldTags`、`TextKey.PackWriteComicInfoTags`
  - `ComicVolume` 新增带默认值字段：`tagsSug: Suggestion<List<String>> = Suggestion(emptyList(), "")`、`tags: List<String> = emptyList()`、`extraComicInfoElements: List<PreservedXmlElement> = emptyList()`、`sourcePageCount: Int? = null`、`comicInfoProbed: Boolean = false`
  - `ComicInfoData` 新增：`tags: List<String> = emptyList()`、`pageCount: Int? = null`、`extraElements: List<PreservedXmlElement> = emptyList()`
  - `TAGS_META_FIELDS: List<MetaField> = listOf(MetaField.Tags)`
  - `enum class BatchMetaTagsMode { Append, Replace }`；`BatchMetaDraft` 新增 `tags: List<String> = emptyList()`、`tagsMode: BatchMetaTagsMode = BatchMetaTagsMode.Append`

- [x] **Step 1: 核对官方 Anansi ComicInfo v2.1 `xs:sequence` 标签序**
  - 用 `search_web` 核验 `anansi-project/comicinfo` `drafts/v2.1/ComicInfo.xsd` 中全部标准元素顺序（尤其 `Tags`、`PageCount`、`LanguageISO`、`Genre`、`Summary`、`Manga`、`Pages`、`GTIN` 等精确相对位置），将其固化为 `COMIC_INFO_V2_1_ELEMENT_ORDER`。
- [x] **Step 2: 编写失败单测**
  - `ComicTagsTest.kt`：中英文逗号/换行拆分、`trim`、大小写不敏感去重保首例顺序、`mergeAppendedTags`、`sameTagSet`（顺序变化判 `false`、大小写差异判 `true`）。
  - `ComicInfoReaderTest.kt`：更新原第 98 行「带前缀读不到」旧断言为读取成功（`<ci:ComicInfo xmlns:ci="urn:x"><ci:Title>x</ci:Title><ci:Custom attr="a&amp;b">v</ci:Custom></ci:ComicInfo>` 正确解析 `title == "x"` 且 `extraElements` 保留自包含 `xmlns:ci="urn:x"` 的 `<ci:Custom ...>`）；新增 `<Summary><![CDATA[x<y]]></Summary>`、嵌套 `<Pages><Page Image="0" Type="FrontCover" /></Pages>`、非标准大小写 `<title>Lower</title>`、`<Tags>全彩, 短篇</Tags>` 与 `<PageCount>120</PageCount>` / `<PageCount>0</PageCount>`（忽略为 `null`）用例。
  - `ComicMetadataTest.kt`：断言受管 7 标签相对顺序为 `Title → Series → Number → Writer → Tags → PageCount → LanguageISO`；空 `tags` 写 `  <Tags />`；`pageCount == 0 && sourcePageCount == null` 时省略 `<PageCount>`；`pageCount > 0` 优先于陈旧 `sourcePageCount`；`applyDirMetaSuggestions` 不清空 `tags`；`pendingIssueOf(MetaField.Tags)` 为 `null`。
  - `WithComicInfoValuesTest.kt`：同时用 **`pageCount == 0` 与 `pageCount > 0` 两种夹具**携带 `tags`、`extraComicInfoElements`、`sourcePageCount` 断言 `original == withComicInfoValues(original, ComicInfo.build(original))` 严格成立；并断言 S7 `applyBookEditToVolume` 删光所有页后 `sourcePageCount == null` 且 `ComicInfo.build` 不再写 `<PageCount>`。
  - `LibraryReconcileTest.kt`：断言 `fresh.comicInfoProbed == false` 时保留 `old.extraComicInfoElements` / `old.sourcePageCount` / `old.tagsSug` / `old.comicInfoProbed`；`fresh.comicInfoProbed == true` 时以 `fresh` 为准（删除 CBZ 或外部剥离未知标签后能清空）；用户手改过的 `old.tags` 始终保留。
  - `ShelfBatchStateTest.kt`：断言 `BatchMetaTagsMode.Append` 默认为空时不激活 `hasAnyActiveField`、非空时逐卷去重追加且跳过 `MetaField.Tags in overridden`（除非 `force`）；`Replace` 为空列表时激活 `hasAnyActiveField` 并清空标签；`buildBatchCbzUpdateSheet` 能检出 `Tags` 变更。
- [x] **Step 3: 最小化实现全部领域与字符串改动**
  - 按 Spec §4.2 / §4.3 逐文件实现；纯 Kotlin DOM 序列化器禁用 `Transformer`，自包含缺失 `xmlns:prefix`，去除纯空白缩进文本，规整空元素自闭合与 2 空格多行缩进；`domain_strings.xml`（EN）新增 `domain_meta_field_tags`（`translatable="false"` 值 `"Tags"`）与 `domain_pack_write_comic_info_tags`，`values-zh/domain_strings.xml` 仅加 `domain_pack_write_comic_info_tags`，同步更新 `PixFoldText.kt` 与 `TranslationCoverageTest.kt` 白名单。
- [x] **Step 4: 跑 `:domain:test` 与相关 `:app` 单测确认全绿**
  - 核查 `:domain` JUnit XML `failures=0 errors=0`。

---

### Task 3：常用标签库领域状态、`SharedPrefsTagLibraryStore` 与 R8 Keep 规则（TDD）

**Files:**
- Create: `android/domain/src/main/kotlin/com/cyanix/pixfold/domain/bench/TagLibrary.kt`
- Create: `android/app/src/main/kotlin/com/cyanix/pixfold/data/SharedPrefsTagLibraryStore.kt`
- Modify: `android/app/proguard-rules.pro`
- Test: `android/domain/src/test/kotlin/com/cyanix/pixfold/domain/bench/TagLibraryTest.kt`
- Test: `android/app/src/test/kotlin/com/cyanix/pixfold/data/SharedPrefsTagLibraryStoreTest.kt`

**Interfaces:**
- Consumes: `parseTagsInput`, `normalizeTags`（Task 2）
- Produces:
  - `TAG_LIBRARY_MAX_SAVED = 200`、`TAG_LIBRARY_MAX_RECENT = 12`、`TAG_QUICK_PICK_DEFAULT = 8`
  - `SavedTag(val name: String, val isFavorite: Boolean = false, val lastUsedAtEpochMs: Long = 0L, val createdAtEpochMs: Long = 0L)`
  - `TagLibraryState(val savedTags: List<SavedTag> = emptyList(), val recentTags: List<String> = emptyList())`
  - `TagLibraryStore`（`load(): TagLibraryState` / `save(state: TagLibraryState)`）与 `InMemoryTagLibraryStore`
  - `addSavedTags`、`removeSavedTag`、`toggleFavoriteTag`、`recordTagUsage`、`removeRecentTag`、`quickPickTags`
  - `SharedPrefsTagLibraryStore(context: Context) : TagLibraryStore`（prefs `pixfold_tag_library` / key `tag_library_v1`）

- [x] **Step 1: 编写失败单测**
  - `TagLibraryTest.kt`：覆盖逗号批量添加、大小写不敏感去重并刷新时间戳、上限 200 优先淘汰最久未用非收藏项、`removeSavedTag` 同时清理 `recentTags` 同名项且不影响外部列表、`toggleFavoriteTag`、`recordTagUsage` 限制 12 条未入库最近标签、`quickPickTags` 排序（收藏 → 非收藏库内 → 未入库最近，排除 `excludeTags`）。
  - `SharedPrefsTagLibraryStoreTest.kt`：round-trip 读写、损坏 JSON 静默回退 `TagLibraryState()`、`ignoreUnknownKeys` 兼容性。
- [x] **Step 2: 实现 `TagLibrary.kt`、`SharedPrefsTagLibraryStore.kt` 并补齐 `proguard-rules.pro`**
  - 在 `proguard-rules.pro` 参照 `StoredTemplate` 新增 `SharedPrefsTagLibraryStore$StoredSavedTag`、`SharedPrefsTagLibraryStore$StoredTagLibrary`（含各自 `$Companion` 与 `$$serializer`）keep 规则。
- [x] **Step 3: 跑单测确认全绿**

---

### Task 4：书架按需探测、活动重试探测、S8 暂存 `file://` CBZ 读取与 `TagLibraryStore` 根注入（TDD）

**Files:**
- Modify: `android/app/src/main/kotlin/com/cyanix/pixfold/data/saf/SafPackPlatform.kt`
- Modify: `android/app/src/main/kotlin/com/cyanix/pixfold/PixFoldShareAndProbe.kt`
- Modify: `android/app/src/main/kotlin/com/cyanix/pixfold/PixFoldBenchRoutes.kt`
- Modify: `android/app/src/main/kotlin/com/cyanix/pixfold/PixFoldApp.kt`
- Modify: `android/app/src/main/kotlin/com/cyanix/pixfold/ui/bench/WorkspaceBenchScreen.kt`
- Test: `android/app/src/test/kotlin/com/cyanix/pixfold/data/saf/SafPackPlatformOfflineTest.kt`
- Test: `android/app/src/test/kotlin/com/cyanix/pixfold/data/ShareComicInfoProbeTest.kt`（新）

**Interfaces:**
- Consumes: `ComicInfoData`、`comicInfoOfEntry`、`applyExistingComicInfo`（Task 2）；`TagLibraryStore`、`TagLibraryState`、`SharedPrefsTagLibraryStore`（Task 3）
- Produces:
  - `readComicInfoFromInputStream(raw: InputStream): ComicInfoData?` 与 `readComicInfoFromFile(file: File): ComicInfoData?`（与 `readComicInfoFromSafUri` 共用同一份有界 ZIP 读取逻辑）
  - `probeSharedArchiveComicInfo(volumes: List<ComicVolume>): List<ComicVolume>`（仅对 `file://` 且存在的 `.cbz` 源调用 `applyExistingComicInfo`）
  - `mergeExportDirProbe(current: ComicVolume, probed: ComicVolume): ComicVolume`（仅合并 `outputExists` / `existingOutputNames` / `packedPageCount`，**严禁覆盖** `tagsSug` / `tags` / `extraComicInfoElements` / `sourcePageCount` / `comicInfoProbed`）
  - `PixFoldApp` 新增可选参数 `tagLibraryStore: TagLibraryStore? = null`
  - `WorkspaceBenchScreen` 新增可选参数：`tagLibraryState: TagLibraryState = TagLibraryState()`、`onTagLibraryChange: (TagLibraryState) -> Unit = {}`、`onProbeVolumes: (suspend (List<ComicVolume>) -> List<ComicVolume>)? = null`

- [x] **Step 1: 编写失败单测**
  - `SafPackPlatformOfflineTest.kt`：用真实临时 `.cbz`（含 `<Tags>`、`<PageCount>`、`<Summary>`、`<Pages>`）断言 `readComicInfoFromFile` 完整解析出 `tags`、`pageCount`、`extraElements`，且超限/损坏文件返回 `null`。
  - `ShareComicInfoProbeTest.kt`：覆盖 Review Focus 2——`probeSharedArchiveComicInfo` 读取暂存 `file://` CBZ 并置 `comicInfoProbed = true`；随后 `mergeExportDirProbe` 合并导出目录存在性结果后，`tagsSug` / `tags` / `extraComicInfoElements` / `sourcePageCount` / `comicInfoProbed` 全部无损保留。
- [x] **Step 2: 实现平台抽取与三处按需探测接线**
  - `SafPackPlatform.kt`：抽 `readComicInfoFromInputStream` 与 `readComicInfoFromFile`。
  - `PixFoldShareAndProbe.kt`：`ShareImportLaunchedEffect` 构建 `shareVolumes` 后在 `Dispatchers.IO` 调用 `probeSharedArchiveComicInfo`（无 `file://` `.cbz` 时零 IO 直通）。
  - `PixFoldBenchRoutes.kt`：`CollectionWorkbenchRouteContent` 导出目录探测改用 `mergeExportDirProbe`；`ActivityRouteContent` 对 `ActivityKind.UpdateMetadata` 重试时，若 `retryVols` 中存在 `comicInfoProbed == false` 的卷，先按需调 `probeVolumesWithSaf` 完成探测再建 `buildBatchCbzUpdateSheet`。
  - `PixFoldApp.kt`：注入 `tagLibraryStore`（与 `namingTemplateStore` 同构），在根持有 `tagLibraryState` 与写盘回调 `updateTagLibrary`，向 `WorkspaceBenchScreen` / `CollectionWorkbenchRouteContent` / `LibraryRoute` 透传；并向 `WorkspaceBenchScreen` 传入 `onProbeVolumes`（复用 `probeVolumesWithSaf`）。
  - `WorkspaceBenchScreen.kt`：打开 `BatchMetaEditPanel` 或 `BatchCbzUpdatePanel` 时，若选中 CBZ 卷中存在 `comicInfoProbed == false` 条目，在 `LaunchedEffect` 中调 `onProbeVolumes` 并展示轻量加载态，探测完毕回写 `onBatchVolumesUpdated` 后再允许提交写入（Review Focus 1）。
- [x] **Step 3: 跑 `:app:testDebugUnitTest` 中对应单测确认全绿**

---

### Task 5：单本「信息」页 `标签` 卡片、`TagLibrarySheet` 抽屉、书架批量 `Tags` UI 与双主题离线出图

**Files:**
- Create: `android/app/src/main/kotlin/com/cyanix/pixfold/ui/bench/TagLibrarySheet.kt`
- Modify: `android/app/src/main/kotlin/com/cyanix/pixfold/ui/library/MetadataPage.kt`
- Modify: `android/app/src/main/kotlin/com/cyanix/pixfold/ui/bench/CollectionWorkbenchInfoTab.kt`
- Modify: `android/app/src/main/kotlin/com/cyanix/pixfold/ui/bench/CollectionWorkbenchScreen.kt`
- Modify: `android/app/src/main/kotlin/com/cyanix/pixfold/ui/bench/ShelfBatchPanels.kt`
- Modify: `android/app/src/main/kotlin/com/cyanix/pixfold/ui/library/LibrarySteps.kt`
- Modify: `android/app/src/main/res/values/strings_bench.xml`
- Modify: `android/app/src/main/res/values-zh/strings_bench.xml`
- Modify: `android/app/src/main/res/values/strings_library.xml`
- Modify: `android/app/src/main/res/values-zh/strings_library.xml`
- Create: `android/app/src/test/kotlin/com/cyanix/pixfold/ui/bench/R14FormatAndMetaRenderTest.kt`

**Interfaces:**
- Consumes: Task 2 领域模型与 `ComicTags`；Task 3 `TagLibraryState` 与纯函数；Task 4 回调透传。
- Produces:
  - `TagLibrarySheet(selectedTags: List<String>, libraryState: TagLibraryState, onToggleTag: (String) -> Unit, onAddSavedTags: (String) -> Unit, onRemoveSavedTag: (String) -> Unit, onToggleFavorite: (String) -> Unit, onPromoteRecent: (String) -> Unit, onRemoveRecent: (String) -> Unit, onDismiss: () -> Unit)`（复用 `BottomUpSheet`，宽屏 `560.dp` 限宽，每行 ≥48dp，图标按钮套 `TooltipBox`）
  - `MetadataPage` 新增可选参数：`tagLibraryState: TagLibraryState = TagLibraryState()`、`onTagLibraryChange: (TagLibraryState) -> Unit = {}`（不破坏既有调用方与测试）
  - `CollectionWorkbenchScreen` 与 `LibrarySteps` 新增同构可选参数透传 `tagLibraryState` / `onTagLibraryChange`
  - 公开 `testTag` 常量：`TAG_META_GROUP_TAGS`、`TAG_TAG_LIBRARY_SHEET` 等（确保同屏唯一）

- [x] **Step 1: 补充双语文案**
  - 按 Spec §4.4 / §4.5 同步补充英文 `values/` 与中文 `values-zh/`：`标签`、`标签库`、`输入新标签（支持逗号分隔）`、`收藏`、`常用标签`、`最近使用（未入库）`、`追加标签`、`覆盖标签`、覆盖留空提示、`ExtendedFieldsSection` 动态 `<PageCount>` 与已保留原包标签清单文案等。
- [x] **Step 2: 实现 `TagLibrarySheet.kt`**
  - 严格对齐 `NamingTemplateSheet` 视觉语言：顶部 `OutlinedTextField` + `FilledTonalButton` 添加（不自动关抽屉）；收藏 / 常用标签 / 最近使用（未入库）三段分组；整行点击切换选中态（带 `ic_check` 与 `selected` 语义）；右侧收藏星标 / 删除 / 收入标签库按钮均 ≥48dp 且包 `TooltipBox`。
- [x] **Step 3: 接入 `MetadataPage.kt` 与 `ShelfBatchPanels.kt`**
  - 单本 `MetadataPage`：`groupedLayout = true` 在 `编号与语言` 下方、`输出配置` 上方插入 `标签` 安静卡片；`groupedLayout = false` 在 `LanguageRow` 下方插入同构 `TagsFieldRow`；支持 `ImeAction.Done` / 中英文逗号即时拆分添加并 `recordTagUsage`；「恢复建议值」复用 `MetaActionButton`；`ExtendedFieldsSection` 升级真实展示 `<PageCount>` 状态与 `extraComicInfoElements` 清单。
  - 批量 `BatchMetaEditPanel`：`BatchMetaFormColumn` 新增 `标签` 卡片（M3E 2 连 `FilledTonalToggleButton`：`追加标签` 默认 / `覆盖标签` + 已选芯片 + 行内输入 + `标签库` 按钮复用 `TagLibrarySheet` + 快捷常用芯片 + 覆盖留空提示），`onApply` 时同步 `recordTagUsage`；修订单行展示 `Tags` 变更前后文本；当 `isProbingSelectedCbz == true` 时显示轻量加载状态并禁用确认按钮。
- [x] **Step 4: 编写并运行门控离线预览渲染测试 `R14FormatAndMetaRenderTest.kt`（8 张双主题 PNG）**
  - 覆盖 4 个场景 × 双主题（浅色 / 纯黑）：① 单本分组信息页 `标签` 卡片（含已选芯片、快捷常用芯片、`ExtendedFieldsSection` 展开态）② `TagLibrarySheet` 抽屉（含收藏、常用、未入库最近使用）③ 书架 `BatchMetaEditPanel` 批量 `标签` 卡片（`追加标签` / `覆盖标签`）④ 横屏双栏信息页（含 `WindowInsets(left = 40.dp, top = 40.dp)`）。
  - Run: `cmd.exe /c "cd android && run-gradle.bat :app:recordRoborazziDebug --tests com.cyanix.pixfold.ui.bench.R14FormatAndMetaRenderTest -Dpixfold.preview.outDir=build/r14-preview --rerun-tasks"`（核验 PNG `LastWriteTime`）。
- [x] **Step 5: 目视检查 8 张 PNG 并生成 `r14_format_meta_preview.md` 交用户确认外观（`AGENTS.md §7.4` 停顿点）**
  - 逐张用 `read_file` 查看裁切、对齐、描边、纯黑对比度与触控留白；有问题先修再重渲染，确认干净后交用户确认外观再进入 Phase 2。

---

## Phase 2：补测、变异验证、黄金图重录、五道闸门、Release R8 与验收清单收口（用户确认外观后执行）

### Task 6：交互/几何断言、变异验证、黄金图重录、五闸 + R8 与文档收口

**Files:**
- Create: `android/app/src/test/kotlin/com/cyanix/pixfold/ui/bench/R14FormatAndMetaUiTest.kt`（`@GraphicsMode(NATIVE)`）
- Modify: 受信息页新增 `标签` 卡片影响的既有 Roborazzi 黄金图（仅重录实际发生 diff 的文件并逐张目视核对）
- Modify: `docs/notes/2026-12-25-d4-ui-redesign-device-checklist.md`
- Modify: `docs/INDEX.md`
- Modify: `docs/superpowers/specs/2026-12-30-rich-formats-and-metadata-design.md`

- [x] **Step 1: 编写并跑通 `R14FormatAndMetaUiTest.kt`**
  - 覆盖单本信息页添加/逗号拆分/删除标签、打开 `TagLibrarySheet` 新增/收藏/切换选中/删库不删卷标签、`ExtendedFieldsSection` 展示 `PageCount` 与已保留第三方标签、`BatchMetaEditPanel` 切换 `追加/覆盖` 与按需探测加载态禁止写入、所有可见可点按钮 ≥48dp。
- [x] **Step 2: 变异验证（`scratch/run_mutations_r14.py`）**
  - 至少覆盖 10 项核心判据（全部必须 `KILLED` 且 SHA-256 逐字节还原）：
    - M1：`SourceDoc.isImage` 去掉泛型 MIME 后缀兜底；
    - M2：`SourceDoc.isImage` 放开所有 MIME 后缀兜底（应杀 `SourceGroupsTest`）；
    - M3：`ComicInfo.build` 在 `pageCount == 0` 时写 `<PageCount>0</PageCount>`；
    - M4：`ComicInfoReader` 丢弃 `extraElements`；
    - M5：`ComicInfoReader` 去掉命名空间前缀 `xmlns` 补齐；
    - M6：`DIR_META_FIELDS` 误加入 `MetaField.Tags`；
    - M7：`removeSavedTag` 误删外部或保留 `recentTags`；
    - M8：`LibraryReconcile` 不看 `comicInfoProbed` 直接覆盖；
    - M9：`applyBookEditToVolume` 未清零 `sourcePageCount`；
    - M10：`mergeExportDirProbe` 覆盖 `extraComicInfoElements` 或 `tagsSug`。
- [x] **Step 3: 仅重录受影响的既有 Roborazzi 黄金图并目视确认**
  - 先跑 `:app:verifyRoborazziDebug` 确认精确受影响的黄金图清单，仅对信息页新增 `标签` 卡片导致的预期变化重录并逐张 `read_file` 目视确认无回归。
- [x] **Step 4: 全量五道闸门**
  - Run: `"C:\Users\Administrator\scoop\apps\git\current\bin\bash.exe" android/gate.sh --visual --rerun-tasks`
  - 判绿：`android/build/gate-last.rc` = `0`、`BUILD SUCCESSFUL`、无 `UP-TO-DATE`/`FROM-CACHE` 假绿、lint `0` 告警/错误、Roborazzi `0` 漂移、python 解析 `:domain` 与 `:app` JUnit XML 报准确通过数。
- [x] **Step 5: Release R8 构建与 `mapping.txt` 审计**
  - Run: `"C:\Users\Administrator\scoop\apps\git\current\bin\bash.exe" android/gate.sh :app:assembleRelease --rerun-tasks`
  - 核查 `mapping.txt` 保留 `SharedPrefsTagLibraryStore$StoredSavedTag`、`SharedPrefsTagLibraryStore$StoredTagLibrary`（及 `$Companion` / `$$serializer`）与既有 18 个 Nav3 `*Route`、24 个显式 keep 类及 `PixFoldSessionViewModel`。
- [x] **Step 6: 验收清单三项收尾与文档同步**
  - `docs/notes/2026-12-25-d4-ui-redesign-device-checklist.md`：勾选 `60/120Hz 动效与模糊手感`（2026-12-30 用户实测通过）；补勾 r9 次要观察 3（`e68ec50` `sourceCbzFileName` / `existingCbzFileName` 已修）；将「自动 24h 清理」旧描述对齐为 `cleanCacheOnLaunch`（打开时自动清理缓存）。
  - 同步 `docs/INDEX.md` 第四层与历轮台账、本计划勾选状态及规格状态。
  - 按 `AGENTS.md §7.1 第 6 步` 展示改动集与读数，询问用户是否现在提交（提交后再跑 `betterleaks --redact`）或先申请当次真机授权复验。
