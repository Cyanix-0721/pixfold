package com.cyanix.pixfold.domain.settings

/**
 * 主题模式(用户可选的"三大方案")。
 *
 * [System] 跟随系统深浅色 —— Android 惯例,也是默认。
 */
enum class ThemeMode {
    System,
    Light,
    Dark,
}

/**
 * 色彩风格 —— 同一颗种子色可派生出气质不同的整套配色。
 *
 * 取值与 Material Color Utilities 的 `DynamicScheme` 变体一一对应
 * (TonalSpot / Vibrant / Expressive / …),由 `app` 层负责映射到具体算法类。
 *
 * **为什么把它放领域层**:它是"用户选了什么"的事实,与"用什么库算"无关;
 * 将来若更换算法库,这里的取值语义不变。
 */
enum class ColorStyle {
    TonalSpot,
    Vibrant,
    Expressive,
    Neutral,
    Monochrome,
    Fidelity,
    Content,
    Rainbow,
    FruitSalad,
    Cmf,
}

/**
 * 色彩标准 —— Material 3 色彩规范的世代。
 *
 * [V2021] 最初的 M3 规范（`SPEC_2021`）；[V2025] Expressive 规范（`SPEC_2025`）；
 * [V2026] 仅 [ColorStyle.Cmf] 变体支持的规范（`SPEC_2026`）。
 * 对应 Material Color Utilities 的 `ColorSpec.SpecVersion`。
 */
enum class ColorSpecVersion {
    V2021,
    V2025,
    V2026,
}

/**
 * 强调色来源。
 *
 * [System] 的语义是**跟随系统取色**(即 Monet / Material You):
 * 从系统壁纸派生种子色。其余取值是固定的预设种子色。
 *
 * > **设计说明**:没有单独的"Monet 开关"字段 ——
 * > "开 Monet"与"强调色=跟随系统"是**同一件事**,
 * > 用两个字段表达会产生默认值自相矛盾、以及"开着 Monet 又选了蓝色"这类非法组合。
 * > 故 [PixFoldSettings.monetEnabled] 由本字段**派生**,单一事实来源。
 */
enum class AccentChoice {
    System,
    Default,
    Blue,
    Green,
    Purple,
    Orange,
    Pink,
}

/**
 * 应用语言。
 *
 * [System] 跟随系统语言设置。
 */
enum class AppLanguage {
    System,
    Chinese,
    English,
}

/**
 * 磁盘临时缓存大小上限预设档位（MB，`null` 表示不限制）。
 */
object DiskCacheLimitPresets {
    val optionsMb: List<Int?> = listOf(null, 256, 512, 1024, 2048, 5120)
}

/**
 * 应用设置(纯数据,可持久化)。
 *
 * **本类不含任何面向用户的文案** —— 枚举取值 → 显示文案的映射在 `app` 层
 * 通过字符串资源完成,以支持中英双语(见设置规格 §9)。
 *
 * 默认值意图见各字段注释;整体原则是"**默认值让首次运行的行为可预期**"。
 */
data class PixFoldSettings(
    val themeMode: ThemeMode = ThemeMode.System,
    /**
     * 强调色来源。
     *
     * 默认 [AccentChoice.System] = 跟随系统取色,与升级前的行为一致
     * (旧的 `PixFoldTheme(dynamicColor = true)`)—— **首次运行外观不变**。
     */
    val accent: AccentChoice = AccentChoice.System,
    val colorStyle: ColorStyle = ColorStyle.TonalSpot,
    val colorSpec: ColorSpecVersion = ColorSpecVersion.V2021,
    /** 深色模式下是否使用纯黑(`#000000`)背景。默认关。 */
    val pureBlack: Boolean = false,
    /**
     * 预测性返回动画。
     *
     * 开启时,返回手势进行中会**跟随手势进度**做缩放/淡出预览(Android 13+);
     * 关闭时退化为普通返回(立刻切走,无手势跟随动画)。
     *
     * 默认开 —— 这是系统本来的行为,关掉只是"去掉动画",不应作为默认。
     *
     * > **实现说明**:`android:enableOnBackInvokedCallback` 是 manifest 静态属性、
     * > 无法运行时改;但 androidx 的 `PredictiveBackHandler` 让应用能**消费手势进度**,
     * > 于是"是否做手势跟随动画"是可以运行时切换的。本开关控制的就是后者。
     */
    val predictiveBackAnimation: Boolean = true,
    /**
     * 网格视图的**竖屏**默认列数(用户 2026-09-26 裁决;第二轮补充「跟随自适应」)。
     *
     * `null` = **跟随自适应** —— 由屏幕可用宽与最小卡宽实时算出(见
     * `com.cyanix.pixfold.ui.components.adaptiveColumnCount`);非 null = 用户固定选的列数。
     *
     * **为什么默认 null 而不是写死一个数**:默认列数必须随设备分辨率走,
     * 而本类在纯 JVM 模块里、编译期不知道屏幕宽度。`null` 是"还没选过"的忠实表示,
     * 于是"恢复默认"也自然回到跟随自适应。
     *
     * 竖屏与横屏**分开两个字段**:同一台设备在两个方向上的合适列数差很远
     * (PJX110 竖屏 361dp 算出 4 列,横屏 794dp 算出 9 列),共用一个值必然有一边难看。
     */
    val portraitDefaultColumns: Int? = null,
    /** 网格视图的**横屏**默认列数。语义同 [portraitDefaultColumns]。 */
    val landscapeDefaultColumns: Int? = null,
    val language: AppLanguage = AppLanguage.System,
    /**
     * 期望屏幕刷新率（Hz）。
     *
     * `null` = **跟随系统**（由系统/厂商默认策略调度）；正整数 = 请求对应刷新率档位
     * （由 `app` 层按当前分辨率匹配 `Display.supportedModes` 并写入窗口属性）。
     * 与 [portraitDefaultColumns] 同理，纯领域层不写死具体机型档位，`null` 忠实表示「未固定」。
     */
    val preferredRefreshRateHz: Int? = null,
    /**
     * 打开软件时是否自动清理残留磁盘临时缓存（`shared_imports/` 与非运行期残留 `repack_stage/`）。
     *
     * 默认 `true`：重启进程后旧分享副本已无恢复入口，默认清理可避免长期白占空间。
     */
    val cleanCacheOnLaunch: Boolean = true,
    /**
     * 磁盘临时缓存大小上限（MB）。`null` = 不限制（默认）。
     */
    val diskCacheLimitMb: Int? = null,
    /**
     * 是否忽略各方向屏幕挖孔留白（仍保留系统状态栏、导航条与软键盘安全区）。
     *
     * 默认 `false`（遵循系统安全区避让挖孔）；开启后横屏等场景可释放挖孔侧边空间。
     */
    val ignoreDisplayCutout: Boolean = false,
) {
    /**
     * 是否使用系统动态取色(Monet)。
     *
     * **由 [accent] 派生,不单独存储** —— 见 [AccentChoice] 的设计说明。
     */
    val monetEnabled: Boolean get() = accent == AccentChoice.System

    /** 选择强调色。选 [AccentChoice.System] 即等于开启 Monet。 */
    fun withAccent(next: AccentChoice): PixFoldSettings = copy(accent = next)

    /**
     * Monet 开关。
     *
     * 开启 -> 强调色回到 [AccentChoice.System];
     * 关闭 -> 回到 [AccentChoice.Default] 预设(而不是保留 System 造成"关了却仍跟随系统")。
     */
    fun withMonet(enabled: Boolean): PixFoldSettings = copy(
        accent = if (enabled) AccentChoice.System else AccentChoice.Default,
    )
}
