//! PixFold 核心 IO 层：CBZ 的 ZIP 写入与元数据转写。
//!
//! # 为什么这一层是 Rust
//!
//! 用户裁决（2026-12-15）：**只迁 IO + zip**，桌面 CLI 复用这一层，纯逻辑仍用
//! Kotlin/JVM（迭代快）。所以本 crate 刻意只做两件事：
//!
//! 1. [writer] —— 把「一卷的内容」写成 CBZ 字节；
//! 2. [rewrite] —— 把已有 CBZ 里的 `ComicInfo.xml` 换掉，其余条目原样搬运。
//!
//! 条目名、页序、XML 内容**都不在这里决定** —— 那是 Kotlin 侧 `CbzWritePlan` 的职责，
//! 这里只保证「给定的条目按给定顺序、以 STORED、带给定时间戳写出去」。
//!
//! # 依赖边界
//!
//! `domain` 的「零三方依赖」是刻意约定（HANDBOOK §8.1）。IO 迁到 Rust 的破例与
//! 边界写在 [`docs/notes/rust-core-migration.md`]；ZIP 结构仍由 [crc32] / [zip]
//! 自己实现，只引入平台桥接所需的 `jni` 与解压所需的 `flate2`。
//!
//! # 与 JDK `ZipOutputStream` 的字节等价
//!
//! 迁移的验收判据是「现有 Kotlin 测试原样通过」。这些测试里有一条会**逐字节**比较
//! 两次写入的产物，还有 `ZipFile` 走中央目录的读取断言。所以这里不是「造一个能读的
//! ZIP」，而是**逐字节复刻** JDK 的输出：
//!
//! - 普通 STORED 条目通用标志位恒 `0x0800`（UTF-8 文件名，无数据描述符）；
//! - `version needed` = 10，`version made by` = 10；
//! - 无 extra field，`internal attrs` = 0，`external attrs` = 0；
//! - DOS 时间按**本地时区**换算，2 秒粒度；
//! - STORED 的 size/CRC 在本地头中已知，不写数据描述符。
//!
//! [`docs/notes/rust-core-migration.md`]: ../../docs/notes/rust-core-migration.md

pub mod crc32;
pub mod rewrite;
pub mod spill;
pub mod writer;
pub mod zip;

mod error;

/// Android 桥接层（`jni-bridge` feature 下才编译）。
///
/// 桌面 CLI 与 Rust 单测不需要它 —— 那两边直接调 Rust API，多一层 JNI 只会
/// 让「到底是逻辑错了还是桥错了」更难分辨。
#[cfg(feature = "jni-bridge")]
pub mod android;

pub use error::{CoreError, Result};
pub use rewrite::{RewriteOptions, RewriteStats, rewrite_cbz};
pub use spill::{MemorySpill, SpillStore};
pub use writer::{COMIC_INFO_ENTRY, CbzPage, PageOpener, write_cbz, write_cbz_in_memory};
pub use zip::{EntryTime, StoredEntry};
