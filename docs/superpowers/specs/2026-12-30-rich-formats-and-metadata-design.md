# 更丰富的图片格式、`<Tags>` / `<PageCount>` 元数据与常用标签库 · 设计规格

- **日期**：2026-12-30
- **分支**：`d4/rich-formats-and-metadata`（基于 `dev @ af47071`）
- **状态**：已离线实施并通过五闸 / M1–M10 变异 / Release R8 审计（2026-12-31），待真机核对

## 1. 意图与为什么（Intent & Why）

1. **图片格式（零新依赖统一与防漏扫）**：
   - 用户日常图库以 `jpg` / `jpeg` / `png` 为主、含少量 `webp` / `gif`，从未见过 `JXL` / `TIFF`；因此无需引入重型原生解码库或做有损/耗时转码。
   - 当前真实缺口在识别一致性：① SAF 目录扫描 `SourceDoc.isImage` 仅看系统上报的 `image/*` MIME，一旦 `ExternalStorageProvider` 将 `.webp` / `.avif` / `.heic` / `.jxl` / `.tif` 报成 `application/octet-stream` 会直接漏扫；② 归档探测 `SourceProbe.kt` 与分享分类 `ShareImportState.kt` 各存一份重复的 12 后缀集合；③ 外部分享无后缀魔数嗅探 `ShareIntentParser.sniffFallbackMime` 仅覆盖 PNG / JPEG / GIF / WebP。
2. **元数据（`ComicInfo.xml`）**：
   - 用户使用 **Kuro Reader** 与 **Kavita**。Kavita 官方支持 ComicInfo v2.1，`ComicInfo.xml` 的 `<Tags>` 直映 Kavita `Tags`（与 `<Genre>` 独立），`<PageCount>` 直映 `Length`（系列页汇总长度）。
   - **保持界面克制**：封面通常在首页且前面常混有目录等非正文页，用户明确否决逐页 `<Pages>` 编辑。本轮仅新增 **1 个可编辑字段 `<Tags>`** 与 **1 个自动写入字段 `<PageCount>`**，外加 **第三方未知 XML 标签原样保真**（防止更新外部 CBZ 时静默抹掉 `<Summary>` / `<Genre>` / `<Manga>` / `<Pages>` 等）。
3. **标签库（底部上滑抽屉 `BottomUpSheet`）**：
   - 手机端反复手输逗号分隔标签体验繁琐；复用全站既有 `BottomUpSheet`（自带 `DialogBlurHost` 高斯模糊与下拉收回，宽屏 `560.dp` 限宽），跨工作区维护常用标签（增删、收藏置顶、最近使用），同时服务单本「信息」页与书架多选「批量设置」。
4. **验收清单顺手收尾**：
   - 用户已亲自实测确认 `60/120Hz 动效与模糊手感` 通过；
   - r9 次要观察（「工作台改了 `CBZ 文件名` 未重置时，批量更新元数据找错文件」）经源码核查已由 `e68ec50`（`sourceCbzFileName` / `existingCbzFileName`）修复并带单测，只需回写状态；
   - 验收清单仍留有旧描述「自动 24h 清理」，需对齐为 r10 已实装的 `cleanCacheOnLaunch`（打开应用时自动清理缓存）。

## 2. 目标、非目标与反目标

### 目标（Goals）
- 全链路收口为唯一的 12 种图片后缀清单与 MIME 判定，消除 SAF 漏扫并补齐外部分享魔数嗅探（BMP / TIFF / JXL / AVIF / HEIC / HEIF）。
- 单本「信息」页（分组布局与经典布局）支持 `<Tags>` 芯片增删、行内输入、最近/收藏快捷芯片及「恢复建议值」。
- 新增跨工作区持久化的常用标签库与 `BottomUpSheet` 抽屉（添加、删除、收藏、最近使用、点击即切换当前选中态）。
- 书架多选「批量设置」支持 `Tags` 的 **追加（默认）** 与 **覆盖** 两种模式，复用同一个标签库抽屉，并在修订单中逐卷预览差异。
- `ComicInfo.xml` 按 Anansi ComicInfo v2.1 规范序自动写入 `<PageCount>` 与 `<Tags>`，并在更新已有 CBZ 及 S8 分享导出第三方 CBZ 时无损保留未受管的第三方子元素。
- 零新增第三方依赖；`lintDebug` 零告警 / 零错误；`domain/` 保持零 Android 依赖；R8 `proguard-rules.pro` 补齐新序列化 DTO 规则。
- 完成 `docs/notes/2026-12-25-d4-ui-redesign-device-checklist.md` 中上述三项状态与文案收口。

### 非目标（Non-Goals）
- 不引入 `libjxl`、TIFF 等原生解码库（预览继续复用 Coil 3 + Android 14+ 原生解码）。
- 不做图片格式转码（打包与重写继续原样字节 `ZIP STORED` 直通）。
- 不做逐页 `<Pages>` 编辑器。
- 不扩展其余 30+ 个冷门 ComicInfo 字段（如 `Summary`、`Genre`、`Manga`、`Publisher`、`Translator`、`Year` 等）。
- 不改动 `LanguageISO` 现有三档（`Unset` / `zh` / `ja`）语义。
- 不执行发版（不合入 `main`）。

### 反目标（Anti-Goals）
- 更新已有第三方 CBZ 时，**严禁**静默清空原包中的 `<Pages>`、`<Summary>`、`<Genre>`、`<Manga>` 或任何自定义扩展标签。
- 未探测出页数（`pageCount == 0` 且无合法 `sourcePageCount`）时，**严禁**写入非法的 `<PageCount />` 或假的 `<PageCount>0</PageCount>`（破坏 XSD `xs:int` 解析器）。
- 执行「按目录结构获取」时，**严禁**清空用户已填写的 `Tags`（目录名不包含可靠标签信息）。
- 从常用标签库删除某个标签时，**严禁**反向删除已经写入某卷或草稿里的同名标签。
- 不得破坏 `AdapterBoundaryTest`、既有 `ComicInfo` 标签顺序契约或 R8 序列化反射保留。

## 3. 方案选型（Approaches）

### 3.1 图片格式
- **唯一合理路线（已采用）**：零新依赖统一 12 后缀清单 + 纯 Kotlin 魔数补齐 + 沿用 Coil 3 / Android 14+ 原生解码 + 打包原样 `ZIP STORED` 直通。
- **淘汰路线**：接入原生 `libjxl` / TIFF 解码库或打包转码——用户图库从未出现 JXL/TIFF，强行引入会显著增加 APK 体积、NDK 构建复杂度与无谓的转码风险。

### 3.2 元数据（`<Tags>` + `<PageCount>`）与标签交互
- **方案 A（用户拍板 + 追加标签库抽屉）**：标签芯片 + `BottomUpSheet` 标签库抽屉（增删 / 收藏 / 最近复用）+ 书架批量追加（默认）/ 覆盖 + 第三方未知 XML 标签无损保真。代价是需要增加一层轻量 JSON 持久化与纯 Kotlin DOM 未知元素序列化；收益是手机端高频打标签高效、批量不误伤原标签、改外部 CBZ 不丢数据，且仍保持零新依赖。
- **方案 B（淘汰）**：极简逗号文本框 + 7 字段整份重建。手机端反复输入逗号繁琐，批量会整段覆盖单卷标签，更新第三方 CBZ 会清空原有 `<Summary>` / `<Pages>` 等标签。
- **方案 C（淘汰）**：全量 ComicInfo v2.1 40+ 字段编辑器。明显违背克制诉求，导致信息页臃肿且维护面失控。

## 4. 详细设计

### 4.1 统一图片格式（`domain/source/ImageFormats.kt` 及接入点）

1. **新建** `android/domain/src/main/kotlin/com/cyanix/pixfold/domain/source/ImageFormats.kt`（纯 Kotlin，零 Android 依赖）：
   - 唯一常量：
     ```kotlin
     val SUPPORTED_IMAGE_EXTENSIONS: Set<String> = setOf(
         "jpg", "jpeg", "png", "webp", "gif", "bmp", "avif", "jxl", "tif", "tiff", "heic", "heif",
     )
     ```
   - `isSupportedImageExtension(fileName: String): Boolean`：取 `fileName` 最后一个 `/` 或 `\` 之后的叶子名；若以 `.` 开头（隐藏文件，如 `.jpg`）、无 `.` 或 `.` 在末尾则返回 `false`；否则取 `.` 后小写判断是否在 `SUPPORTED_IMAGE_EXTENSIONS` 中。
   - `isSupportedImageMime(mimeType: String?): Boolean`：规范化（`lowercase().substringBefore(';').trim()`）后判断 `startsWith("image/") && this != "image/svg+xml"`（SVG 非位图漫画页，显式排除）。
2. **接入点去重**：
   - `SourceDoc.kt`：`isImage` 改为 `!isDirectory && (isSupportedImageMime(mimeType) || (isGenericOrBlankMime(mimeType) && isSupportedImageExtension(displayName)))`（**本方决策**：仅当 MIME 为空白、`*/*`、`application/octet-stream` 或 `application/binary` 时才启用后缀兜底；既解决 SAF 上报通用二进制 MIME 漏扫 `.webp` / `.avif` / `.heic` / `.jxl` / `.tif` 的问题，又保持既有契约与 `SourceGroupsTest` 中「`text/plain` 伪装 `.jpg` 被拒」不变）。
   - `SourceProbe.kt`：删除私有 `ARCHIVE_IMAGE_EXTENSIONS`，改调 `isSupportedImageExtension(fileName)`。
   - `ShareImportState.kt`：删除私有 `SHARED_IMAGE_EXTENSIONS`，`classifySharedItem` 改引 `SUPPORTED_IMAGE_EXTENSIONS` 与 `isSupportedImageMime`；`imageExtFromMime` 补齐 `avif`、`heic`、`heif`、`jxl`、`tiff`（含 `tif`）、`bmp` 映射（`image/jpeg` 仍映 `jpg`）。
3. **分享无后缀魔数嗅探**（`ShareIntentParser.kt` 的 `sniffFallbackMime`）：
   - 读取头部缓冲由 12 字节扩至 **32 字节**（循环读取，遇 EOF 提前结束，兼容短文件）。
   - 在既有 ZIP/CBZ、PNG、JPEG、GIF、WebP 之后补充纯 Kotlin 判定：
     - **BMP**：`len >= 2` 且 `header[0] == 'B' && header[1] == 'M'` → `"image/bmp"`；
     - **TIFF**：`len >= 4` 且（`II*\0` = `49 49 2A 00` 或 `MM\0*` = `4D 4D 00 2A`）→ `"image/tiff"`；
     - **JXL**：
       - 裸流：`len >= 2 && header[0] == 0xFF && header[1] == 0x0A` → `"image/jxl"`；
       - 容器：`len >= 12` 且前 12 字节为 `00 00 00 0C 4A 58 4C 20 0D 0A 87 0A` → `"image/jxl"`；
     - **ISO BMFF（AVIF / HEIC / HEIF）**：`len >= 12` 且 `header[4..7] == "ftyp"`：
       - 从偏移 `8..11`（major brand）与 `16 until min(len - (len % 4), 32)` 按 4 字节步进收集 ASCII brand 集合（跳过偏移 `12..15` 的 minor version）；
       - 优先级判定：含 `avif` 或 `avis` → `"image/avif"`；否则含 `heic` / `heix` / `hevc` / `hevx` → `"image/heic"`；否则含 `heif` / `heim` / `heis` / `mif1` / `msf1` → `"image/heif"`。
   - **本方决策说明**：将读取长度定为 32 字节可在单次读盘内覆盖绝大多数 `ftyp` 的 major brand + 前 4 个 compatible brands，避免引入额外流定位复杂度。

### 4.2 标签规范化与领域模型

1. **新建** `android/domain/src/main/kotlin/com/cyanix/pixfold/domain/comic/ComicTags.kt`：
   - `parseTagsInput(raw: String): List<String>`：按英文 `,`、中文 `，`、`\n`、`\r` 拆分 → 逐项 `trim()` → 过滤空串 → 调用 `normalizeTags`。
   - `normalizeTags(tags: List<String>): List<String>`：逐项 `trim()`、过滤空串，按 `lowercase(Locale.ROOT)` 大小写不敏感去重，保留首次出现的大小写与原始顺序。
   - `formatTagsXmlValue(tags: List<String>): String`：`normalizeTags(tags).joinToString(", ")`。
   - `mergeAppendedTags(existing: List<String>, toAdd: List<String>): List<String>`：`normalizeTags(existing + toAdd)`（保留现有顺序并在末尾追加新标签，大小写不敏感去重）。
   - `sameTagSet(a: List<String>, b: List<String>): Boolean`：规范化后的大小写不敏感有序/内容比对（**本方决策**：按规范化列表 `map { it.lowercase(Locale.ROOT) }` 逐项比对，使用户调整标签顺序或增删标签都能触发「恢复建议值」与批量更新修订单变更检测）。
2. **元数据枚举与值类型**：
   - `TextKey` 新增 `MetaFieldTags`。
   - `values/domain_strings.xml` 新增 `<string name="domain_meta_field_tags" translatable="false">Tags</string>`（并在 `values-zh/` 若需对齐则遵循既有 `MetaField` 约定——与 `Title`/`Series`/`Writer`/`Volume`/`LanguageISO` 一致仅放 `values/` 并登记到 `TranslationCoverageTest.kt` 白名单）。
   - `MetaField` 新增 `Tags(TextKey.MetaFieldTags)`。
   - `MetaValue` 新增 `data class Tags(val tags: List<String>) : MetaValue`。
3. **`ComicVolume` 新增带默认值的字段**（保持向后兼容，不破坏既有测试夹具）：
   - `tagsSug: Suggestion<List<String>> = Suggestion(emptyList(), "")`：仅当已有 `ComicInfo.xml` 存在非空 `<Tags>` 时由 `applyExistingComicInfo` 填入，来源为 `COMIC_INFO_SOURCE`；目录名不推导标签。
   - `tags: List<String> = emptyList()`：当前已规范化标签列表。
   - `extraComicInfoElements: List<PreservedXmlElement> = emptyList()`：从已有 `ComicInfo.xml` 保留的未受管直接子元素（定义：`data class PreservedXmlElement(val localName: String, val xml: String)`）。
   - `sourcePageCount: Int? = null`：从已有 `ComicInfo.xml` 读取的正整数 `<PageCount>`（仅 `> 0` 保留，否则 `null`）。仅当 `volume.pageCount == 0` 时作为 `ComicInfo.build` 的 `<PageCount>` 兜底值，避免未探测页数的归档重写时丢掉原有页数。
   - `comicInfoProbed: Boolean = false`（**本方决策**）：非持久化运行时标记，仅在 `applyExistingComicInfo` 对该卷完成真实 XML 探测（成功读出 `ComicInfoData`，含确认缺失条目的空对象，不含读取/解析失败的 `null`）时置 `true`；用于 `LibraryReconcile` 区分「零 IO 未探测的 `baseVolumes`」与「已确认删包或外部清空标签的真实结果」。
4. **字段规则与对账约束**：
   - `ComicVolume.pendingIssueOf(MetaField.Tags)` 恒返回 `null`（空标签是合法终态，不标红、不进 `pendingIssues`）。
   - `DIR_META_FIELDS`（`MetaEdit.kt`）**明确不包含 `MetaField.Tags`**（「按目录结构获取」绝不清空用户标签）。
   - `COMIC_INFO_META_FIELDS`（`CollectionWorkbenchState.kt`）**包含 `MetaField.Tags`**（使变更统计准确反映标签偏离）；`NUMBERING_META_FIELDS` 保持不变，新增独立常量 `TAGS_META_FIELDS = listOf(MetaField.Tags)` 供分组信息页独立成卡渲染。
   - `setMetaValue(volume, MetaField.Tags, MetaValue.Tags(raw))`：存入 `normalizeTags(raw)` 并标记 `MetaField.Tags in overridden`。
   - `useSuggestion(volume, MetaField.Tags)`：回到 `normalizeTags(volume.tagsSug.value.orEmpty())` 并移除 `MetaField.Tags` 例外标记。
   - `unchangedFromSuggestion(volume, MetaField.Tags)`：`sameTagSet(volume.tags, volume.tagsSug.value.orEmpty())`。
   - `LibraryReconcile.kt`：刷新对账时若 `MetaField.Tags in old.overridden || !sameTagSet(old.tags, old.tagsSug.value.orEmpty())`，保留 `old.tags`；对 `extraComicInfoElements`、`sourcePageCount`、`tagsSug` 与 `comicInfoProbed`——若 `fresh.comicInfoProbed == true` 则采纳 `fresh` 的最新值（确保删包或外部删除标签后不会残留陈旧数据）；若 `fresh.comicInfoProbed == false`（零 IO 的 `syncBase` 路径）则保留 `old` 既有探测结果，避免静默冲掉已读到的未知标签。
   - `ComicInfoReader.kt` 的 `applyExistingComicInfo` 与 `withComicInfoValues`：同步回填 `tags`、`extraComicInfoElements`；`applyExistingComicInfo` 同时置 `comicInfoProbed = true`、回填 `sourcePageCount`，并在 `existing.tags` 非空时更新 `tagsSug`；`withComicInfoValues` 只改当前值与保留的 XML 节点，仅在 `volume.pageCount == 0` 时更新 `sourcePageCount`（**本方决策**：避免已有 `pageCount > 0` 的卷回填 `sourcePageCount` 破坏 `original == withComicInfoValues(original, ComicInfo.build(original))` 往返等价契约）。
   - `BookEditState.kt` 的 `applyBookEditToVolume`（**本方决策**）：清零 `packedPageCount = null` 时同步清零 `sourcePageCount = null`，防止 S7 改书删光所有页后回退写入原包的陈旧 `<PageCount>`。
   - *边界核对*：`WithComicInfoValuesTest` 既有契约 `original == withComicInfoValues(original, ComicInfo.build(original))` 必须在携带 `tags`、`extraComicInfoElements` 与 `sourcePageCount`（含 `pageCount > 0` 与 `pageCount == 0` 两种夹具）时均严格成立。

### 4.3 `ComicInfo.xml` 生成与第三方标签无损保真

1. **受管 7 标签相对顺序**（遵循 Anansi ComicInfo v2.0 / v2.1 `xs:sequence`）：
   - `Title` → `Series` → `Number` → `Writer` → `Tags` → `PageCount` → `LanguageISO`。
   - 保持既有 `Title < Series < Number < Writer < LanguageISO` 顺序断言 100% 兼容。
2. **空值写入规则**：
   - `Title`、`Series`、`Number`、`Writer`、`Tags`、`LanguageISO` 六个字符串/枚举受管标签延续 2026-10-22 统一自闭合空标签规则（`tags` 为空时写入 `  <Tags />`，非空时写入 `  <Tags>${escape(formatTagsXmlValue(tags))}</Tags>`）。
   - **`<PageCount>` 例外（XSD `xs:int` 硬约束）**：计算 `effectivePageCount = volume.pageCount.takeIf { it > 0 } ?: volume.sourcePageCount?.takeIf { it > 0 }`；若非空则写入 `  <PageCount>$effectivePageCount</PageCount>`，否则**省略整个标签**（绝不写 `<PageCount />` 或 `<PageCount>0</PageCount>`）。
3. **第三方未知元素无损解析与序列化**（`ComicInfoReader.kt`）：
   - **受管字段解析升级（本方决策）**：将 `parseComicInfo` 的 7 个受管字段读取从 `getElementsByTagName`（区分大小写、含后代、不支持前缀）改为**遍历 `root.childNodes` 的直接子 `Element` 并按 `localName`（无前缀取 `nodeName`）大小写不敏感匹配**，避免 `<ci:Title>` / `<title>` 既被排除出未知元素又读成 `null` 而静默丢失，并同步更新 `ComicInfoReaderTest` 原「带前缀读不到」的旧断言。
   - 凡局部名小写不在受管集合 `{"title", "series", "number", "writer", "tags", "pagecount", "languageiso"}` 中的直接子 `Element`，使用纯 Kotlin DOM 序列化器输出为 `PreservedXmlElement(localName, xml)`。
   - **纯 Kotlin DOM 序列化器约束**（零 `javax.xml.transform.Transformer` 平台差异，确保 JVM 与 Android Harmony 输出逐字节一致）：
     - 保留元素名（带原前缀若存在）、全部属性（按原序转义 `&` `<` `>` `"`）；
     - **命名空间自包含（本方决策）**：若保留元素或其后代/属性使用了 `prefix:name` 且该元素自身未声明 `xmlns:prefix`，则从文档祖先/根节点补齐对应的 `xmlns:prefix="uri"` 声明写在保留元素起始标签上，保证 `ComicInfo.build` 在不污染根节点的前提下输出合法、可被 `isNamespaceAware = true` 重新解析的 XML；
     - 递归序列化子 `Element`、`Text`（去除仅空白的排版缩进文本避免每次往返叠出多余空行）、`CDATASection`（原样输出 `<![CDATA[...]]>`）；
     - 无子元素且无文本的空元素输出自闭合 `<Foo attr="x" />`；
     - 多行复合元素（如 `<Pages>`）以 2 空格基准缩进规整输出，单行叶子元素单行输出。
   - *注*：实施前须在 `ComicInfoXml.kt` 校验内置 `COMIC_INFO_V2_1_ELEMENT_ORDER` 标准序表与官方 `anansi-project/comicinfo` `drafts/v2.1/ComicInfo.xsd` 完全一致（含 `Title`, `AlternateSeries`, `AlternateNumber`, `AlternateCount`, `Series`, `Number`, `Count`, `Volume`, `Summary`, `Notes`, `Year`, `Month`, `Day`, `Writer`, `Penciller`, `Inker`, `Colorist`, `Letterer`, `CoverArtist`, `Editor`, `Translator`, `Publisher`, `Imprint`, `Genre`, `Tags`, `Web`, `PageCount`, `LanguageISO`, `Format`, `BlackAndWhite`, `Manga`, `Characters`, `Teams`, `Locations`, `ScanInformation`, `StoryArc`, `StoryArcNumber`, `SeriesGroup`, `AgeRating`, `Pages`, `CommunityRating`, `MainCharacterOrTeam`, `Review`, `GTIN` — 具体前后顺序以官方 XSD 为准核对）。
4. **合并输出顺序**（`ComicInfo.build`）：
   - 将受管 7 标签（`PageCount` 为 `null` 时跳过）与 `extraComicInfoElements` 放入同一输出槽位；
   - 按 `COMIC_INFO_V2_1_ELEMENT_ORDER` 索引排序（同键/未知标签稳定保序），不在标准序表中的自定义标签按原相对顺序附于 `</ComicInfo>` 之前。
   - **幂等性**：`withComicInfoValues(v, ComicInfo.build(v))` 必须保持 `tags`、`extraComicInfoElements`、`sourcePageCount` 逐项一致。
5. **计划可解释与批量更新修订单**：
   - `VolumePackPlan.describe()`：既有 5 参数 `TextKey.PackWriteComicInfo` 保持原样（不破坏既有数十处文案契约）；当 `v.tags.isNotEmpty()` 时，紧随其后追加一行 `Msg(TextKey.PackWriteComicInfoTags, listOf(formatTagsXmlValue(v.tags)))`（中文：`标签：%1$s` / 英文：`Tags: %1$s`）。
   - `buildBatchCbzUpdateSheet`（`ShelfBatchState.kt`）：同步比对 `tagsSug` 与当前 `tags`（若 `!sameTagSet` 则追加一条 `BatchCbzFieldChange(MetaField.Tags, formatTagsXmlValue(sug), formatTagsXmlValue(cur))`）。

### 4.4 标签库与底部抽屉

1. **领域层**（`android/domain/src/main/kotlin/com/cyanix/pixfold/domain/bench/TagLibrary.kt`）：
   - `SavedTag(val name: String, val isFavorite: Boolean = false, val lastUsedAtEpochMs: Long = 0L, val createdAtEpochMs: Long = 0L)`
   - `TagLibraryState(val savedTags: List<SavedTag> = emptyList(), val recentTags: List<String> = emptyList())`
   - 常量：`TAG_LIBRARY_MAX_SAVED = 200`、`TAG_LIBRARY_MAX_RECENT = 12`、`TAG_QUICK_PICK_DEFAULT = 8`。
   - 端口 `TagLibraryStore`（**平台持久化接口，不得列入 `compose_stability.conf`**）：`load(): TagLibraryState` / `save(state: TagLibraryState)`，并附 `InMemoryTagLibraryStore` 供单测与默认回退。
   - 纯函数：
     - `addSavedTags(state, rawOrNames, nowEpochMs)`：经 `parseTagsInput` / `normalizeTags` 拆分去重，若库内已存在（大小写不敏感）则保留原项并刷新 `lastUsedAtEpochMs`，新项按 `createdAtEpochMs = nowEpochMs` 加入（总量上限 200，超出时优先淘汰最久未用的非收藏标签），并从 `recentTags` 移除已入库的同名临时标签。
     - `removeSavedTag(state, tagName)`：仅从 `savedTags` 移除（大小写不敏感），**绝不修改任何 `ComicVolume.tags` 或 `BatchMetaDraft.tags`**；同时如用户删掉了它，也从 `recentTags` 清理同名项以免「删完还躺在最近里」。
     - `toggleFavoriteTag(state, tagName)`：切换对应 `SavedTag.isFavorite`。
     - `recordTagUsage(state, tags, nowEpochMs)`：对于已入库的标签刷新 `lastUsedAtEpochMs`；对于未入库的临时标签前置插入 `recentTags`（大小写不敏感去重，截断至 `TAG_LIBRARY_MAX_RECENT = 12`）。
     - `quickPickTags(state, excludeTags = emptyList(), maxCount = TAG_QUICK_PICK_DEFAULT): List<String>`：排除已选标签后，按「收藏（最近使用倒序）→ 非收藏库内常用（最近使用倒序、创建时间倒序）→ 未入库最近使用」顺序取前 `maxCount` 个。
2. **持久化层**（`android/app/src/main/kotlin/com/cyanix/pixfold/data/SharedPrefsTagLibraryStore.kt`）：
   - 完全对齐 `SharedPrefsNamingTemplateStore`：prefs 名 `pixfold_tag_library`、key `tag_library_v1`、`Json { ignoreUnknownKeys = true; encodeDefaults = true }`，损坏 JSON 静默回退 `TagLibraryState()`，绝不在启动或组合期崩溃。
   - 宿主注入缝：在 `PixFoldApp.kt` 中与 `namingTemplateStore` 同构增加 `tagLibraryStore: TagLibraryStore? = null` 可注入参数，并在根目录以 `mutableStateOf` 持有当前 `TagLibraryState`（所有写操作同步落盘并即时刷新单本信息页与批量面板）。
   - **R8 Keep 规则**（`android/app/proguard-rules.pro`）：新增 `SharedPrefsTagLibraryStore$StoredSavedTag`、`SharedPrefsTagLibraryStore$StoredTagLibrary`（及各自 `$Companion` 与 `$$serializer`）规则，与 `StoredTemplate` / `StoredRecord` 样式完全一致。
3. **抽屉 UI**（`android/app/src/main/kotlin/com/cyanix/pixfold/ui/bench/TagLibrarySheet.kt`）：
   - 复用既有 `BottomUpSheet`（自带 `DialogBlurHost` 高斯模糊与下拉收回，宽屏 `560.dp` 限宽）。
   - **文本草图**：
     ```text
     ┌────────────────────────────────────────────┐
     │                  ━━━━━                     │
     │  常用标签库                                 │
     │  [ 输入新标签（支持逗号分隔）     ]  [添加] │
     │                                            │
     │  收藏                                      │
     │  ────────────────────────────────────────  │
     │  ✓ 全彩                         [★]  [×]  │
     │  ────────────────────────────────────────  │
     │    单行本                       [★]  [×]  │
     │                                            │
     │  常用标签                                   │
     │  ────────────────────────────────────────  │
     │    汉化                         [☆]  [×]  │
     │                                            │
     │  最近使用（未入库）                          │
     │  ────────────────────────────────────────  │
     │  ✓ 短篇                         [+]  [×]  │  ← [+] 一键收入标签库
     └────────────────────────────────────────────┘
     ```
   - **交互规则**：
     - 顶部输入框 + `添加` `FilledTonalButton`：直接加入常用标签库并清空输入框，**不自动关闭抽屉**（方便连续添加/整理）。
     - 列表每行高 `≥ 48dp`：轻点整行立即切换该标签在当前上下文（单本 `ComicVolume.tags` 或批量 `BatchMetaDraft.tags`）中的选中态（左侧显勾选图标 `ic_check` 与语义 `selected`）。
     - 库内项右侧提供两枚 ≥48dp 图标按钮（配 `TooltipBox` 长按提示 + `contentDescription`）：收藏星标（`ic_star_filled` / `ic_star_outlined`）与从库删除（`ic_close`）。
     - 未入库的「最近使用」项右侧提供「收入标签库」（`+`）与「从最近移除」（`×`）。
     - 抽屉全部为空时居中渲染简洁引导文案。

### 4.5 单本信息页与书架批量设置 UI

1. **单本信息页**（`MetadataPage.kt`）：
   - `groupedLayout = true`（图集工作台「信息」Tab）：在 `编号与语言` 卡片下方、`输出配置` 卡片上方插入安静卡片 **`标签`**（`TAG_META_GROUP_TAGS`）。
   - `groupedLayout = false`（工作流 B 步骤 2 元数据页）：在 `LanguageRow` 下方渲染同构的 `TagsFieldRow`。
   - **文本草图**：
     ```text
     ┌────────────────────────────────────────────┐
     │ 标签                    [标签库]   [↺]     │
     │ [全彩 ×]  [短篇 ×]                         │
     │ [ 添加标签，逗号或回车确认...      ]  [+]  │
     │ 常用：[单行本] [汉化] [长篇] [纯爱]         │
     │ 建议：全彩, 短篇（已有 ComicInfo.xml…）     │  ← 仅存在建议值或无时简洁展示
     └────────────────────────────────────────────┘
     ```
   - **输入体验**：支持 `ImeAction.Done` 回车或输入 `,` / `，` 自动拆分添加并清空输入框；添加时自动调用 `recordTagUsage`（但不强制把临时标签塞进常用库，避免库被一次性词污染）。
   - **「恢复建议值」按钮**：与其余字段同构，复用 `MetaActionButton` 与 `!unchangedFromSuggestion(volume, MetaField.Tags)` 启用判据。
   - **「扩展字段」折叠说明区升级**（保留 `TAG_META_EXTENDED_TOGGLE` / `TAG_META_EXTENDED_CONTENT`）：展开后如实展示当前卷 `<PageCount>` 自动写入状态（如「打包/更新时自动写入 PageCount：180」或「待探测页数后自动写入」）以及本卷已从原包保留的第三方标签名清单（如「已保留原包标签：Summary, Genre, Pages」；无保留标签时说明更新已有 CBZ 会自动保留未编辑的第三方标签）。
2. **书架多选「批量设置」**（`ShelfBatchPanels.kt` + `ShelfBatchState.kt`）：
   - 新增 `enum class BatchMetaTagsMode { Append, Replace }`。
   - `BatchMetaDraft` 新增：
     - `tags: List<String> = emptyList()`
     - `tagsMode: BatchMetaTagsMode = BatchMetaTagsMode.Append`
     - `hasAnyActiveField` 同步包含 `tags.isNotEmpty() || tagsMode == BatchMetaTagsMode.Replace`（允许用户显式选「覆盖标签」且留空来批量清空标签；*边界*：默认处于 `Append` 且 `tags` 为空时不触发修改）。
   - **本方决策说明**：当 `tagsMode == BatchMetaTagsMode.Append` 时为避免逐卷结果不同而无法直接复用 `batchApply` 单值接口，`buildBatchMetaRevisionSheet` 对 `Append` 模式逐卷调用 `mergeAppendedTags(vol.tags, draft.tags)`，并严格遵守既有 `included` 与 `MetaField.Tags in overridden`（除非 `forceOverrideExceptions`）规则；对 `Replace` 模式直接走 `batchApply` 写入 `MetaValue.Tags(draft.tags)`。两种模式写入后均清除 `MetaField.Tags` 的 `overridden` 标记（与现有 `batchApply` 语义一致）。
   - **文本草图（批量 `标签` 卡片）**：
     ```text
     ┌────────────────────────────────────────────┐
     │ 标签                            [标签库]   │
     │ [ 追加标签 ]  [ 覆盖标签 ]  ← M3E 2连切换  │
     │ [全彩 ×]  [汉化 ×]                         │
     │ [ 添加标签，逗号或回车确认...      ]  [+]  │
     │ 常用：[单行本] [长篇]                       │
     │ （覆盖模式下留空表示清空所选卷的标签）       │  ← 仅 Replace + 空列表时提示
     └────────────────────────────────────────────┘
     ```
   - 应用批量设置时同步调用 `recordTagUsage(state, draft.tags, now)`；修订单卡片按 `formatTagsXmlValue` 展示 `Tags` 变更前后文本。
   - **书架主流程按需探测 `ComicInfo.xml`（本方决策）**：`HomeRoute` 默认不扫描 XML，为守住「严禁静默清空第三方标签」与批量 `Append` 的正确性，进入 `BatchMetaEditPanel` 或 `BatchCbzUpdatePanel`（含 `ActivityRouteContent` 对 `UpdateMetadata` 的重试）时，若选中 CBZ 卷中存在 `comicInfoProbed == false` 的条目，先在 IO 线程按需调用 `volumeLoader.requestProbe` / `probeVolumesWithSaf` 完成选中卷的 `ComicInfo.xml` 探测（期间展示轻量加载态，探测完毕才允许执行写入）。
   - **双语资源**：所有新增用户文案同步写入 `values/`（英文）与 `values-zh/`（中文），严格避免 `ExtraTranslation` / `UnusedQuantity` / 硬编码中文。
   - **S8 外部分享第三方 CBZ 探测（用户拍板 A）**：分享导入临时副本 `file://` CBZ 时（`PixFoldShareAndProbe.kt`），直接读取暂存 CBZ 自身的 `ComicInfo.xml` 并应用 `applyExistingComicInfo`（保真其 `<Tags>`、`<PageCount>` 与第三方未知标签）；`PixFoldBenchRoutes.kt` 中探测 SAF 导出目录仅合并目标目录的冲突/输出存在状态（`outputExists`、`existingOutputNames`、`packedPageCount` 等导出侧信息），严禁覆盖或丢弃源 CBZ 自身的 `tagsSug`、`extraComicInfoElements`、`sourcePageCount`、`comicInfoProbed`。
   - **批量 `Tags` 范围（用户拍板 A）**：批量 `Tags`（追加/覆盖 + 标签库抽屉）仅落在书架多选 `BatchMetaEditPanel`；工作流 B 底部旧 `MetadataPage.BatchSection` 维持现有 `Series` / `Writer` / `OutputDir` 不变。

### 4.6 验收清单三项收尾（`docs/notes/2026-12-25-d4-ui-redesign-device-checklist.md`）

1. 勾选 `60/120Hz 动效与模糊手感`（2026-12-30 用户实测通过）。
2. 补勾 r9 次要观察第 3 条（`e68ec50` 已引入不可变 `sourceCbzFileName` / `existingCbzFileName`，`ShelfBatchState.kt` 与 `SafMetaUpdater.kt` 已统一按源文件名定位并配齐单测）。
3. 将第 109–112 行的「自动 24h 清理」旧描述对齐为 r10 实装的 `cleanCacheOnLaunch`（打开应用时自动清理缓存，见 `PixFoldApp.kt` 冷启策略与 `DiskCacheManager.kt`），注明现有冷启逻辑与单测覆盖情况。

## 5. 约束、验证与留给实施者的边界

### 5.1 强制约束与验证顺序
- **UI 出图顺序（`AGENTS.md §7.4`）**：UI 改动完成后，先通过 `:app:recordRoborazziDebug` 输出受影响页面的双主题离线预览图（浅色 / 纯黑，覆盖单本信息页 `标签` 卡片、`TagLibrarySheet` 抽屉、批量 `标签` 卡片与横屏双栏场景）给用户目视确认外观，**确认后再补测、变异、重录既有受影响黄金图**。
- **闸门与测试**：
  - `:domain:test`：图片格式后缀/MIME、魔数分类、`parseTagsInput`/`normalizeTags`/`mergeAppendedTags`、`<Tags>`/`<PageCount>` 顺序与空值规则、第三方未知元素无损往返幂等、`TagLibrary` 纯函数上限/收藏/最近/删除隔离、批量追加与覆盖修订单、`LibraryReconcile` 对账保真。
  - `:app:testDebugUnitTest`：`ShareIntentParser.sniffFallbackMime` 魔数测试、`SharedPrefsTagLibraryStore` 损坏回退与 round-trip、`MetadataPage` 与 `TagLibrarySheet` 与 `BatchMetaPanel` 交互/无障碍/几何断言（含 ≥48dp 触控与 `TooltipBox` 包装）。
  - 变异验证：对核心判据（`SourceDoc` 后缀兜底、`PageCount <= 0` 省略、未知元素保真、删除库内标签不改卷、`DIR_META_FIELDS` 不含 `Tags`、批量 `Append` 去重）执行变异并确认 `KILLED`。
  - 五道闸门 `gate.sh --visual --rerun-tasks`（lint 零告警 / 零错误、Roborazzi 零漂移）。
  - Release R8 `gate.sh :app:assembleRelease --rerun-tasks` 并核查 `mapping.txt` 保留 `StoredSavedTag`、`StoredTagLibrary` 及其 `$Companion` / `$$serializer`。
- **真机验收**：仅在获用户当次授权后连接设备验证，严格遵守 `AGENTS.md §7.3`（零造假数据、收尾清理）。

### 5.2 留给实施者（`writing-plans`）决定的细节
- `testTag` 常量具体命名与落点（须保证同屏唯一）。
- `ComicTags.kt` / `TagLibrary.kt` / `TagLibrarySheet.kt` 内部私有函数与 Composable 的拆分粒度。
- 离线预览图测试类与具体双主题场景组合（需覆盖上述 4 处新增/修改界面）。
- 哪些既有 Roborazzi 黄金图受信息页新增 `标签` 卡片影响需重新录制。
- 单测用例组织与变异脚本编号（M1..Mn）。
