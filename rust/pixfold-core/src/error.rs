//! 错误类型。
//!
//! # 为什么是 enum 而不是 `Box<dyn Error>`
//!
//! Kotlin 侧要把失败原因映射回 `UpdateFailure` 的六个枚举值（包被删、授权失效、
//! 空间不够、不是 ZIP、读失败、替换失败），每一类给用户的下一步动作都不同。
//! 用具体 enum 才能穷举映射，`Box<dyn Error>` 只能给一句字符串。

use std::fmt;

/// 核心层可能失败的方式。
#[derive(Debug, Clone, PartialEq, Eq)]
pub enum CoreError {
    /// 时间戳非正。
    ///
    /// 与 Kotlin 侧 `require(timeMillis > 0)` 同一条规则。Kotlin 侧仍然保留这道校验
    /// （它抛 `IllegalArgumentException`，既有测试据此断言），这里是 Rust 侧的防御。
    NonPositiveTime(i64),

    /// 条目名为空。
    EmptyEntryName,

    /// 条目名以 `/` 结尾 —— 阅读器会把它当目录项。
    DirectoryEntryName(String),

    /// 条目名不是合法 UTF-8。
    InvalidUtf8EntryName(Vec<u8>),

    /// 输入条目使用了不支持的压缩方式。
    UnsupportedCompression { method: u16, name: String },

    /// 条目名的 UTF-8 编码超过 ZIP 的 16 位长度字段。
    EntryNameTooLong { bytes: usize },

    /// 条目名是绝对路径或含 `..` 路径分量。
    ///
    /// Android 34+ 的 `ZipPathValidator`（targetSdk 36 启用）会拒绝这类条目；
    /// 这里在解析输入时提前拒绝，保持 Rust 与 Kotlin 回退实现一致。
    UnsafeEntryPath(String),

    /// 条目名重复。
    ///
    /// 与 JDK `ZipOutputStream.putNextEntry` 的 `ZipException: duplicate entry` 对齐。
    DuplicateEntryName(String),

    /// 输入的前几个字节不是 ZIP 魔数。
    ///
    /// 真机缺陷（2026-10-27）：`ZipInputStream` 对非 ZIP 输入不抛异常，只返回 `None`，
    /// 于是 17 字节的纯文本被当成「空包」转写，产出只剩 `ComicInfo.xml` 的包并报成功，
    /// 用户原来的内容静默消失。所以必须在写第一个字节**之前**拒绝。
    NotAZip { head: Vec<u8> },

    /// 条目大小未知（输入里是 DEFLATED）且调用方没给 spill store。
    ///
    /// 退化成「读进内存」正是 OOM 的触发方式，故宁可报错。
    SizeUnknown { name: String },

    /// 条目超过内联上限且调用方没给 spill store。
    EntryTooLarge { name: String, size: u64, limit: u64 },

    /// 写入阶段某一页打不开了（探测通过、写的时候文件被移走）。
    PageUnavailable { item_id: String },

    /// 用户在条目边界按了取消。
    ///
    /// 独立一类而不是并进 `Io`：平台层对这两者的处置完全不同（取消只需删临时包，
    /// IO 失败要按 `UpdateFailure` 给建议）。
    Cancelled,

    /// 底层 IO 失败。
    Io(String),
}

impl fmt::Display for CoreError {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        match self {
            Self::NonPositiveTime(t) => write!(
                f,
                "timeMillis 必须为正：{t}（时间戳需由调用方显式给定以保证可复现）"
            ),
            Self::EmptyEntryName => write!(f, "条目名不能为空"),
            Self::DirectoryEntryName(n) => {
                write!(f, "条目名不能以 / 结尾（会被当成目录项）：{n}")
            }
            Self::InvalidUtf8EntryName(bytes) => {
                write!(f, "条目名不是合法 UTF-8（{} 字节）", bytes.len())
            }
            Self::UnsupportedCompression { method, name } => {
                write!(f, "不支持的压缩方式 {method}：{name}")
            }
            Self::EntryNameTooLong { bytes } => {
                write!(f, "条目名 UTF-8 编码后不能超过 65535 字节（实际 {bytes}）")
            }
            Self::UnsafeEntryPath(name) => write!(f, "Invalid zip entry path: {name}"),
            Self::DuplicateEntryName(name) => write!(f, "duplicate entry: {name}"),
            Self::NotAZip { head } => {
                let hex: Vec<String> = head.iter().map(|b| format!("{b:02X}")).collect();
                write!(f, "文件头不是 ZIP：{}", hex.join(" "))
            }
            Self::SizeUnknown { name } => write!(
                f,
                "条目大小未知（DEFLATED）但没有给 spill store，拒绝读进内存：{name}"
            ),
            Self::EntryTooLarge { name, size, limit } => write!(
                f,
                "条目超过 {limit} 字节（实际 {size}）且没有给 spill store：{name}"
            ),
            Self::PageUnavailable { item_id } => {
                write!(f, "页在写入阶段读不到了：{item_id}")
            }
            Self::Cancelled => write!(f, "用户取消"),
            Self::Io(m) => write!(f, "IO 失败：{m}"),
        }
    }
}

impl std::error::Error for CoreError {}

impl From<std::io::Error> for CoreError {
    fn from(e: std::io::Error) -> Self {
        Self::Io(e.to_string())
    }
}

/// 核心层的 `Result` 别名。
pub type Result<T> = std::result::Result<T, CoreError>;
