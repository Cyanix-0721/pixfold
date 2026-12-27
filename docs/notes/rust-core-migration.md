# Rust 核心迁移（IO + zip）实施笔记

> **性质**：实施笔记（非产品权威）。写于 2026-12-16。
> 上游：[`docs/notes/2026-12-15-handoff-rust-core-and-ui-redesign.md`](2026-12-15-handoff-rust-core-and-ui-redesign.md) §三（已勘明的范围）。
> 决策：HANDBOOK §8.1「2026-12-15 补充裁决（Rust 只做 IO + zip）」。

## 1. 做了什么

把 `domain/pack` 的 **zip 读写** 与 **那一处 `java.io.File`** 迁到了 Rust；
纯逻辑（排序 / 命名 / ComicInfo / 计划 / 报告）**一行动没动**。

| 文件 | 之前 | 之后 |
|---|---|---|
| `domain/pack/CbzWriter.kt` | Java `ZipOutputStream` 实现（257 行） | 保留为 **参考实现**，由 `CbzCodec` 端口注入切换 |
| `domain/pack/CbzMetaRewriter.kt` | Java `ZipInputStream` + `java.io.File` | 同上；`java.io.File` 已删，改 `SpillStore` 端口 |
| `domain/pack/CbzMetaUpdate.kt` | `CbzMetaUpdater` 接口 | 未改（纯逻辑） |
| `rust/pixfold-core/**` | 无 | **新增**：ZIP 写入 / 转写 / CRC32 / spill 端口 / JNI 桥 |

### 边界（谁管什么）

```
Kotlin (domain)                       Rust (pixfold-core)
   CbzWritePlan / renumberPages         zip 结构·字节布局
   ComicInfo.build                      STORED 写入 / 转写
   writeCbz 的探测与全有或全无            CRC32 / DOS 时间 / 中央目录 / EOCD
   CbzCodec 端口 ←─────────────────────  pixfold_core::write_cbz / rewrite_cbz
        │
        ├─ KotlinCbzCodec（默认，JVM 单测）
        └─ NativeCbzCodec（app 注入）── JNI ──► Rust
```

- 领域契约（ComicInfo 恒第 0 条、全 STORED、全有或全无、页序不变）**仍在 Kotlin 判定**。
- Rust 只回「给定条目、给定顺序、给定时间戳，写出去」。
- 新增端口 `CbzCodec`（`domain/pack/CbzCodec.kt`）：`CbzCodecRegistry.codec` 默认 `KotlinCbzCodec`，
  app 的 `PixFoldApplication.onCreate` 调 `NativeCbzCodec.installIfAvailable()` 换 Rust。
- 新增端口 `SpillStore` / `SpillSlot`：替掉 `CbzMetaRewriter` 的 `java.io.File spillDir`。
  生产实现 `app/.../nativebridge/FileSpillStore.kt`（`cacheDir`），测试实现 `TempFileSpillStore.kt`。

## 2. 证据（为什么说「等价」）

| 证据 | 结果 |
|---|---|
| **跨语言 golden**（`rust/pixfold-core/tests/golden.rs`，6 组由 JDK 17 `ZipOutputStream` 生成的字节向量） | Rust 输出与 JDK **逐字节一致** |
| **契约测试**（`app/src/test/.../CbzCodecContractTest.kt`，10 条） | `KotlinCbzCodec` 与 `NativeCbzCodec` 输出**逐字节一致**、异常类型一致、进度一致 |
| **Rust 自带测试**（`tests/writer.rs` 12 条 + `tests/rewrite.rs` 14 条 + 2 条 zip 单测 = 30 条） | 全绿（逐条对应 Kotlin `CbzWriterTest` / `CbzStreamingTest` / `CbzMetaRewriterTest` 的断言） |
| **既有 Kotlin 测试原样通过** | 四道闸门：app **1203** + domain **995** = 2198 条，0 失败；`gate-last.rc = 0` |
| **变异** | flags 位错一个 bit、`version made by` 改 20、DOS 时间忽略时区 → golden 立刻红 |
| **JNI 全链路** | JVM 调 Rust 写 CBZ，产物与 JDK `ZipOutputStream` 逐字节相同（`BYTE-IDENTICAL = true`） |

### 三条最容易被写错、且被实测钉死的字节布局

1. **通用标志位 = `0x0800`**（只有 bit 11 UTF-8）——**不是** `0x0808`。
   JDK 对「已知 size/crc 的 STORED」不写数据描述符（bit 3 不置）。
2. **`version needed` = `version made by` = 10**（不是 20）。
3. **DOS 时间按本地时区换算** —— ZIP 的时间字段没有时区。Rust 侧收 `EntryTime { millis, utc_offset_seconds }`，
   偏移由 Kotlin 的 `TimeZone.getDefault().getOffset(t)/1000` 传（`utcOffsetSecondsAt`）。
   传 0 会让产物与 Kotlin 版差 8 小时（东八区），对拍立刻红。
   本地年份落在 1980–2099 之外时，JDK 还会写 EXTT（<1980）或 NTFS（≥2100）扩展时间字段，Rust 同样复刻。

## 3. 工具链（从零搭，交接文档说的那个坑）

| 项 | 值 |
|---|---|
| Rust | mise `rust@stable`（1.100.1，**已写进 `.mise.toml`**: `rust = "stable"`）+ 追加 toolchain `stable-x86_64-pc-windows-gnu` |
| host 链接器 | scoop `mingw-winlibs-ucrt` 16.2.0（**本机没有 MSVC**） |
| Android target | `aarch64-linux-android`、`x86_64-linux-android` |
| NDK | `C:/Users/Administrator/AppData/Local/Android/Sdk/ndk/30.0.16248370`（r30，2026-12-16 由 Android Studio → SDK Tools 装的） |
| 构建入口 | Gradle 任务 `cargoBuildAndroid` / `cargoBuildHost`（`android/app/build.gradle.kts` 末尾） |
| 产物 | `app/build/rustJniLibs/<abi>/libpixfold_core.so`（经 Variant API `addGeneratedSourceDirectory` 进 jniLibs） |
| JVM 单测 | `app/build/rustHostLib/pixfold_core.dll`（java.library.path 由 `testOptions.unitTests.all` 设） |

> **2026-12-25 追记**：本机已安装 Visual Studio Build Tools 2026（VCTools）并切回 `stable-x86_64-pc-windows-msvc` host（原 GNU 工具链已卸载）；`android/app/build.gradle.kts` 默认工具链与 host 三元组已同步迁至 `windows-msvc`，详见 [`environment.md`](environment.md) §12.9。

### 踩过的坑（按发生顺序，都有实测）

1. **mise 的 rustup 默认 msvc host 要 VS 的 `link.exe`** —— 本机只有 VS Installer 没有 C++ 工具。
   换 `stable-x86_64-pc-windows-gnu` + scoop mingw；`RUSTUP_HOME` 其实是 `~/.rustup`（mise 会注入
   `RUSTUP_TOOLCHAIN`，要 `rustup run <toolchain>` 绕）。
2. **proc-macro 构建脚本强制走 host 链接器** —— 只设 `--target` 不够，要换 host toolchain 本身。
3. `sdkmanager --install ndk;<ver>` 的 `;` 被 .bat 吃掉；新 `android sdk install ndk@<ver>` 报 `No url`。
   → 先直接下 `android-ndk-r28c-windows.zip` 解压到 `Sdk/ndk/28.2.13676358` 凑合（`aria2c` 还因 `Downloads` 目录不存在空转）。**该目录没有 `package.xml` ⇒ AS 的 SDK Manager 显示 Not Installed**；12-16 改由用户在 Android Studio → SDK Tools 里装 **r30**，路径改默认值到 `ndk/30.0.16248370`，手压的 r28c + `android/build/ndk-dl` 已删。
4. **`jni` crate 0.22 的 API 是 `EnvUnowned` + `with_env` 闭包**，与「在 `Read`/`Write` 实现里反复取 env」
   的需求不匹配 → 锁 `0.21`。
5. **`GlobalRef` 被 Drop 后裸指针悬空** —— 症状是 `NoSuchMethodError: [B.read([B)I`（不崩溃、只是「方法找不到」，
   极易误判成签名写错）。修法：`JavaReader` 直接持有 `GlobalRef`。
6. **`JavaReader` 复用的 byte[] 长度不能看第一次** —— `read` 的 `buf.len()` 会变（4 / 30 / 64KiB），
   数组按第一次建大、后读小 buf 会越界 panic。加 `buffer_len` 跟踪。
7. **`CancelledSignal` 必须有无参构造之外的 `(String)` 构造** —— JNI `ThrowNew` 只认 `(String)`。
8. **`System.loadLibrary` 的 classloader 限制** —— Robolectric 沙箱先加载后，普通 JUnit 的 classloader 再加载
   会报「already loaded in another classloader」。契约测试因此也要 `@RunWith(RobolectricTestRunner)` + `@Config(sdk=[36])`。
9. **`apply(from=...)` 的脚本拿不到 AGP 的 `android {}` 访问器**、跨脚本也引用不到脚本里定义的 task 类；
   → Rust 构建全部放进 `app/build.gradle.kts`。
10. **AGP 9 不接受 Provider 进 `sourceSets.main.jniLibs.srcDir(...)`** → 用 `androidComponents.onVariants { variant.sources.jniLibs?.addGeneratedSourceDirectory(...) }`（这条路才会自动带 task 依赖）。
11. **`.mise.toml` 加上 `rust = "stable"` 之后，`run-gradle.bat` 的 `mise exec` 会注入 `RUSTUP_TOOLCHAIN`**（指向 mise 装的 msvc host）⇒ cargo 改走 msvc 工具链 + scoop 的 `link.exe` ⇒ 链接失败。修法：Gradle 的两个 cargo 任务里显式 `environment("RUSTUP_TOOLCHAIN", toolchain.get())` 压回去。
12. **Rust 最初没做 inflate**（转写 DEFLATED 条目要解压）→ 契约测试抓出来（243 vs 336 字节）→ 加 `flate2`（rust_backend）+ `BufRead for BufReader` + `skip_data_descriptor`。

## 4. 依赖（破例记录）

HANDBOOK §8.1「零三方依赖」是刻意约定；Rust 化是明确破例。破例的理由与最小化：

- **Rust crate 依赖只有 2 个**：`jni`（0.21，JNI 绑定；手写 JNI 函数表错一个槽位就随机崩溃）、
  `flate2`（1.x，`rust_backend` 纯 Rust；DEFLATE 解压）。其余（CRC32、ZIP 结构、DOS 时间）全手写，零依赖。
- **Kotlin 侧没有新增依赖**：JNI 调用是 `external fun`；`domain` 仍然零 Android 依赖（`AdapterBoundaryTest` 5/5 绿）。
- 断网也能编：`Cargo.toml` 无 git 依赖。

## 5. 怎么跑

```
# 四道闸门（含 Rust 交叉编译 + host 编译）
bash android/gate.sh

# 只跑 Rust 的测试（不需要 Android 工具链；2026-12-25 追记：当前宿主已切 MSVC）
cd rust && cargo test --target x86_64-pc-windows-msvc

# 改 Rust 之后：只需 bash android/gate.sh（cargoBuildAndroid / cargoBuildHost 只把源码与 Cargo 清单声明为输入并排除 target，会自己重跑）
```

## 6. 本轮**没做**的（诚实登记）

- ~~**真机核对**：未做~~ → **已做（2026-12-16）见 §9**。
- **桌面 CLI 复用**：本轮只在 `rust/pixfold-core/examples/desktop_cli.rs` 留了一个可编译入口
  （`cargo run --example desktop_cli -- <cbz> <xml> <out>`），未做正式 CLI。
- **Zip64**：已实现写入侧（条目大小 ≥ 4 GiB → local/central 的 Zip64 扩展字段；条目数 ≥ 65535 或
  cd size/offset ≥ 4 GiB → Zip64 EOCD + locator；恰好 65535 条也按 JDK 写 Zip64 EOCD）。65536 条目的用例已被 JDK `ZipFile` 读回
  （`entries=65537`）。**「单条目 ≥ 4 GiB」那条分支没跑过真数据**（造 4 GiB 太贵）——只有代码推演。
  （2026-12-16 用户裁决：现实不存在单个图片 4GB 以上、打包后 >4GB 都很少 ⇒ 该分支**不再验**，记作已知空白。）
- **`setUseZip64` 的接线**：Kotlin 侧本来也没接（`Zip64Assessment` 有判定、无接线），本轮未改变。
- **UI 重构**：另一件事（交接文档 §四），本轮没动。

## 7. 待办 / 风险

1. **单条目 ≥ 4 GiB 的 Zip64 分支没跑过真数据** —— 条目数那条已用 65536 条 JDK 读回验证；
   大小那条只有代码推演（要造 4 GiB 的真数据太贵）。4.73 GiB 历史包靠的正是这条，**真机须验**。
2. 真机：授权后装 APK，跑一次正常打包（小包）确认 `PixFoldNative.isAvailable == true`、
   产物能被阅读器打开；再跑一次大包确认 Zip64 的缺口。
3. `CbzCodecRegistry` 是全局可变点（`@Volatile var`）—— app 启动装一次、测试 `resetToDefault()`。
## 8. 真机补记（2026-12-16）：rewrite 两个只在真机暴露的缺陷

1. **JNI 局部引用泄漏 → OOM**。4.7GB「子産み島2&3」（1599 页）点「更新元数据」→ 写到
   `*.updating` 257,111,775 B 时 `java.lang.OutOfMemoryError`，随后 JNI 在 pending
   exception 下 `FindClass` → SIGABRT。257MB ÷ 64KiB ≈ 3923 次 = 256MB 堆上限 →
   根因是 `new_byte_array`（`JavaWriter.write`/`JavaReader.read`/`JavaSpillSlot.read|write`）与
   `get_object_array_element`/`new_string` 的局部引用在 native 帧返回前不会释放（jni 0.21 的
   `JByteArray` 没有 Drop）。修：每处用完立刻 `env.delete_local_ref(...)`。
2. **带数据描述符（bit 3）的旧 `ComicInfo.xml` 无法跳过**。修完 OOM 后报
   「要丢弃的条目 ComicInfo.xml 带数据描述符，无法安全跳过」——该包是 Java `ZipOutputStream` 写的，
   **每个条目** flags 0x0808 / method 8 / size 0。修：`skip_data` 对 DEFLATED+descriptor 的
   丢弃条用 inflate 读到底，再 `skip_data_descriptor`（回归：tests/rewrite.rs T15）。

真机复验：更新成功 → 「元数据已更新（条目数 1600）」，5,070,079,031 → 5,078,975,271 B；
新 ComicInfo.xml 在第 0 条（232 B, STORED）；Zip64 EOCD 生效（total 1600, cd_offset 5,078,882,468）。

## 9. 真机核对完成（2026-12-16）

- `PixFoldNative.isAvailable == true`：nativeloader 日志 `Load .../libpixfold_core.so ... ok`。
- `rewriteCbz`（更新元数据 · 4.7GB / 1599 页包）：成功「元数据已更新（条目数 1600）」；5,070,079,031 →
  5,078,975,271 B；Zip64 EOCD cd_offset 5,078,882,468。途中修 2 个真机缺陷（§8）。
- `writeCbz`（打包 · 同 1599 页解压结果）：成功 1「共 1 项：成功 1」；产物 5,078,975,334 B；
  Zip64 EOCD total 1600 / cd_offset 5,078,882,531。
- 单条目 ≥4GiB 的 Zip64 扩展字段分支：**未验、不再验**（用户 2026-12-16：现实不存在单图 4GB 以上）——已知空白。
- **结论：Rust 核心迁移完成。**

## 10. Rust 核心 review 既有 P2 登记（2026-12-18，S5 已收口第 7–10 条）

以下问题在 `d4/rust-core-review-fixes` 的 review 中确认。第 1–6 条仍为后续事项；第 7–10 条已由
§11 的 S5 在本分支修复并验证。

1. **空间预检低估**：`PackPreflight.kt` 仍按「页字节和 + 512」估算，不含 ZIP 条目头、中央目录和
   `ComicInfo.xml`；`SafMetaUpdater.kt` 对原包只加 32 MiB 余量，DEFLATED 输入转成 STORED 后可能
   膨胀远超该余量。预检通过仍可能在写入中途耗尽空间。
2. **打包覆盖写非原子**：`SafPackPlatform.kt` 仍是原地截断写，失败后删除目标文件，旧 CBZ 与
   新包可能一起丢失；应改为临时包完成后替换原包。另 `lastOpenedUri` 是无同步单槽状态，
   并发或跨卷操作时 `discard` 可能删错临时产物。
3. **中央目录整段内存**：`zip.rs` 的 `ZipWriter::finish` 仍先拼整段 `Vec<u8>`；加入重名预检的
   `HashSet` 后，每条目名字同时保存在记录与集合中，65536 条目时会有数 MB 级额外内存。
4. **spill 清理残留**：`JavaSpillSlot` 没有 `Drop`，panic 或进程被杀时只能等下次启动
   `cleanupStale`；构造或删除失败也会留下文件。生产路径不调用 `cleanupAll`，而
   `cleanupStale` 在应用启动时同步扫描 `cacheDir`，条目多时需关注启动耗时。
5. **错误类型仍有丢失**：加密、CRC 不匹配、截断等多数分支仍映射为 `CoreError::Io(String)`；
   页流 close 失败可能覆盖主错误，且发生时机晚于 Kotlin 回退实现。后续可按 `UpdateFailure`
   的六类做结构化映射，至少区分空间不足与格式不支持。
6. **小项清单**：JNI 部分错误路径的局部引用/FD；`StrictZipInputStream` 依赖 libcore 内部读法
   且缺少真机钉（2026-12-19 已在 PJX110 / Android 16 上经 S4 `app_process` 17/17 核对，见 §11）；Gradle Rust 任务输入未包含工具链与 Cargo 配置；`desktop_cli` 先截断输出再
   校验输入；`lib.rs` 的 Zip64/年份越界边界说明；STORED 条目 `csize != usize` 未显式拒绝；
   `inline_limit` 负数 cast 与单次写 `as i32` 溢出。
7. **（S5 已修）中央目录内容不交叉验证**：`rewrite.rs` 的 `finish_archive` 只做结构读取与条目数三方对账，
   不核对中央目录条目名、local offset、CRC、大小与本地头是否一致，也不校验 EOCD 的
   `cd_offset`/disk 与 Zip64 locator 的 offset/disk。实测改名、`cd_offset=999999`、`disk=1`、
   locator offset=999999 均放行；顺序读以本地头为准，输出内容仍正确，属已知严格程度边界。
8. **（S5 已修）路径校验不拦反斜杠**：`zip.rs` 的 `validate_entry_path` 拒绝绝对 `/` 与独立 `..` 分量，
   但 `..\evil.jpg`、`C:\evil.jpg`、`a/./b.jpg`、`a//b.jpg` 放行。Android/SAF 风险低，
   桌面 Windows 解压存在穿越形态；writer 与 rewrite 共用同一规则，收紧时两侧一起改。
9. **（S5 已修）测试覆盖缺口**：S1 矩阵已补 32/64 位描述符、version/Zip64 extra 线索、signed/unsigned、
   CRC/大小错值与描述符后接普通条目；仍缺被丢弃条目排空、超 inline limit 的强制 Zip64 回退、
   中央目录条目数大于本地条目数、Zip64 EOCD 计数不一致，以及非空包 EOCD comment 截断。
10. **（S5 已修）小项**：`JavaSpillSlot::discard` 恢复 pending exception 后漏删局部引用（每槽最多漏 1 个，
    native 帧返回即回收）；`android.rs` 模块注释写“3 个入口”实际为 2 个；`throw_panic` 在
   `throw_new` 失败时静默返回 -1，Kotlin 侧 `check(written >= 0)` 有兜底，暂不改。

## 11. 2026-12-18 补充深度 review（S1–S5）

补充交接单 S1–S5 在当前分支 `d4/rust-core-review-fixes` 的收口记录：

- **S1 描述符宽度双试探对账**：移除按 `version`/Zip64 extra 猜宽度的
  `uses_zip64_descriptor_for_header`；Rust 先按 32 位读 8 字节对账，不匹配再把同一 8 字节的
  低/高半拼成 `csize64` 并补读 `usize64`；Kotlin `StrictZipInputStream` 的强制描述符路径同样先验
  32 位再验 64 位。覆盖 version=45/20、有无 Zip64 extra、signed/unsigned、4/8 字节描述符、
  CRC/大小错值与描述符后接下一页，Rust 与 Kotlin 输出逐字节一致。
- **S2 EOCD 尾随字节**：Rust `read_eocd_after_signature` 与 Kotlin `TailReader` 读完 EOCD
  comment 后强制确认 EOF；尾随垃圾、两个完整包拼接均拒绝，正常包与带 comment 包不回归。
- **S3 Kotlin 手工 inflate 出口**：`readForcedZip64Entry` 在 `needsDictionary()` 为真，或
  `inflate` 返回 0 且既未完成也不再需要输入时抛 `ZipException`，不再死循环。桌面 JVM 的 raw
  DEFLATE 缺字典会先抛 `DataFormatException: invalid distance too far back`，无法单独构造
  `needsDictionary`；测试通过 `StrictZipInputStream` 注入 zlib-wrapped 字典流覆盖真实循环状态，
  并加 3 秒超时守卫。
- **S5 中央目录/EOCD 对账与路径收紧**：Rust `rewrite.rs` 与 Kotlin `CbzMetaRewriter.kt` 现在会
  保留每个本地条目事实（包括被丢弃的目录项和旧 `ComicInfo.xml`），并在读到尾部时逐项核对中央目录的
  名称字节、本地头偏移、CRC、压缩/未压缩大小与分卷号，拒绝重复引用、漏覆盖和条目数不一致；同时
  校验 EOCD/Zip64 EOCD 的磁盘、条目数、中央目录大小、偏移以及 Zip64 locator 的偏移/磁盘字段。
  `zip.rs` 与新增的 `ZipEntryPath.kt` 统一拒绝绝对路径、冒号/盘符、`.`/`..` 分量、重复分隔符与末尾
  反斜杠，单个末尾 `/` 仍保留给目录条目；`JavaSpillSlot::discard` 恢复 pending exception 后补删
  局部引用，`android.rs` 入口数注释同步修正。
- **S4 真机（已于 2026-12-19 完成）**：在 `192.168.1.1:4444`（`PJX110` / Android 16 / SDK 36 / Dalvik `2.1.0`）上以 `app_process` 加载 `domain.jar` 独立运行 17 组验证用例（覆盖强制 Zip64 小条目 signed/unsigned、丢弃旧 `ComicInfo.xml`、超 8 MiB spill 落盘与清理（`8,388,609` B、`created=1`/`discarded=1`/`remainingFiles=0`、`177ms`）、截断描述符、S1 双宽度矩阵/错值/不吞下一条、S2 尾随字节/拼接包/comment/Zip64 EOCD、S3 `needsDictionary()` 与无进展 inflater 快速报错、S5 中央目录/EOCD/Zip64 locator 对账与路径校验、Android 36 `STORED + bit 3` 拒绝、非 ZIP/空包/加密/截断本地头、1 字节分片流），结果 **`SUMMARY passed=17 failed=0`**。另安装 `5c9b725` 新编 `app-debug.apk`（`43,371,106` B）并启动（PID `11882`），`nativeloader` 日志确认 `libpixfold_core.so` 加载 `ok`，`crash` 缓冲区 0 行；未动真实 `test` 工作区（未在真机用真实漫画复跑 `5c9b725` 的 `NativeCbzCodec` 端到端 SAF 打包/改写），测试产物已从 `/data/local/tmp` 清理。
- **验证**：Rust 默认 93 项、`--features jni-bridge` 95 项全过；完整四道闸门
  `android/gate.sh --rerun-tasks --no-daemon` → `gate-last.rc=0`、`BUILD SUCCESSFUL in 3m 27s`、
  66/66 任务实际执行；app 1256 项、domain 1019 项全过，无失败。S5 登记项见 §10 第 7–10 条。
- **S5 验证**：Rust 全量 101 项通过（22 unit + 2 golden + 3 jni_guards + 55 rewrite + 19 writer），
  `cargo fmt --all -- --check` 与 `cargo check --offline --features jni-bridge` 通过；完整四道闸门
  `android/gate.sh --rerun-tasks --no-daemon` → `gate-last.rc=0`、`BUILD SUCCESSFUL in 3m 28s`、
  66/66 任务实际执行；app 1263 项、domain 1019 项全过。变异验证：Rust 短路中央目录元数据校验后
  `central_directory_metadata_must_match_the_local_header` 变红；Kotlin 短路同一校验后
  `CbzCodecContractTest` 的对应契约测试变红；Rust/Kotlin 路径规则短路后各自的路径矩阵测试也变红，
  均已还原。2026-12-19 复跑四道闸门 `android/gate.sh`（`5c9b725`）：`gate-last.rc=0`、`BUILD SUCCESSFUL in 2m 23s`、app 1263 / domain 1019 全过；S4 真机 17/17 已收口。离线 `:app:assembleRelease` R8 核对通过：`gate-last.rc=0`、`BUILD SUCCESSFUL in 1m 42s`、`app-release-unsigned.apk` `5,289,845` B（含 `lib/arm64-v8a/libpixfold_core.so` `559,184` B、`lib/x86_64/libpixfold_core.so` `620,096` B），`seeds.txt`/`mapping.txt` 确认 `PixFoldNative`、4 个回调接口与 lambda 方法（`openFor`/`onPageWritten`/`onEntryWritten`/`shouldStop`）、`SpillStore`/`SpillSlot`/`FileSpillStore`/`FileSpillSlot`、`NotAZipException`/`CancelledSignal` 均未混淆，无 missing rules 或警告。已合回 `dev`（`d9dadf9`）。
