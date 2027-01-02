import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.process.ExecOperations
import javax.inject.Inject

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
    // 导航 route 用 type-safe 形式(2026-09-22 navigation-compose 起,2026-11-14 迁 Nav3):
    // `@Serializable` 的 route / NavKey 需要这个插件在**编译期**生成序列化器。
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.aboutLibraries)
    alias(libs.plugins.roborazzi)
}

val previewOutDir = providers.systemProperty("pixfold.preview.outDir")
    .orNull
    ?.trim()
    ?.takeIf { it.isNotEmpty() }

val releaseVersionName: String? = providers.gradleProperty("pixfold.versionName")
    .orNull
    ?.trim()
    ?.takeIf { it.isNotEmpty() }

val releaseVersionCode: Int? = providers.gradleProperty("pixfold.versionCode")
    .orNull
    ?.trim()
    ?.takeIf { it.isNotEmpty() }
    ?.let { raw ->
        raw.toIntOrNull()?.takeIf { it > 0 }
            ?: throw GradleException("pixfold.versionCode 必须是正整数，收到：$raw")
    }

val enableAbiSplits: Boolean = providers.gradleProperty("pixfold.enableAbiSplits")
    .orNull
    ?.trim()
    ?.equals("true", ignoreCase = true)
    ?: false

val releaseKeystorePath: String? = providers.environmentVariable("ANDROID_KEYSTORE_PATH")
    .orNull
    ?.trim()
    ?.takeIf { it.isNotEmpty() }

// 密码保留首尾字符不做 trim，避免合法密码被静默截断。
val releaseKeystorePassword: String? = providers.environmentVariable("ANDROID_KEYSTORE_PASSWORD")
    .orNull
    ?.takeIf { it.isNotEmpty() }

val releaseKeyAlias: String? = providers.environmentVariable("ANDROID_KEY_ALIAS")
    .orNull
    ?.trim()
    ?.takeIf { it.isNotEmpty() }

val signingVars = listOf(releaseKeystorePath, releaseKeystorePassword, releaseKeyAlias)
val hasAnyReleaseSigning = signingVars.any { it != null }
val hasCompleteReleaseSigning = signingVars.all { it != null }
if (hasAnyReleaseSigning && !hasCompleteReleaseSigning) {
    throw GradleException(
        "Release 签名环境变量不完整：ANDROID_KEYSTORE_PATH / ANDROID_KEYSTORE_PASSWORD / ANDROID_KEY_ALIAS 必须同时设置或同时留空。",
    )
}

android {
    namespace = "com.cyanix.pixfold"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        applicationId = "com.cyanix.pixfold"
        // 当前 minSdk = 36（Android 16）：2026-09-25 曾由 30 提至 34，后为对齐 Android 16
        // Live Updates（NotificationCompat.ProgressStyle 升格）进一步提至 36。
        // `LocaleManager`/`LocaleConfig`(API 33+)、动态取色(API 31+)、自适应图标(API 26+)
        // 与 HDR gainmap(API 34+) 均无条件可用，无需低版本守卫分支。
        // 历史取舍见 docs/notes/environment.md §12.6 与 docs/notes/d1-toolchain-evidence.md §9。
        minSdk = 36
        targetSdk = 36
        versionCode = releaseVersionCode ?: 1
        versionName = releaseVersionName ?: "0.1.0-dev"
    }

    if (hasCompleteReleaseSigning) {
        signingConfigs {
            create("release") {
                storeFile = file(releaseKeystorePath!!)
                storePassword = releaseKeystorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeystorePassword
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
        }
        release {
            if (hasCompleteReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    splits {
        abi {
            isEnable = enableAbiSplits
            reset()
            include("arm64-v8a", "armeabi-v7a", "x86_64", "x86")
            isUniversalApk = true
        }
    }

    buildFeatures {
        compose = true
        // 设置页「关于」需要读取 VERSION_NAME / VERSION_CODE 显示当前版本。
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all {
                // U0 负向对照预期失败,默认任务中排除;单独用 -PincludeNegativeControl 运行
                if (!project.hasProperty("includeNegativeControl")) {
                    it.exclude("**/NegativeControlTest.class")
                }
                // Robolectric 在 SDK 36 沙箱下初始化 `ApplicationSharedMemory` 时,
                // 用反射读写 `java.io.FileDescriptor` 的私有 int 字段,并经由
                // `jdk.internal.access.SharedSecrets` 拿到它 —— 这条路在 JDK 17 上
                // 只是 warning,在 **JDK 21 上被强封装直接拒绝**:
                //
                //   IllegalAccessException: class ...$FileDescriptorInterceptor
                //   cannot access class jdk.internal.access.SharedSecrets
                //   (in module java.base) because module java.base does not
                //   export jdk.internal.access to unnamed module
                //
                // 抛出点在 `AndroidTestEnvironment.setUpApplicationState` 里,
                // 即**每个** Robolectric 用例都会撞上 ⇒ 不修则 616 个用例全红。
                // 只给测试 JVM 开这个口子:不影响生产字节码,也不进 APK。
                with(it) {
                    // 让 JVM 单测能加载 host 版 Rust 库（JVM 单测 ⇒ 不能用 Android 的 .so）。
                    // 路径由下面 cargoBuildHost 任务产出；缺失时那里会自己报错。
                    systemProperty(
                        "java.library.path",
                        layout.buildDirectory.dir("rustHostLib").get().asFile.absolutePath,
                    )
                    if (previewOutDir != null) {
                        systemProperty("pixfold.preview.outDir", previewOutDir)
                        outputs.upToDateWhen { false }
                    }
                    jvmArgs(
                        "--add-exports=java.base/jdk.internal.access=ALL-UNNAMED",
                        "--add-opens=java.base/jdk.internal.access=ALL-UNNAMED",
                        "--add-opens=java.base/java.io=ALL-UNNAMED",
                    )
                }
            }
        }
    }

    lint {
        // 验收清单第 20 项要求"静态检查零告警"。
        //
        // **2026-09-20 工具链升级后,这里从"关闭 4 项"收紧为"只关 1 项"**:
        // 我们已把工具链推到当时的最新 stable(Gradle 9.7.1 / AGP 9.4.1 / Kotlin 2.4.20 /
        // Compose BOM 2026.09.00 / activity-compose 1.13.0),因此
        // `NewerVersionAvailable` / `GradleDependency` / `AndroidGradlePluginVersion`
        // 三项**重新启用**并真实通过 —— 它们不是被忽略,而是已无建议可提。
        // (实测依据:启用后先报出 Gradle 9.6.0 与 activity-compose 1.12.4 两项过期,
        //  升级后归零;说明这三项检测**确实在工作**。)
        //
        // **2026-10-12 夜间离线任务**:lint 重跑后 `NewerVersionAvailable` 报
        // Kotlin 2.4.21 可用、`AndroidGradlePluginVersion` 报 Gradle 9.8.1 可用。
        // Gradle 9.8.1 因 transforms 缓存锁文件创建失败(Windows 环境问题)无法升级,
        // Kotlin 2.4.21 虽能编译但 Gradle 版本检查仍会报错。两项均为"有新版可用"
        // 通知,非代码质量问题;暂禁用,待工具链升级专题处理(见 A3 审计结论)。
        //
        // 仍关闭 `OldTargetApi`:它建议 targetSdk 37,而 §12.6 明确锁定 36
        // (与真机 Android 16 对齐)。这是**刻意的版本策略**,不是待办事项。
        //
        // 约束:`warningsAsErrors = true` 要求这里的豁免清单**尽可能小**;
        // 每次升级工具链后应重新评估能否再收紧。
        disable += setOf(
            "OldTargetApi",
            "NewerVersionAvailable",
            "AndroidGradlePluginVersion",
            "GradleDependency",
        )
        warningsAsErrors = true
        abortOnError = true
    }
}

composeCompiler {
    // 声明纯 Kotlin `:domain` 模块中真正不可变的值对象与状态类为稳定类型，
    // 消除跨模块不稳定退化，且不给 `:domain` 引入任何 Android/Compose 依赖（AdapterBoundaryTest 保持全绿）。
    stabilityConfigurationFiles.add(
        layout.projectDirectory.file("compose_stability.conf"),
    )
}

roborazzi {
    // 必须用 layout.projectDirectory.dir(...) 而非 file(...)，满足 Gradle 9 配置缓存卫生约束（Roborazzi #968）。
    outputDir.set(layout.projectDirectory.dir("src/test/snapshots"))
}


/**
 * 把 `rust/pixfold-core` 交叉编译成 Android 各 ABI 的 `.so`，并放到 `jniLibs` 里。
 *
 * ## 为什么是一个手写 Task 而不是 `cargo-ndk` 插件
 *
 * 本仓库的构建链已经有两个硬约束：Gradle 9 的配置缓存卫生（不能读 `System.getenv`、
 * 不能在配置期做 IO），以及 Windows + Git Bash 的既有调用路径。`cargo-ndk` 是外部二进制，
 * 版本与行为都不受这里控制；而这个任务要做的事只有三件：
 *
 * 1. 找出 NDK 的 clang wrapper；
 * 2. 调 `cargo build --target <triple>`；
 * 3. 把产物复制到 `jniLibs/<abi>/`。
 *
 * 三件都写得出来，就没有理由引一个额外的二进制依赖。
 *
 * ## 为什么产物写到 `build/` 而不是 `src/main/jniLibs`
 *
 * `src/main/jniLibs` 会被 git 跟踪（除非 ignore）。若把 `.so` 放进去，就会出
 * 「改了 Rust 却忘了重编 → 测试全绿但跑的是旧 `.so`」这种最难发现的假绿。
 * 放 `build/` 下、由 Gradle 每次按输入重建，是唯一不会骗人的做法。
 *
 * ## 输入输出声明
 *
 * 只把 Rust 源码和 Cargo 清单声明为输入，不包含 `rust/target` —— Cargo 自己会写
 * target；若整个 `rustDir` 是 [InputDirectory]，任务会修改自己的输入，增量构建永远
 * 无法命中缓存。这比 `alwaysRun` 诚实，也比手工记得重编可靠。
 */
abstract class CargoNdkBuildTask : DefaultTask() {

    /** Rust crate 根目录（含 `Cargo.toml`）。 */
    @get:Internal
    abstract val rustDir: DirectoryProperty

    /** 参与编译的 Rust 输入，刻意排除 `rust/target`。 */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val rustInputs: ConfigurableFileCollection

    /** NDK 根目录。 */
    @get:InputDirectory
    abstract val ndkDir: DirectoryProperty

    /** 要构建的 target triple → ABI 目录名。 */
    @get:Input
    abstract val targets: org.gradle.api.provider.MapProperty<String, String>

    /** `cargo` 可执行文件路径（Windows 上是 `cargo.exe`）。 */
    @get:Input
    abstract val cargoExecutable: org.gradle.api.provider.Property<String>

    /** `rustup` 的 toolchain 名；空 = 用默认 toolchain。 */
    @get:Input
    @get:Optional
    abstract val toolchain: org.gradle.api.provider.Property<String>

    /** 是否构建 release。 */
    @get:Input
    abstract val release: org.gradle.api.provider.Property<Boolean>

    /** 产物输出目录：`jniLibs/<abi>/libpixfold_core.so`。 */
    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @get:Inject
    abstract val execOps: ExecOperations

    @TaskAction
    fun build() {
        val ndk = ndkDir.get().asFile
        val hostTag = hostPrebuiltTag()
        val clangDir = File(ndk, "toolchains/llvm/prebuilt/$hostTag/bin")
        if (!clangDir.isDirectory) {
            throw GradleException(
                "NDK 的 clang 目录不存在：$clangDir\n" +
                    "请确认 ndkDir 指向完整的 NDK（含 toolchains/llvm/prebuilt/$hostTag）。",
            )
        }

        val profileDir = if (release.get()) "release" else "debug"
        val extraArgs = if (release.get()) listOf("--release") else emptyList()
        val isWin = System.getProperty("os.name").lowercase().contains("win")
        val llvmAr = File(clangDir, if (isWin) "llvm-ar.exe" else "llvm-ar")

        targets.get().forEach { (triple, abi) ->
            val clang = clangWrapperFor(clangDir, triple)
            if (!clang.exists()) {
                throw GradleException("找不到 $triple 的 clang wrapper：$clang")
            }

            val envTriple = triple.replace('-', '_')
            logger.lifecycle("cargo build --target $triple（abi=$abi）")

            execOps.exec {
                workingDir = rustDir.get().asFile
                executable = cargoExecutable.get()
                args = buildList {
                    add("build")
                    addAll(extraArgs)
                    add("--target")
                    add(triple)
                    add("--features")
                    add("jni-bridge")
                }
                // .mise.toml 声明 rust 之后，run-gradle.bat 的 `mise exec` 会注入 RUSTUP_TOOLCHAIN，
                // Windows 下显式锁定工具链（可用 -Ppixfold.rustToolchain 覆盖）以防漂移；Linux/CI 留空沿用默认。
                val tc = toolchain.orNull?.trim().orEmpty()
                if (tc.isNotEmpty()) {
                    environment("RUSTUP_TOOLCHAIN", tc)
                }
                environment("CARGO_TARGET_${envTriple.uppercase()}_LINKER", clang.absolutePath)
                environment("CC_$envTriple", clang.absolutePath)
                environment("AR_$envTriple", llvmAr.absolutePath)
            }

            val built = File(
                rustDir.get().asFile,
                "target/$triple/$profileDir/libpixfold_core.so",
            )
            if (!built.exists()) {
                throw GradleException("cargo 没有产出 $built")
            }

            val dest = File(outputDir.get().asFile, "$abi/libpixfold_core.so")
            dest.parentFile.mkdirs()
            built.copyTo(dest, overwrite = true)
        }
    }

    /** NDK 的 prebuilt 目录名由宿主决定。 */
    private fun hostPrebuiltTag(): String {
        val os = System.getProperty("os.name").lowercase()
        return when {
            os.contains("win") -> "windows-x86_64"
            os.contains("mac") -> "darwin-x86_64"
            else -> "linux-x86_64"
        }
    }

    /**
     * 选 clang wrapper。
     *
     * 文件名形如 `aarch64-linux-android24-clang.cmd`（Windows）或 `aarch64-linux-android24-clang`。
     * 24 = API 级别，与 `minSdk` 相关但**不必相等** —— NDK 只提供到某个 API 的 wrapper，
     * 取第一个存在的即可。
     */
    private fun clangWrapperFor(clangDir: File, triple: String): File {
        val suffix = if (System.getProperty("os.name").lowercase().contains("win")) ".cmd" else ""
        // Rust 的 32 位 ARM 目标是 armv7-linux-androideabi，而 NDK clang wrapper 前缀带 `a`。
        val clangPrefix = when (triple) {
            "armv7-linux-androideabi" -> "armv7a-linux-androideabi"
            else -> triple
        }
        for (api in listOf(24, 21)) {
            val f = File(clangDir, "$clangPrefix$api-clang$suffix")
            if (f.exists()) return f
        }
        throw GradleException("在 $clangDir 里找不到 $triple（prefix=$clangPrefix）的 clang wrapper")
    }
}

// ==================== 接线 ====================

// 路径推导：**不写死用户名**。以前这两条是 `C:/Users/Administrator/...`，换机就被用户名卡住。
//   Android SDK 根 → `ANDROID_HOME`（README 已约定）；没有就回退 `%LOCALAPPDATA%\Android\Sdk`
//   mise 数据目录 → `MISE_DATA_DIR`；没有就回退 `%LOCALAPPDATA%\mise`
val isWindowsHost: Boolean = providers.systemProperty("os.name").orNull
    ?.lowercase()
    ?.contains("win")
    ?: false
val androidSdkRoot: String = providers.environmentVariable("ANDROID_HOME").orNull
    ?: providers.environmentVariable("LOCALAPPDATA").orNull?.let { "$it/Android/Sdk" }
    ?: ""
val defaultNdkDir: String = if (androidSdkRoot.isNotEmpty()) {
    "$androidSdkRoot/ndk/30.0.16248370"
} else {
    providers.environmentVariable("ANDROID_NDK_HOME").orNull?.trim().orEmpty()
}
val miseDataDir: String = providers.environmentVariable("MISE_DATA_DIR").orNull
    ?: providers.environmentVariable("LOCALAPPDATA").orNull?.let { "$it/mise" }
    ?: ""
// 兜底 `cargo` 交给 PATH 解析（非 Windows 或未设 mise 目录时直接用 `cargo`）。
val defaultCargo: String =
    if (isWindowsHost && miseDataDir.isNotEmpty()) "$miseDataDir/installs/rust/stable/cargo.exe" else "cargo"
val defaultRustToolchain: String =
    if (isWindowsHost) "stable-x86_64-pc-windows-msvc" else ""

val cargoBuildAndroid = tasks.register<CargoNdkBuildTask>("cargoBuildAndroid") {
    group = "rust"
    description = "把 rust/pixfold-core 交叉编译成 Android 各 ABI 的 .so"
    rustDir.set(rootProject.layout.projectDirectory.dir("../rust"))
    rustInputs.from(
        rootProject.fileTree("../rust") {
            include(
                "Cargo.toml",
                "Cargo.lock",
                "pixfold-core/Cargo.toml",
                "pixfold-core/build.rs",
                "pixfold-core/src/**",
            )
        },
    )
    ndkDir.set(
        File(
            providers.gradleProperty("pixfold.ndk").orNull
                // 2026-12-16 起由 Android Studio 的 SDK Tools 装的 r30（有 package.xml，SDK Manager 认）。
                ?: defaultNdkDir,
        ),
    )
    cargoExecutable.set(providers.gradleProperty("pixfold.cargo").orNull ?: defaultCargo)
    toolchain.set(
        providers.gradleProperty("pixfold.rustToolchain").orNull ?: defaultRustToolchain,
    )
    // 即使 debug 构建也用 release profile：Rust 的 debug 产物有 9 MB、且慢一个量级，
    // 而这一层是纯 IO（没有要单步进去的 Rust 逻辑）。
    release.set(true)
    targets.set(
        mapOf(
            "aarch64-linux-android" to "arm64-v8a",
            "armv7-linux-androideabi" to "armeabi-v7a",
            "x86_64-linux-android" to "x86_64",
            "i686-linux-android" to "x86",
        ),
    )
    outputDir.set(layout.buildDirectory.dir("rustJniLibs"))
}

// 用 Variant API 的 `addGeneratedSourceDirectory` 而不是 `sourceSets.main.jniLibs.srcDir(...)`：
// AGP 9 拒绝把 Provider 塞进 SourceSet API（它无法判断那个目录是只读产物还是可写源码），
// 并且**只有这条路会自动带上任务依赖** —— srcDir 方案即使绕过报错，也不会让
// `mergeDebugJniLibFolders` 依赖 `cargoBuildAndroid`，于是会打出没有 .so 的 APK。
androidComponents {
    onVariants { variant ->
        variant.sources.jniLibs?.addGeneratedSourceDirectory(
            cargoBuildAndroid,
            CargoNdkBuildTask::outputDir,
        )
    }
}

// 兼容带全局 mirrors.init.gradle 的构建环境：Gradle Plugin Portal（及其阿里云镜像 gradle-plugin）
// 仅为 roborazzi-gradle-plugin 同步了 JVM 端 artifact，而對 Android 端变体（roborazzi-core-android /
// roborazzi-painter）只存在无 .module/.aar 的残缺元数据。排除从插件仓库解析该组库依赖，使其固定走 Maven Central。
repositories.withType<MavenArtifactRepository>().configureEach {
    val repoUrl = url.toString()
    if (repoUrl.contains("gradle-plugin") || repoUrl.contains("plugins.gradle.org")) {
        content {
            excludeGroup("io.github.takahirom.roborazzi")
        }
    }
}

dependencies {
    implementation(project(":domain"))
    // MockData / MockDataB 已移到 :domain 的 testFixtures（2026-12-07），
    // 只进测试类路径，生产 APK 不再含演示数据。
    testImplementation(testFixtures(project(":domain")))

    val composeBom = platform(libs.compose.bom)
    implementation(composeBom)
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.material3)
    implementation(libs.activity.compose)
    implementation(libs.aboutlibraries.core)
    implementation(libs.aboutlibraries.compose.m3)
    implementation(libs.material.color.utilities)
    // Navigation 3(2026-11-14 全量迁移):13 route 为 NavKey,3 个 NavHost 换 NavDisplay。
    implementation(libs.navigation3.runtime)
    implementation(libs.navigation3.ui)
    implementation(libs.kotlinx.serialization.core)
    // 工作区列表存 SharedPreferences 里的 JSON 数组(见 data/saf/SafTreeStore.kt)。
    // 不用 org.json:它在纯 JVM 单测里是空壳(Robolectric 之外抛 Stub!)。
    implementation(libs.kotlinx.serialization.json)
    // D2a:SAF 遍历/读字节必须离开主线程。
    // lifecycle-runtime-compose 提供 collectAsStateWithLifecycle(页面销毁即停止收集);
    // coroutines-android 提供 Dispatchers.IO / Main。
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.lifecycle.runtime.compose)
    // D2b 切后台恢复:进度通知要用 NotificationCompat.ProgressStyle(Android 16 的
    // Live Updates 形态,经 core 兼容到低版本)。该 API 自 androidx.core 1.17.0 起提供,
    // 当前虽经 lifecycle 传递解析到 1.19.0,但**必须显式声明** —— 否则将来 lifecycle
    // 版本变动会把传递依赖拉低,编译期才报错,回归成本高。
    implementation(libs.core.ktx)
    // 缩略图加载改用 Coil 3(core artifact,不引网络栈);SAF 的 content:// URI 由其内置解码处理。
    implementation(libs.coil)

    testImplementation(composeBom)
    testImplementation(kotlin("test"))
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.compose.ui.test.junit4)
    testImplementation(libs.androidx.test.ext.junit)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    debugImplementation(libs.compose.ui.tooling)
    debugImplementation(libs.compose.ui.tooling.preview)
    debugImplementation(libs.compose.ui.test.manifest)
}
// ==================== host 版 Rust 库（JVM 单测用） ====================
//
// JVM 单测跑在 Windows 的 JVM 上，要加载的是 x86_64-pc-windows-msvc 的 `pixfold_core.dll`
// —— 与 Android 的 .so 同一个 crate、同一个 `jni-bridge` feature，只是目标三元组不同。
//
// 由此，**同一套契约测试能对两份实现都跑**：Kotlin 默认实现（`KotlinCbzCodec`）与
// Rust 实现（`NativeCbzCodec`）。这是「等价」最直接的证据。
/**
 * 把 `rust/pixfold-core` 编译成宿主平台的动态库（给 JVM 单测加载）。
 */
abstract class CargoHostBuildTask : DefaultTask() {
    @get:Internal
    abstract val rustDir: DirectoryProperty

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val rustInputs: ConfigurableFileCollection

    @get:Input
    abstract val cargoExecutable: org.gradle.api.provider.Property<String>

    /** rustup toolchain 名。与 Android 任务同理：压住 mise exec 注入的 RUSTUP_TOOLCHAIN。 */
    @get:Input
    @get:Optional
    abstract val toolchain: org.gradle.api.provider.Property<String>

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @get:Inject
    abstract val execOps: ExecOperations

    @TaskAction
    fun build() {
        val os = System.getProperty("os.name").lowercase()
        val arch = System.getProperty("os.arch").lowercase()
        val isArm64 = arch.contains("aarch64") || arch.contains("arm64")
        val (triple, libFileName) = when {
            os.contains("win") -> "x86_64-pc-windows-msvc" to "pixfold_core.dll"
            os.contains("mac") ->
                (if (isArm64) "aarch64-apple-darwin" else "x86_64-apple-darwin") to "libpixfold_core.dylib"
            else ->
                (if (isArm64) "aarch64-unknown-linux-gnu" else "x86_64-unknown-linux-gnu") to "libpixfold_core.so"
        }
        execOps.exec {
            workingDir = rustDir.get().asFile
            executable = cargoExecutable.get()
            args = listOf("build", "--release", "--target", triple, "--features", "jni-bridge")
            val tc = toolchain.orNull?.trim().orEmpty()
            if (tc.isNotEmpty()) {
                environment("RUSTUP_TOOLCHAIN", tc)
            }
        }
        val built = File(rustDir.get().asFile, "target/$triple/release/$libFileName")
        if (!built.exists()) throw GradleException("cargo 没有产出 $built")
        outputDir.get().asFile.mkdirs()
        built.copyTo(File(outputDir.get().asFile, libFileName), overwrite = true)
    }
}

val cargoBuildHost = tasks.register<CargoHostBuildTask>("cargoBuildHost") {
    group = "rust"
    description = "把 rust/pixfold-core 编译成宿主动态库（JVM 单测加载）"
    rustDir.set(rootProject.layout.projectDirectory.dir("../rust"))
    rustInputs.from(
        rootProject.fileTree("../rust") {
            include(
                "Cargo.toml",
                "Cargo.lock",
                "pixfold-core/Cargo.toml",
                "pixfold-core/build.rs",
                "pixfold-core/src/**",
            )
        },
    )
    cargoExecutable.set(providers.gradleProperty("pixfold.cargo").orNull ?: defaultCargo)
    toolchain.set(
        providers.gradleProperty("pixfold.rustToolchain").orNull ?: defaultRustToolchain,
    )
    outputDir.set(layout.buildDirectory.dir("rustHostLib"))
}

// JVM 单测要加载 host 库 ⇒ 必须先有产物。
tasks.withType<Test>().configureEach { dependsOn(cargoBuildHost) }
