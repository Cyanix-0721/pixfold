# D4a / D5 发版前收口三切片设计规格（书架折叠检索筛选 · 配置备份恢复与重置 · 边缘抽检与文档收口）

- **日期**：2026-12-31
- **状态**：用户已拍板核心方向与推荐方案（本轮仅作规格与实施计划落盘，暂不改业务代码）
- **所属阶段**：D4a UI 细节打磨 + D5 增强收口（发版前最后三个独立切片）
- **分支规划**（按顺序逐一切片开分支、逐一合回 `dev`）：
  1. **Slice 1**：`d4/shelf-search-and-filter` —— 书架「放大镜」折叠检索与多维整理筛选
  2. **Slice 2**：`d4/json-backup-restore` —— `设置 → 存储` JSON 配置备份、恢复与统一「恢复默认设置」
  3. **Slice 3**：`d4/final-edge-and-docs` —— 剩余 2 项边缘 UI 抽检与 `HANDBOOK.md` §9.8 / §11 发版前文档收口

---

## 1. 背景、意图与产品边界（Intent & Why）

`r14`（`d4/rich-formats-and-metadata`，合并提交 `314f0ea`）完成后，PixFold 已具备多格式图片识别（含 32B 魔数嗅探）、`ComicInfo.xml` v2.1 `<Tags>` / `<PageCount>` / 第三方未知标签无损透传、常用标签库 `TagLibrarySheet` 以及书架多选按需探测能力。

距离「MVP 彻底实现后发版」（`HANDBOOK.md` §9.7）还剩三块面向**真实日常整理效率与长期自用可靠性**的缺口：

1. **书架规模化整理定位缺口（Slice 1）**：当工作区积累数十上百个文件夹与已打包 CBZ 时，用户需要快速找出「还没打标签的 CBZ」「缺卷号/作者待确认的目录」「某位作者或同时带多个标签的一批本子」，然后一键全选做批量设置、批量打包或批量更新元数据。用户明确界定产品定位：**「毕竟不是靠这个软件看本子只是作为整理使用」**——检索面板应当默认收起不占首屏高度，按需点放大镜展开，且不能拖慢日常进书架的冷启动速度。
2. **跨重装 / 换机配置资产保护与重置收口（Slice 2）**：用户自定义的命名模板（`NamingTemplateStore`）、积累的常用标签库（`TagLibraryStore`）与个性化设置（`PixFoldSettings`）目前仅存在应用私有 `SharedPreferences` 中，卸载或换机即丢失；同时用户要求在 `设置 → 存储` 的备份/导入旁**一并提供「恢复默认设置」**，将分散在页面最底部 `关于` 区之外的重置能力与配置备份/导入收拢到同一处管理。
3. **发版前最后两项边缘视觉/交互抽检与权威文档归档（Slice 3）**：联合真机验收总表 [`docs/notes/2026-12-25-d4-ui-redesign-device-checklist.md`](../../notes/2026-12-25-d4-ui-redesign-device-checklist.md) 仅剩「未选工作区 `WorkspaceState.None` 空态 & 未授权最近工作区重授权」与「`1.3×` 字体 + 中文 IME 下单本交付页 `ComicInfo.xml` 11sp 语法高亮代码卡」两项边缘场景待勾完；同时 `HANDBOOK.md` §9.8（D5 清单）与 §11（1–8 条早期开放问题）需与已落地的代码事实对齐归档。

---

## 2. 目标、非目标与反目标（Goals / Non-Goals / Anti-Goals）

### 2.1 目标（Goals）
- **零首屏空间税、零冷启探测税的书架检索**：默认折叠在顶栏 `🔍` 按钮后；首次展开时才按需后台探测未读 `ComicInfo.xml` 的 CBZ（复用 `probeAndReconcileVolumes` 保住未落盘草稿）。
- **「筛选 → 全选 → 批处理」无缝闭环**：筛选激活时，书架只渲染命中项，多选顶栏 `全选` 严格只选中**当前筛选可见项**，且切换筛选条件时自动剔除已不可见的选中项，杜绝误改屏幕外隐藏图集。
- **零新增权限的单文件配置备份/恢复/重置**：纯走系统 SAF `CreateDocument` / `OpenDocument`，离线校验预览后再写存储，支持「合并保留（默认）」与「完全覆盖」，并将「恢复默认设置」统一收口进 `设置 → 存储`。
- **双栏横屏、纯黑 OLED、`1.3×` 大字号与 Release R8 全兼容**。

### 2.2 非目标（Non-Goals）
- 不做漫画阅读器级全文检索、页内 OCR 搜索或在线元数据刮削（PixFold 纯离线整理工作台）。
- 不备份设备绑定的 SAF 目录树持久化 URI（`SafTreeStore`）与绑定具体文件路径的活动撤销历史（`SharedPrefsActivityHistoryStore`）——跨设备/重装后 SAF 授权令牌在系统层必然失效，强行导入只会制造伪有效死链接。
- 不自动联网同步（WebDAV / 云盘同步留作未来发版后按需评估的独立增强）。

### 2.3 反目标（Anti-Goals：技术上能跑但违背产品原则的做法）
- **禁止进书架即全量解包读取所有 CBZ 的 `ComicInfo.xml`**：会破坏大工作区（含 4.7 GiB 级归档）进页流畅度。
- **禁止在筛选态下让「全选」选中被过滤隐藏的图集**：违反 `AGENTS.md` §2 第 1/5 条「执行范围透明可解释」。
- **禁止在 Android 输入框打字中途拦截 `,`/`，` 同步清空或改写缓冲区**：`r14` 字节码已实证任何打字中途改写都会触发 `ComposeInputMethodManager.restartInput()` 导致 Gboard 吞字。
- **禁止在 `设置 → 存储` 与 `设置 → 关于` 同时保留两个 `恢复默认设置` 按钮**：竖屏单列滚动时会出现重复危险按钮，也会破坏单一 `TAG_SETTINGS_RESET` 语义节点。

---

## 3. 全局硬约束（Constraints）

1. **模块纯净边界**：`:domain` 保持零 Android 依赖与零第三方依赖（`AdapterBoundaryTest` 常驻守卫；`:domain` 不引入 `kotlinx-serialization`）。纯筛选模型/算法与纯备份合并/重置模型放 `:domain`，`@Serializable` JSON Wire DTO 与 SAF 读写放 `:app/data/`。
2. **Release R8 序列化守卫**：`:app` 新增的所有 `@Serializable` 类必须在 `android/app/proguard-rules.pro` 显式登记类本身、`$Companion.serializer(...)` 与 `$$serializer` keep 规则，并在离线 R8 / `mapping.txt` 校验中核实。
3. **形状与布局源码守卫**：
   - `SettingsScreen.kt` 严禁出现 `RoundedCornerShape(` 或其 import（受 `M3eHomeWorkspaceSettingsTest` 源码扫描守卫约束），统一使用 `ListItemDefaults.segmentedShapes`、`CircleShape`、`ButtonDefaults.shapes()` 与 `MaterialTheme.shapes`。
   - 书架筛选胶囊容器必须使用自动换行 `FlowRow`，严禁使用 `Row + horizontalScroll`（受 `ChipRowWrappingTest` 同类无障碍折行原则约束，`361dp @ 1.3×` 不得横向溢出）。
4. **触控与无障碍红线**：所有可见可点控件（顶栏 `🔍`、清空输入 `×`、折叠摘要条按钮、筛选胶囊、设置分段项）触控目标均 `≥ 48dp`，纯图标按钮必配 `contentDescription`。
5. **UI 出图 → 真机授权 → 补测顺序（`AGENTS.md` §7.4）**：每个含 UI 变动的切片实施时，必须先经 `uv run scripts/live_preview.py render <target>` 出双主题图供用户目视确认，再单独申请当次真机授权，真机通过后补齐红→绿测试与变异验证。

---

## 4. 方案比选与裁决记录（Approaches）

### 4.1 Slice 1：书架检索与筛选面板形态
- **方案 1A（常驻顶栏搜索框 + 常驻芯片行）**：进书架直接占掉 `110–160dp` 纵向高度；在 `361dp` 竖屏与 `794×361dp` 矮横屏下严重挤压首屏 2:3 书封可视面积。已淘汰。
- **方案 1B（独立全屏搜索页路由）**：跳出书架后无法直接复用书架原地的系列分组卡片、长按多选与底部 `ShelfBatchActionBar`（「批量设置 / 批量打包 / 更新元数据」）。已淘汰。
- **方案 1C（用户拍板 ✅：顶栏 `🔍` 按需展开内联 `QuietSection` + 收起态单行筛选摘要条）**：
  - 默认收起，首屏零额外高度占用，且日常不触发 CBZ `ComicInfo.xml` 探测；
  - 点 `🔍` 在书架列表顶部内联展开筛选卡，首次展开时才后台按需探测未读 CBZ；
  - 设好筛选后即使点 `🔍` 收起面板，仍保留一行紧凑 `筛选中：命中 N 项 · [清空]` 提示条，直接就地长按/全选进批处理。

### 4.2 Slice 2：配置备份/恢复与「恢复默认设置」落点
- **方案 2A（在双栏左栏新增第 6 个分类「备份与重置」）**：`794×361dp` 矮屏横屏左栏已有 5 个分类，加第 6 项会挤压左栏纵向视口并触发滚动。已淘汰。
- **方案 2B（维持 `关于` 底部独立 `恢复默认设置` 按钮，仅在 `存储` 加导入/导出两行）**：横屏切到 `设置 → 存储` 时看不到 `恢复默认设置`，且如果在 `存储` 再放一个重置项会在竖屏产生上下两个重复重置入口。已淘汰。
- **方案 2C（用户拍板 ✅：在 `设置 → 存储` 新增「配置管理」三行分段组 = `导出配置备份` / `导入配置备份` / `恢复默认设置`，移除 `关于` 底部的旧重置按钮）**：
  - 横屏左栏维持 5 个分类不变；`存储` 右栏由「磁盘临时缓存（3 行）」与「配置与备份（3 行）」两组 `SegmentedGroup` 组成，层次清晰；
  - 全页保持唯一 `TAG_SETTINGS_RESET` 节点；点击弹出确认框，**默认仅重置应用设置（`PixFoldSettings()`）**（完全兼容既有语义与单测），并在弹窗内提供两个默认不勾选的可选复选框（`同时清空自定义命名模板` / `同时清空常用标签库`），满足「默认安全保留、按需彻底重置」。

### 4.3 Slice 3：边缘抽检与文档收口策略
- **方案 3A（仅人工口头核对并手改文档）**：缺少离线防回归锚点。已淘汰。
- **方案 3B（推荐采用 ✅：先补齐两项边缘场景的离线双主题预览 + NATIVE 几何/无障碍测试，获真机授权后完成实机勾表，最后一次性对齐 `HANDBOOK.md` / `decisions-archive.md` / `README.md` / `INDEX.md`）**：既给两处边缘布局钉上离线回归断言，又保证权威文档与最终代码零漂移。

---

## 5. Slice 1 详细设计：书架「放大镜」折叠检索与整理筛选（`d4/shelf-search-and-filter`）

### 5.1 用户已拍板项（Theirs）
1. **触发方式**：书架顶栏右侧（`活动` 与 `设置` 图标左侧）放 `48dp` 放大镜图标按钮（`🔍`），默认折叠，点击展开/收起筛选面板。
2. **标签多选逻辑**：**同时包含（AND）**——选中多个标签胶囊时，仅展示同时拥有全部已选标签的图集。
3. **筛选与多选联动**：开启筛选时，书架只显示命中项，进入多选点 `全选` **只全选当前筛选出的可见项**。
4. **按需懒探测**：日常进书架不扫 CBZ 内 `ComicInfo.xml`；仅在当前工作区首次点开 `🔍` 时后台按需探测未探测 CBZ。

### 5.2 领域模型与纯函数（`:domain` · `com.cyanix.pixfold.domain.bench.ShelfFilter.kt`）

```kotlin
enum class ShelfSourceStatusFilter {
    All,                // 全部
    FoldersOnly,        // 仅文件夹（sourceKind == Folder）
    CbzOnly,            // 仅 CBZ（sourceKind == Cbz）
    NeedsConfirmation,  // 有待确认项（缺 ComicInfo / 缺卷号 / 缺标题·系列·作者等 pendingIssues）
    Untagged,           // 无标签（volume?.tags.isNullOrEmpty()）
}

data class ShelfFilterState(
    val query: String = "",
    val statusFilter: ShelfSourceStatusFilter = ShelfSourceStatusFilter.All,
    val selectedGroupKey: String? = null,
    val requiredTags: Set<String> = emptySet(),
) {
    val isActive: Boolean
        get() = query.isNotBlank() ||
            statusFilter != ShelfSourceStatusFilter.All ||
            selectedGroupKey != null ||
            requiredTags.isNotEmpty()
}
```

**匹配规则（`filterShelfGroups` 纯函数）**：
1. **系列筛选（`selectedGroupKey`）**：
   - 仅当未过滤 `unfilteredGroups.count { !it.isLooseGroup } > 1` 时在 UI 展示系列胶囊行（`全部系列` + 各非散图系列组；若存在散图组且也有非散图系列组，亦允许筛选散图组或保持 `全部系列` + 各组 `group.key`——构建者统一取 `unfilteredGroups` 在 `nonLooseCount > 1` 时的全部 `group.key`，保证散图也能被单独筛出）。
   - 若工作区重扫后 `selectedGroupKey` 已不存在，`reconcileShelfFilter` 自动将其归位为 `null`。
2. **来源 / 整理状态单选（`statusFilter`）**：
   - `All`：不限；
   - `FoldersOnly`：`card.sourceKind == CollectionSourceKind.Folder`；
   - `CbzOnly`：`card.sourceKind == CollectionSourceKind.Cbz`（*构建者注*：未打包 `.zip` 属待转换归档 `CollectionSourceKind.Zip`，不混入成品 `仅 CBZ`）；
   - `NeedsConfirmation`：`card.status is ShelfStatusKind.MissingComicInfo || card.status is ShelfStatusKind.MissingVolumeNumber || card.status is ShelfStatusKind.PendingIssues || (volume != null && volume.pendingIssues.isNotEmpty())`（*关键修正*：`WorkspaceBenchState.shelfStatusOf` 对已打包 `.cbz` 优先返回 `ShelfStatusKind.PackedCbz`，故必须同时检查 `volume.pendingIssues.isNotEmpty()`，才能把探测后发现缺作者/缺卷号的 `.cbz` 一并筛出！）；
   - `Untagged`：`volume?.tags.isNullOrEmpty()`。
3. **关键词搜索（`query`）**：
   - `query.trim()` 为空时不过滤；非空时按 `Locale.ROOT` 大小写不敏感子串匹配以下任一字段：`card.title`、`collection?.name`、`collection?.dirPath`、`volume?.title`、`volume?.series`、`volume?.writer`、`volume?.cbzFileName`、以及 `volume?.tags` 中任意标签名。
4. **标签多选（`requiredTags`，AND 交集）**：
   - 候选标签列表 `availableShelfFilterTags(unfilteredGroups, volumeByCollectionId, tagLibraryState)`：汇总当前书架所有卷的 `volume.tags`（按出现频次降序、频次相同按自然序排列）并并入 `tagLibraryState.savedTags`（收藏优先）与 `recentTags`，按 `tag.trim().lowercase(Locale.ROOT)` 去重保留首个展示名。
   - 匹配判据：对 `requiredTags` 中的**每一个**标签键 `reqKey`，目标卷 `volume?.tags` 必须存在 `tag.trim().lowercase(Locale.ROOT) == reqKey`；缺任一即排除。
5. **分组投影**：
   - 对每个 `ShelfSeriesGroup` 过滤其 `cards`；过滤后 `cards.isEmpty()` 的组直接剔除；保留原组顺序与组内卡片顺序。

### 5.3 UI 交互、双栏布局与按需探测细节（`:app`）

```
┌─ BookplateTopBar ──────────────────────────────────────────┐
│ PixFold                                    [🔍] [🕘] [⚙️] │
└────────────────────────────────────────────────────────────┘
  ▼ 展开态（列表首项 QuietSection，竖屏单列 / 横屏双栏右栏顶部一致）：
┌────────────────────────────────────────────────────────────┐
│ [ 搜索目录名、标题、系列、作者、标签…                (×) ] │
│ 正在读取 CBZ 元数据（2 / 5）…         ← 仅后台首次探测时显 │
│ 状态：(● 全部) (仅文件夹) (仅 CBZ) (有待确认项) (无标签)   │
│ 系列：(● 全部) (系列 A) (系列 B) (散图) ← >1 个系列时才显  │
│ 标签（同时包含）：(✓ 单行本) (✓ 全彩) (同人) (汉化)        │
│ 命中 4 / 19 项                                [清空筛选]   │
└────────────────────────────────────────────────────────────┘
  ▼ 收起但有激活筛选态（单行摘要条，零多余占地）：
┌────────────────────────────────────────────────────────────┐
│ 筛选中：命中 4 / 19 项                     [展开] [清空]   │
└────────────────────────────────────────────────────────────┘
```

1. **顶栏入口（`TAG_BENCH_SEARCH = "bench-search"`）**：
   - 新增官方 Material Symbols Rounded 24dp 矢量图标 `ic_search.xml`。
   - 仅当 `workspaceState is WorkspaceState.Ready && readyCollections.isNotEmpty() && benchState.section == BenchSection.Shelf`（且未处于多选顶栏 `ShelfSelectionTopBar`）时显示在 `TAG_BENCH_ACTIVITY` 左侧。
   - 激活视觉：当 `isFilterExpanded || filterState.isActive` 时，图标使用 `MaterialTheme.colorScheme.primary`（并在 `filterState.isActive && !isFilterExpanded` 时加 `secondaryContainer` 圆形底衬），未激活时与 `活动`/`设置` 同为 `onSurfaceVariant`。
2. **横屏双栏落点**：
   - 展开的筛选面板与收起态单行摘要条均作为 `ShelfSectionContent` 内 `LazyColumn` 的置顶 `item(key = "shelf-filter")` 渲染（位于横屏右栏主内容区 `rightContent` 顶部，不塞进 `310–340dp` 窄左栏），避免矮横屏（`361dp` 高）左栏溢出。
3. **首次展开按需探测**：
   - 在 `WorkspaceBenchScreen` 复用已注入的 `onProbeVolumes`（底层即 `PixFoldApp.kt` 的 `probeAndReconcileVolumes`）与 `attemptedProbeIds`。
   - 当 `(isFilterExpanded || filterState.isActive)` 为真时，筛选出当前书架上所有 `vol.sourceCbzFileName != null && !vol.comicInfoProbed && id !in attemptedProbeIds` 的已打包 CBZ 卷（跳过普通图片目录，避免无意义的目录存在性查询），后台调用 `onProbeVolumes` 并经 `onBatchVolumesUpdated` 写回 `volumeLoader`。
   - 探测期间 `isProbingShelfCbz = true`，在筛选面板/摘要条内显示安静提示 `正在读取 CBZ 元数据…`（不弹模态框、不阻塞打字与点选胶囊）；探测完成后自动重算筛选结果，且已加入 `attemptedProbeIds` 的卷后续进 `批量设置` 不重复探测。
4. **胶囊视觉规格与无障碍**：
   - 全部筛选胶囊统一采用 `CircleShape`（与 `r14` 用户拍板的 `TagChipsEditor` 椭圆胶囊完全同构：选中态无边框 `secondaryContainer` / `onSecondaryContainer`，未选中态 `1.dp outlineVariant` 描边透明/浅底），最小触控高度 `48.dp`，置于自动换行 `FlowRow(horizontalArrangement = spacedBy(8.dp), verticalArrangement = spacedBy(8.dp))`。
   - 当候选标签超过 `12` 个且面板未点「展开全部标签」时，默认展示前 `12` 个高频/收藏标签 + 一枚 `全部 N 个标签` 展开胶囊，防止百级标签撑爆首屏（已选中的标签始终置顶保留可见）。
5. **多选与筛选无死角联动**：
   - `ShelfSectionContent` 接收过滤后的 `filteredShelfGroups`，`visibleShelfIds` 取自 `filteredShelfGroups`。
   - `全选`（`TAG_SHELF_SELECTION_ALL`）仅在 `visibleShelfIds` 上切换全选/清空；系列头「全选本系列」仅切换该系列当前过滤可见的 `group.cards`。
   - 每当 `filteredShelfGroups` 变化时，`LaunchedEffect` 调用 `reconcileShelfSelection(selectedShelfIds, filteredShelfGroups)` 自动剔除不再可见的 ID，确保底部 `批量设置` / `批量打包` / `更新元数据` 的作用集合与屏幕所见 100% 一致。
   - 筛选无命中空态（`unfilteredShelfGroups.isNotEmpty() && filteredShelfGroups.isEmpty()`）：展示 `没有匹配的图集` + `清空筛选条件` 按钮（`TAG_SHELF_FILTER_CLEAR_EMPTY`），区别于空书架的 `书架还没有已确认图集`。
   - **「继续上次」横条（`ContinueLastRow`）联动（Builder Call）**：当 `filterState.isActive` 为真时（与 `selectionActive` 一致），书架列表顶部与双栏左栏暂隐 `继续上次` 卡片，避免未命中当前筛选条件的最近图集混入结果视野造成计数误解。
6. **状态保持**：
   - `isFilterExpanded` 与 `ShelfFilterState` 使用 R8 安全 `Saver`（基本类型 `List<Any?>` / `ArrayList<String>`）随 `rememberSaveable(benchState.workspaceKey)` 保活，横竖屏旋转或从单本工作台返回书架时筛选态不丢失；切换工作区时自动重置。

---

## 6. Slice 2 详细设计：配置 / 模板 / 标签库 JSON 备份、恢复与恢复默认设置（`d4/json-backup-restore`）

### 6.1 用户已拍板项（Theirs）
1. **入口位置与构成**：挂在既有 **`设置 → 存储`**（`SettingsCategory.Storage`）内，不新增第 6 个左侧分类；包含 **`导出配置备份` / `导入配置备份` / `恢复默认设置`** 三项。
2. **备份范围与安全策略**：单文件 `pixfold-backup-YYYYMMDD.json`（走系统 SAF，零新增权限），含 `PixFoldSettings`、自定义 `NamingTemplate` 与 `TagLibraryState`（不含设备绑定的 SAF 目录授权与撤销历史）；导入前离线解析弹窗预览，支持 **`合并保留`（默认）** 与 **`完全覆盖`** 两档切换。

### 6.2 「恢复默认设置」统一收口设计（Builder Call，消除重复入口）

源码核对发现：`SettingsScreen.kt` 原本在 `aboutSection` 最底部有一个独立 `OutlinedButton`（`TAG_SETTINGS_RESET = "settings-reset"`），这导致两个问题：
1. 横屏双栏模式下切到 `设置 → 存储` 时根本看不到重置入口；
2. 若在 `存储` 新增重置行而保留 `关于` 底部按钮，竖屏滚动页会上下相隔五组出现两个「恢复默认设置」，且产生重复 `testTag`。

**统一收口方案**：
- 从 `aboutSection` 移除底部的独立 `OutlinedButton`，将 `TAG_SETTINGS_RESET` 迁入 `storageSection` 的第二组 `SegmentedGroup`（「配置与备份」3 行分段组）：
  1. `导出配置备份`（`TAG_SETTINGS_EXPORT_BACKUP = "settings-export-backup"`，副标题动态展示：`含应用设置、N 个自定义模板、M 个常用标签`）
  2. `导入配置备份`（`TAG_SETTINGS_IMPORT_BACKUP = "settings-import-backup"`，副标题：`从 JSON 备份文件恢复设置、命名模板与标签库`）
  3. `恢复默认设置`（`TAG_SETTINGS_RESET = "settings-reset"`，危险语义色调图标，副标题：`将应用设置恢复为初始状态，可选清空模板与标签库`）
- **重置确认弹窗（`TAG_SETTINGS_RESET_DIALOG` / `TAG_SETTINGS_RESET_CONFIRM`）**：
  - 正文写明影响边界：**「将把外观、语言、行为与缓存策略恢复为初始默认值。不会删除任何漫画文件、已授权工作区或活动记录。」**
  - 内置两项**默认不勾选**的独立复选行（各 `≥ 48dp`）：
    - `[ ] 同时清空自定义命名模板（当前 N 个）`（`TAG_SETTINGS_RESET_CLEAR_TEMPLATES`，`N == 0` 时置灰禁用）
    - `[ ] 同时清空常用标签库（当前 M 个）`（`TAG_SETTINGS_RESET_CLEAR_TAGS`，`M == 0` 且 `recentTags` 为空时置灰禁用）
  - 点确认（`TAG_SETTINGS_RESET_CONFIRM`）：始终执行 `onChange(PixFoldSettings())`（100% 兼容既有 `SettingsScreenTest` 断言）；仅当用户显式勾选对应复选框时，才调用 `onResetNamingTemplates()` / `onResetTagLibrary()` 清空自定义模板或常用标签库。

### 6.3 JSON 备份格式（`schemaVersion = 1`）与容错防线

**纯领域模型（`:domain` · `com.cyanix.pixfold.domain.settings.ConfigBackup.kt`）**：
```kotlin
const val CONFIG_BACKUP_SCHEMA_VERSION = 1

enum class BackupRestoreMode {
    MergeKeep,      // 默认：覆盖应用设置；自定义模板与常用标签按名称合并，收藏态取 OR
    OverwriteAll,   // 完全覆盖：覆盖应用设置；用备份替换全部自定义模板与常用标签库
}

data class PixFoldBackupBundle(
    val schemaVersion: Int = CONFIG_BACKUP_SCHEMA_VERSION,
    val exportedAtEpochMs: Long,
    val appVersionName: String = "",
    val settings: PixFoldSettings,
    val userTemplates: List<NamingTemplate>,
    val tagLibrary: TagLibraryState,
)

data class BackupPreviewSummary(
    val exportedAtEpochMs: Long,
    val appVersionName: String,
    val templateCount: Int,
    val savedTagCount: Int,
    val recentTagCount: Int,
)
```

**合并与覆盖算法（`applyBackupRestore` 纯函数）**：
- **`PixFoldSettings`**：两种模式下均应用备份中的 `settings`（非法枚举/负数列数/未知刷新率档位在解码层回退默认值，与 `SharedPrefsSettingsStore` 容错口径一致；`cleanCacheOnLaunch` 与 `diskCacheLimitMb` 同步生效）。
- **`NamingTemplate`（均强制经 `sanitizeTemplateScheme` 清空 `rootDirName` 并过滤 `isBuiltIn`）**：
  - `OverwriteAll`：直接使用备份中的有效自定义模板列表；
  - `MergeKeep`（默认）：按 `name.trim().lowercase(Locale.ROOT)` 对齐合并——本地无同名模板则追加（若 `id` 与本地已有其他模板冲突则重新生成唯一 `id`）；本地已有同名模板则保留本地条目或更新为备份中 `lastUsedAtEpochMs` 较新的规则，且 **`isFavorite = local.isFavorite || imported.isFavorite`**（任一侧收藏即保留收藏）。
- **`TagLibraryState`**：
  - `OverwriteAll`：直接使用备份规范化并裁剪到 `TAG_LIBRARY_MAX_SAVED`（200）/ `TAG_LIBRARY_MAX_RECENT`（12）后的 `TagLibraryState`；
  - `MergeKeep`（默认）：按 `name.trim().lowercase(Locale.ROOT)` 合并 `savedTags`——同名标签保留 `isFavorite = local.isFavorite || imported.isFavorite`、`createdAtEpochMs = minPositive(local, imported)`、`lastUsedAtEpochMs = max(local, imported)`，超 200 上限时按既有 `addSavedTags` 规则优先淘汰最久未用的非收藏项；`recentTags` 合并去重并剔除已入 `savedTags` 的项后截取前 12 项。

**Wire JSON 编解码与 SAF 安全防线（`:app` · `com.cyanix.pixfold.data.ConfigBackupCodec.kt`）**：
1. **文件大小硬护栏（防大文件 OOM）**：读取 `OpenDocument` 返回的 `Uri` 时，先查 `OpenableColumns.SIZE` 并在流读取侧设 **`MAX_BACKUP_BYTES = 2 * 1024 * 1024`（2 MiB）** 上限——若用户误选了 `4.73 GiB` 的 `.cbz` 或其他大文件，立即短路返回 `BackupDecodeResult.Failure(TooLarge)`，绝不读入内存。
2. **文件选择器 MIME 兼容**：
   - 导出：`ActivityResultContracts.CreateDocument("application/json")`，默认文件名 `pixfold-backup-YYYYMMDD.json`（按本地时区日期格式化）。
   - 导入：`ActivityResultContracts.OpenDocument()` 传入 `arrayOf("application/json", "application/octet-stream", "text/plain", "*/*")`——避免 ColorOS / MiXplorer / 聊天软件下载目录将 `.json` 标为 `octet-stream` 或 `text/plain` 导致文件在系统选择器中置灰不可选；真正的文件合法性由离线 JSON 解析器严格把关。
3. **版本与损坏 JSON 校验**：
   - `Json { ignoreUnknownKeys = true; prettyPrint = true; encodeDefaults = true }`；
   - 必须校验顶层含合法标识 `app = "com.cyanix.pixfold"`（或兼容可识别结构）且 `schemaVersion == 1`；若 `schemaVersion > 1` 报「备份文件来自更高版本，当前版本暂不支持」，若非 JSON / 缺关键根对象报「无法解析备份文件，请确认选择了有效的 PixFold JSON 备份」，弹出安静错误提示框（或 Snackbar），**绝不崩溃、绝不改动现有存储**。
4. **导入预览确认弹窗（`TAG_SETTINGS_IMPORT_PREVIEW_DIALOG`）**：
   - 离线解析成功后弹出 `PixFoldDialogShell` 预览框，展示：备份导出时间、`自定义命名模板 N 个`、`常用标签 M 个（含最近标签 K 个）`、双态切换组 **`合并保留（推荐）` | `完全覆盖`**，以及说明「不会影响漫画文件与已授权工作区」；点 `确认导入`（`TAG_SETTINGS_IMPORT_CONFIRM`）才一次性写盘并刷新 `PixFoldSessionViewModel` 内存状态与底部完成提示。
5. **ProGuard / R8 显式保护**：
   - `ConfigBackupCodec` 内所有 `@Serializable` DTO（`StoredBackupEnvelope`、`StoredBackupSettings`、`StoredBackupTemplate`、`StoredBackupComponent`、`StoredBackupTagLibrary`、`StoredBackupSavedTag`）全部按 `proguard-rules.pro` 既有三段式登记 keep 规则，并新增离线序列化往返与 `proguard-rules.pro` 覆盖性单测。

---

## 7. Slice 3 详细设计：边缘 UI 抽检与发版前文档收口（`d4/final-edge-and-docs`）

### 7.1 边缘 UI 核对项 1：未选工作区 `WorkspaceState.None` 与未授权最近工作区
对照 [`docs/notes/2026-12-25-d4-ui-redesign-device-checklist.md`](../../notes/2026-12-25-d4-ui-redesign-device-checklist.md) §① 第 2 项未勾分支：
- **离线验证与出图**：
  - 为 `WorkspaceBenchScreen(workspaceState = WorkspaceState.None, recentWorkspaces = [已授权项, 未授权项])` 补齐浅色 / OLED 纯黑 × 竖屏 `361dp` / 横屏 `794×361dp`（`widthIn(max = 560.dp)` 居中画布）实时预览 target 与 NATIVE 几何无障碍断言：
    1. 隐藏无效的「待整理 / 书架」切换条；
    2. 展示开放画布 Hero、唯一全宽 `选择文件夹` 主按钮（`≥ 48dp`）、底部分享导入提示；
    3. `最近工作区` 单层列表中 `granted = false` 条目高亮提示且点击触发重授权回调（不误调 `onStartScan`），所有可见可点节点 `≥ 48dp` 且 `1.3×` 字号零裁切。
- **真机核对（获当次授权后）**：在不破坏现有 `/sdcard/test` 文件的前提下（如备份应用工作区列表偏好或在测试后恢复原工作区选中态），实机截图取证 `None` 空态与重授权引导，完成后恢复原状态。

### 7.2 边缘 UI 核对项 2：`1.3×` 字号 + 中文 IME 下单本交付页 `ComicInfo.xml` 11sp 代码卡
对照 [`docs/notes/2026-12-25-d4-ui-redesign-device-checklist.md`](../../notes/2026-12-25-d4-ui-redesign-device-checklist.md) §② 第 4 项末尾待补点：
- **离线验证与出图**：
  - 在 `CollectionWorkbenchScreen` 单本 `交付` Tab（终点 = `打包成 CBZ`，含长日文标题、多枚 `<Tags>`、`<PageCount>` 与扩展字段）模拟 `fontScale = 1.3f` + 底部键盘避让压缩视口高度（如有效可视高 `360dp`），断言：
    1. 外层列表可正常滚动到底部 `ComicInfo.xml` 语法高亮代码卡，无嵌套同向滚动冲突崩溃；
    2. `11sp`（随 `1.3×` 放大为 `14.3sp`）代码卡文本自动折行或容器完整包裹，无文字横向裁切出界、无双层嵌套描边、无被底栏遮挡；
    3. 若离线几何探针发现极端窄屏 + `1.3×` 下代码卡行号或标签有裁切隐患，当场微调内边距/折行并先出图确认。
- **真机核对（获当次授权后）**：PJX110 设 `font_scale=1.3`、在信息页呼出 Gboard 中文 IME 并切/滚看 `交付` 页 `ComicInfo.xml` 高亮代码卡截图取证，收尾恢复 `font_scale=1.0`。

### 7.3 发版前权威文档收口清单（遵循 `AGENTS.md` §1 三处同步规则）
1. **`docs/product/HANDBOOK.md` §9.8（D5 增强功能）**：
   - 将已在 S4–S8、`r14` 及本次 Slice 1 / Slice 2 落地的条目逐一标为 `✅ 已完成` 并附上对应规格指针（多系列批处理、命名模板保存与复用、工作流 C 单卷+批量多卷更新并记入活动历史、操作历史与撤销、失败任务重试、扩展图片格式+魔数嗅探+`<Tags>`/`<PageCount>`/常用标签库、书架折叠检索与多维筛选、配置/模板/标签库 JSON 备份与恢复）；
   - 仅保留真正留待桌面端或后续版本的远期项（跨设备自动云同步、安卓发版后的 Windows/Linux 正式 CLI + MCP）。
2. **`docs/product/HANDBOOK.md` §11 → `docs/notes/decisions-archive.md`**：
   - 将 §11 第 1–8 条早在 D1–D5 与 `r14` 中全部裁决落地的历史问题（每组排序规则 vs 批次统一、拖拽顺序写序号、命名模板复用、`LangChoice` 三档 `Unset/Zh/Ja`、`r14` 用户裁决不做逐页 `<Pages>` 编辑仅透传、SAF 安全删除确认策略、会话保活+JSON 配置备份替代重型项目文件、工作区列表上限 8 切换+跨工作区守卫）逐条附上裁决日期与代码依据迁入 `docs/notes/decisions-archive.md`，使 `HANDBOOK.md` §11 忠实反映「MVP 发版前零悬而未决阻塞问题」。
3. **三处状态同步**：同步检查并更新 `HANDBOOK.md`、`README.md` 功能概览（补充书架检索筛选与 JSON 配置备份恢复）、`docs/INDEX.md` 第四层与历轮台账，以及真机验收总表 `docs/notes/2026-12-25-d4-ui-redesign-device-checklist.md` 的最终勾表状态。

---

## 8. 留给实施者的合理裁量空间（Left to the Builder）

- 新增矢量图标（`ic_search.xml`、`ic_upload.xml` / `ic_download.xml`）的具体 Material Symbols Rounded 官方 24dp path 选取（保持 24×24 viewport、`@android:color/white` tint 占位，与既有 `res/drawable/ic_*.xml` 完全一致）。
- `ShelfFilterState` 与 `ConfigBackupCodec` 内部私有辅助函数命名、R8 安全 `Saver` 的列表槽位排列细节。
- `live_preview.py` 新增预览 target 的具体命令别名（如 `r15_shelf_filter`、`r16_settings_backup`、`r17_edge_checks`），只要覆盖浅色 + 纯黑深色双主题及关键状态即可。
