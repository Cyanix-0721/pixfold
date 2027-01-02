package com.cyanix.pixfold.domain.library

import com.cyanix.pixfold.domain.comic.BatchApplyResult
import com.cyanix.pixfold.domain.comic.batchApply
import com.cyanix.pixfold.domain.comic.replaceVolume
import com.cyanix.pixfold.domain.comic.setIncluded
import com.cyanix.pixfold.domain.model.ComicVolume
import com.cyanix.pixfold.domain.model.MetaField
import com.cyanix.pixfold.domain.model.MetaValue
import com.cyanix.pixfold.domain.comic.VolumeGroup
import com.cyanix.pixfold.domain.comic.groupVolumes

/**
 * 工作流 B(漫画库 → CBZ)的批次状态(规格 §4.5 / §10.1)。
 *
 * 与工作流 A 同样的风格:**不可变 data class + 纯函数**,UI 只调用这些入口。
 * 领域层不含任何 Compose 类型。
 *
 * `activeVolumeId` 放在领域状态里(而非某个 Composable 的 `remember`):
 * 步骤 1(漫画库)→ 步骤 2(元数据)→ 步骤 3(预览)必须共享"当前卷",
 * 否则用户在第 1 步选中的卷会在切步骤时丢失(归档原型的 controller 语义)。
 */
data class LibraryState(
    val rootPath: String,
    val volumes: List<ComicVolume>,
    val activeVolumeId: String,
) {
    /**
     * 当前卷;**空工作区时为 null**。
     *
     * 真实 SAF 扫描可能一卷都不产生(目录里没有图片,或图片全散在根目录 ——
     * 按「每个直接含图片的目录 = 一个集合」的规则,根目录本身不构成卷)。
     * 这是**合法状态**,不是异常,故这里给可空版本。
     */
    val activeVolumeOrNull: ComicVolume?
        get() = volumes.firstOrNull { it.id == activeVolumeId } ?: volumes.firstOrNull()

    /**
     * 当前卷;id 失效时退回第一卷。
     *
     * ⚠️ **空列表会抛异常**(`volumes.first()` 的语义)。界面在读取本属性**之前**
     * 必须先用 [hasVolumes] 判定并渲染空态;空态三处落点见 `MetadataPage`、
     * `PackPreviewPage`、`LibraryPage`。领域层保留非空版本是因为绝大多数调用点
     * (批量设置、计划生成、预览)都以「至少有一卷」为前提,让它们逐个判空只是噪声。
     *
     * 异常消息刻意写成 `NoSuchElementException: List is empty.` 之外的形态 ——
     * 崩溃日志里能一眼看出「读的是 activeVolume,且卷列表是空的」。
     */
    val activeVolume: ComicVolume
        get() = activeVolumeOrNull
            ?: throw NoSuchElementException("当前工作区没有任何漫画卷,不能读取 activeVolume")

    /** 是否有卷可处理(空工作区的显式判据)。 */
    val hasVolumes: Boolean get() = volumes.isNotEmpty()

    val includedCount: Int get() = volumes.count { it.included }

    val volumeCount: Int get() = volumes.size

    /** 待确认卷数(语言未确认 / 卷号缺失);卷列表按系列聚合展示用。 */
    val pendingCount: Int get() = volumes.count { it.needsConfirmation }

    /**
     * 按系列分组(顺序 = 首次出现顺序,不用排序打乱用户的目录顺序)。
     *
     * **单本各自成组,不与别的单本合并。** 2026-10-21 真机缺陷:这里原先走
     * `groupVolumesBySeries`(键 = `seriesKey`),把所有单本的**空 seriesKey** 并成
     * 一个「(未命名系列)」组 ⇒ 3 个互不相干的单本被显示成同一个系列的 3 卷,
     * 摘要也报错(该显示 2 个系列,实显 3 个)。
     *
     * 分组规则现在**只有一份**:`domain/comic/VolumeGroups.kt` 的 [groupVolumes] ——
     * 与元数据页卷芯片、集合芯片同一套。两套并存时书架页与芯片行的分组会不一致,
     * 而这种漂移只表现为「有时分对了、有时混在一起」。
     *
     * 声明在类体内的只读懒加载属性不参与 `data class` 的 `equals`/`hashCode`/`copy`，
     * 且 `LazyThreadSafetyMode.PUBLICATION` 线程安全，避免同一次重组中 `seriesCount` /
     * `singleCount` / 列表渲染重复执行 `groupVolumes(volumes)`。
     */
    val seriesGroups: List<VolumeGroup> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        groupVolumes(volumes)
    }

    /** 真正的系列数(单本不计入)—— 摘要里「识别到 N 个系列」用的是它。 */
    val seriesCount: Int get() = seriesGroups.count { it.isSeries }

    /** 不属于任何系列的单本数。 */
    val singleCount: Int get() = seriesGroups.count { !it.isSeries }
}

fun libraryStateOf(
    rootPath: String,
    volumes: List<ComicVolume>,
): LibraryState = LibraryState(
    rootPath = rootPath,
    volumes = volumes,
    activeVolumeId = volumes.firstOrNull()?.id.orEmpty(),
)

/** 切换当前卷(选中项只在库内有效;无效 id 原样返回)。 */
fun selectVolume(state: LibraryState, volumeId: String): LibraryState =
    if (state.volumes.none { it.id == volumeId }) state else state.copy(activeVolumeId = volumeId)

/** 勾选/取消勾选某卷是否参与打包。 */
fun setVolumeIncluded(state: LibraryState, volumeId: String, included: Boolean): LibraryState {
    val volume = state.volumes.firstOrNull { it.id == volumeId } ?: return state
    return state.copy(volumes = replaceVolume(state.volumes, setIncluded(volume, included)))
}

/** 全选 / 全不选：全部卷的 `included` 一起设（2026-12-16 用户要求）。 */
fun setAllIncluded(state: LibraryState, included: Boolean): LibraryState =
    state.copy(volumes = state.volumes.map { setIncluded(it, included) })

/** 一个 1 级条目（系列，或一个单本）整组勾选/取消。 */
fun setGroupIncluded(state: LibraryState, group: VolumeGroup, included: Boolean): LibraryState {
    val ids = group.volumes.map { it.id }.toSet()
    return state.copy(volumes = state.volumes.map { if (it.id in ids) setIncluded(it, included) else it })
}

/** 用编辑后的卷替换库中的对应项(元数据编辑器的唯一写回入口)。 */
fun updateVolume(state: LibraryState, volume: ComicVolume): LibraryState =
    state.copy(volumes = replaceVolume(state.volumes, volume))

/**
 * 批量设置(验收第 13 项:批量设置**不覆盖**逐项例外)。
 *
 * 返回新的库状态 + **实际生效/被跳过卷数**(UI 据此提示 `已设置到 N 卷`,而非笼统"已应用")。
 */
fun batchApplyToLibrary(
    state: LibraryState,
    field: MetaField,
    value: MetaValue,
    force: Boolean = false,
): Pair<LibraryState, BatchApplyResult> {
    val result = batchApply(state.volumes, field, value, force)
    return state.copy(volumes = result.volumes) to result
}
