//! ZIP 写入：逐字节复刻 JDK `java.util.zip.ZipOutputStream` 在「全 STORED」下的输出。
//!
//! # 为什么是「复刻」而不是「写一个合法的 ZIP」
//!
//! 迁移的验收判据是「现有 Kotlin 测试原样通过」。其中 `CbzWriterTest` 有一条
//! `the same input and timestamp produce byte identical archives` —— 它比的是
//! **两次写入的产物**，跨语言不跨语言都能过。但还有一层更硬的理由：
//!
//! 用户历史产物是 JDK 写的，`CbzReaderCompatTest` 用 `ZipFile` 走中央目录读它。
//! 如果 Rust 版产出「合法但与 JDK 不同」的字节，一旦将来有人做增量比对
//! （`CbzMetaRewriter` 的整包重写本来就会产生这种比对），差异会变成假阳性。
//!
//! 所以这里的每个字段都对着 JDK 实测（`tests/golden/` 里的字节向量是 JDK 17 生成的）。
//!
//! # JDK 的实测布局（全 STORED）
//!
//! ```text
//! 本地文件头  0x04034b50  version=10  flags=0x0800  method=0  time  crc  size  size  nameLen  extraLen=0
//! 数据        原样字节
//! 中央目录项  0x02014b50  versionMadeBy=10  version=10  flags=0x0800  method=0  time  crc  size  size
//!             nameLen  extraLen=0  commentLen=0  diskStart=0  intAttr=0  extAttr=0  offset
//! EOCD        0x06054b50  disk=0  diskStart=0  entries  entries  cdSize  cdOffset  commentLen=0
//! ```
//!
//! 两个容易踩的点：
//!
//! 1. **flags 的 bit 11（0x0800）是 UTF-8 文件名标志**。JDK 无条件下它，所以中文条目名
//!    靠它标识；若不下，阅读器会按 CP437 解出乱码。`CbzWriterTest` 有一条
//!    `a non ascii entry name survives the round trip` 钉着这一点。
//! 2. **STORED 也带数据描述符**？不。实测：JDK 对「已知 size/crc 的 STORED」走的是
//!    **先写头部再写数据**，flags 里 bit 3（0x0008 数据描述符）**不置位**。
//!    见 `tests/golden/` 里的 `two-pages`：本地头 flags = `0x0800`。
//!
//! 第 2 点是本文件最容易被写错的地方：如果照抄「DEFLATED 流的写法」而给 STORED 也加
//! 数据描述符，字节就对不上，且部分阅读器会读错 size。

use crate::crc32::crc32;
use crate::error::{CoreError, Result};
use std::collections::HashSet;
use std::io::Write;

/// 本地文件头签名。
const SIG_LOCAL: u32 = 0x0403_4b50;
/// 中央目录项签名。
const SIG_CENTRAL: u32 = 0x0201_4b50;
/// End of Central Directory 签名。
const SIG_EOCD: u32 = 0x0605_4b50;
/// Zip64 EOCD record 签名。
const SIG_ZIP64_EOCD: u32 = 0x0606_4b50;
/// Zip64 EOCD locator 签名。
const SIG_ZIP64_LOCATOR: u32 = 0x0706_4b50;
/// Zip64 扩展字段的 id（`0x0001`）。
const ZIP64_EXTRA_ID: u16 = 0x0001;
/// 扩展时间字段的 id（Info-ZIP EXTT / NTFS）。
const EXTID_EXTT: u16 = 0x5455;
const EXTID_NTFS: u16 = 0x000A;
/// NTFS extra 的固定布局：attr tag 1 + 24 字节（mtime/atime/ctime）。
const NTFS_ATTR_TAG_TIMES: u16 = 0x0001;
const NTFS_ATTR_SIZE: u16 = 24;
/// JDK 的 `WINDOWS_TIME_NOT_AVAILABLE` 与 epoch 换算常量。
const WINDOWS_TIME_NOT_AVAILABLE: i64 = i64::MIN;
const WINDOWS_EPOCH_IN_MICROSECONDS: i64 = -11_644_473_600_000_000;
/// 32 位 Unix 时间上限，超过时 JDK 写 NTFS 时间而不是 EXTT。
const UPPER_UNIXTIME_BOUND: i64 = i32::MAX as i64;

/// ZIP32 的字段上限。
const MAX32: u32 = 0xFFFF_FFFF;
const MAX16: u16 = 0xFFFF;
/// 用 Zip64 时 `version needed` / `version made by` 的值（APPNOTE: 4.5）。
const VERSION_ZIP64: u16 = 45;

/// 造 Zip64 扩展字段（本地头用：uncompressed + compressed 两个 u64）。
fn zip64_local_extra(size: u64) -> Vec<u8> {
    let mut e = Vec::with_capacity(4 + 16);
    e.extend_from_slice(&ZIP64_EXTRA_ID.to_le_bytes());
    e.extend_from_slice(&16u16.to_le_bytes());
    e.extend_from_slice(&size.to_le_bytes());
    e.extend_from_slice(&size.to_le_bytes());
    e
}

/// 造 Zip64 扩展字段（中央目录用）。
///
/// APPNOTE 4.5.3 要求只按固定顺序写「对应 32 位字段为哨兵」的值：
/// uncompressed、compressed，然后是 local header offset。只有 offset 溢出时不能
/// 顺手塞入两个 size，否则标准读取器会把它当作 offset。
fn zip64_central_extra(size: u64, offset: u64) -> Vec<u8> {
    let size64 = size >= u64::from(MAX32);
    let off64 = offset >= u64::from(MAX32);
    let payload_len = (if size64 { 16 } else { 0 }) + (if off64 { 8 } else { 0 });
    let mut e = Vec::with_capacity(4 + payload_len);
    e.extend_from_slice(&ZIP64_EXTRA_ID.to_le_bytes());
    e.extend_from_slice(&(payload_len as u16).to_le_bytes());
    if size64 {
        e.extend_from_slice(&size.to_le_bytes());
        e.extend_from_slice(&size.to_le_bytes());
    }
    if off64 {
        e.extend_from_slice(&offset.to_le_bytes());
    }
    e
}

/// JDK 的 `version needed to extract` / `version made by`：ZIP 2.0 前的 1.0，即 `10`。
///
/// JDK 在「无 Zip64、无 DEFLATED 特性需求」时恒用 10，即便条目用了 UTF-8 名字。
const VERSION: u16 = 10;

/// 通用标志位：bit 11 = UTF-8 文件名。
///
/// 实测 JDK 恒置这一位（`0x0800`）。**不含** bit 3（数据描述符）—— 见模块文档第 2 点。
const FLAGS_UTF8: u16 = 0x0800;

/// 压缩方式：STORED。
const METHOD_STORED: u16 = 0;

/// 一个待写入的 STORED 条目。
///
/// `size` / `crc` 由调用方预先算好 —— STORED 的格式要求（JDK 会校验并抛
/// `ZipException: STORED entry missing size, compressed size, or crc-32`）。
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct StoredEntry {
    /// 未压缩大小（= 压缩后大小，因为 STORED）。
    pub size: u64,
    /// 数据的 CRC32。
    pub crc: u32,
}

impl StoredEntry {
    /// 由已知字节直接算出。
    pub fn of(bytes: &[u8]) -> Self {
        Self {
            size: bytes.len() as u64,
            crc: crc32(bytes),
        }
    }
}

/// 条目时间：毫秒时间戳 → DOS 日期时间。
///
/// # 为什么要把时区偏移做成显式参数
///
/// ZIP 的 DOS 时间字段**没有时区**，JDK 的 `ZipEntry.setTime` 按**本地时区**换算。
/// Rust 侧若用 UTC 换算，同一台机器上 Kotlin 与 Rust 的产物会差 8 小时 ——
/// 对拍立刻红，而且用户看不出为什么。
///
/// 故偏移必须由调用方给（Android 侧传 `TimeZone.getDefault().getOffset(t) / 1000`，
/// 桌面侧传系统时区）。这也让测试可以固定偏移，不必依赖跑测试的机器时区。
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct EntryTime {
    /// 自 Unix epoch 起的毫秒数。
    pub millis: i64,
    /// 该时刻的本地时区偏移（秒）。东八区是 `28800`。
    pub utc_offset_seconds: i32,
}

impl EntryTime {
    fn local_seconds(self) -> i64 {
        self.millis.div_euclid(1000) + i64::from(self.utc_offset_seconds)
    }

    /// 换算成 DOS 的 `(date << 16) | time`。
    ///
    /// 规则与 `java.util.zip.ZipEntry.setTime` 一致：
    ///
    /// - 秒按 2 秒粒度向下取整（DOS 时间只有 5 位秒）；
    /// - 早于 1980 时钳到 1980-01-01 00:00:00；
    /// - 2108 起按 DOS 7 位年份自然截断（与 JDK 写出的值逐位一致，不钳到 2107）。
    pub fn dos_datetime(self) -> u32 {
        let (year, month, day, hour, minute, second) =
            civil_from_unix_seconds(self.local_seconds());

        if year < 1980 {
            return 0x0021_0000;
        }
        let dos_time = (hour << 11) | (minute << 5) | (second / 2);
        let dos_date = (((year - 1980) as u32) << 9) | (month << 5) | day;
        (dos_date << 16) | dos_time
    }

    /// `ZipEntry.setTime` 在本地年份 1980–2099 之外保留 mtime，
    /// `ZipOutputStream` 随之写 EXTT（<1980）或 NTFS（>=2100）扩展时间字段。
    fn timestamp_extra(self) -> Vec<u8> {
        let local_seconds = self.local_seconds();
        let (year, ..) = civil_from_unix_seconds(local_seconds);
        if (1980..=2099).contains(&year) {
            return Vec::new();
        }

        let unix_seconds = self.millis.div_euclid(1000);
        if unix_seconds > UPPER_UNIXTIME_BOUND {
            let win_time = self
                .millis
                .wrapping_mul(1_000)
                .wrapping_sub(WINDOWS_EPOCH_IN_MICROSECONDS)
                .wrapping_mul(10);
            let mut extra = Vec::with_capacity(36);
            extra.extend_from_slice(&EXTID_NTFS.to_le_bytes());
            extra.extend_from_slice(&32u16.to_le_bytes());
            extra.extend_from_slice(&0u32.to_le_bytes());
            extra.extend_from_slice(&NTFS_ATTR_TAG_TIMES.to_le_bytes());
            extra.extend_from_slice(&NTFS_ATTR_SIZE.to_le_bytes());
            extra.extend_from_slice(&win_time.to_le_bytes());
            extra.extend_from_slice(&WINDOWS_TIME_NOT_AVAILABLE.to_le_bytes());
            extra.extend_from_slice(&WINDOWS_TIME_NOT_AVAILABLE.to_le_bytes());
            extra
        } else {
            let mut extra = Vec::with_capacity(9);
            extra.extend_from_slice(&EXTID_EXTT.to_le_bytes());
            extra.extend_from_slice(&5u16.to_le_bytes());
            extra.push(0x01);
            extra.extend_from_slice(&(unix_seconds as i32).to_le_bytes());
            extra
        }
    }
}

/// 把 Unix 秒拆成 `(年, 月, 日, 时, 分, 秒)`（UTC 语义；调用方已把偏移加进去）。
///
/// 用 Howard Hinnant 的 `civil_from_days` 算法 —— 无分支、无查表、对 1970 前后都成立。
fn civil_from_unix_seconds(seconds: i64) -> (i32, u32, u32, u32, u32, u32) {
    let days = seconds.div_euclid(86_400);
    let secs_of_day = seconds.rem_euclid(86_400);
    let (year, month, day) = civil_from_days(days);
    let hour = (secs_of_day / 3600) as u32;
    let minute = ((secs_of_day % 3600) / 60) as u32;
    let second = (secs_of_day % 60) as u32;
    (year, month, day, hour, minute, second)
}

/// `days` 是自 1970-01-01 起的天数。
fn civil_from_days(days: i64) -> (i32, u32, u32) {
    let z = days + 719_468;
    let era = if z >= 0 { z } else { z - 146_096 } / 146_097;
    let doe = (z - era * 146_097) as u64; // [0, 146096]
    let yoe = (doe - doe / 1460 + doe / 36_524 - doe / 146_096) / 365; // [0, 399]
    let y = yoe as i64 + era * 400;
    let doy = doe - (365 * yoe + yoe / 4 - yoe / 100); // [0, 365]
    let mp = (5 * doy + 2) / 153; // [0, 11]
    let d = doy - (153 * mp + 2) / 5 + 1; // [1, 31]
    let m = if mp < 10 { mp + 3 } else { mp - 9 }; // [1, 12]
    let year = if m <= 2 { y + 1 } else { y };
    (year as i32, m as u32, d as u32)
}

/// 一个已写出的条目的登记（中央目录要用）。
#[derive(Debug, Clone)]
struct CentralRecord {
    name: Vec<u8>,
    entry: StoredEntry,
    dos_datetime: u32,
    timestamp_extra: Vec<u8>,
    offset: u64,
}

/// ZIP 写入器。
///
/// 顺序语义：调用 [`begin_entry`](Self::begin_entry) → 写数据 → [`end_entry`](Self::end_entry)。
/// 数据必须**恰好**写满 `size` 字节，多写少写都会在 `end_entry` 报错（与 JDK 的
/// `closeEntry()` 校验同一件事：JDK 抛 `ZipException: invalid entry size`）。
pub struct ZipWriter<W: Write> {
    out: W,
    offset: u64,
    central: Vec<CentralRecord>,
    names: HashSet<String>,
    open: Option<OpenEntry>,
    poisoned: bool,
}

/// 正在写的那个条目。
struct OpenEntry {
    name: Vec<u8>,
    entry: StoredEntry,
    dos_datetime: u32,
    timestamp_extra: Vec<u8>,
    offset: u64,
    written: u64,
    crc: crate::crc32::Crc32,
}

/// 校验条目名并返回其 UTF-8 字节长度（供 16 位长度字段使用）。
pub(crate) fn validate_entry_name(name: &str) -> Result<u16> {
    validate_entry_path(name)?;
    if name.ends_with('/') {
        return Err(CoreError::DirectoryEntryName(name.to_string()));
    }
    let bytes = name.len();
    u16::try_from(bytes).map_err(|_| CoreError::EntryNameTooLong { bytes })
}

/// 校验条目路径：拒绝空名、绝对路径、盘符/冒号、`.`/`..` 分量与重复分隔符。
///
/// 正斜杠与反斜杠都按路径分隔符处理，避免 Windows 解压时把 `..\x`、`C:\x` 解释成
/// 越界路径；单个末尾正斜杠仍允许，用于输入里的目录条目。转写器与写入器共用这一份
/// 规则，避免写出的包被自己的转写器拒绝。
pub(crate) fn validate_entry_path(name: &str) -> Result<()> {
    if name.is_empty() {
        return Err(CoreError::EmptyEntryName);
    }
    if is_unsafe_entry_path(name) {
        return Err(CoreError::UnsafeEntryPath(name.to_string()));
    }
    Ok(())
}

fn is_unsafe_entry_path(name: &str) -> bool {
    let bytes = name.as_bytes();
    if bytes[0] == b'/' || bytes[0] == b'\\' || bytes.contains(&b':') {
        return true;
    }
    let mut segment_start = 0usize;
    for (index, &byte) in bytes.iter().enumerate() {
        if byte != b'/' && byte != b'\\' {
            continue;
        }
        let segment = &bytes[segment_start..index];
        if segment.is_empty() || segment == b"." || segment == b".." {
            return true;
        }
        if index == bytes.len() - 1 {
            if byte == b'\\' {
                return true;
            }
            segment_start = bytes.len();
            break;
        }
        segment_start = index + 1;
    }
    if segment_start == bytes.len() {
        return false;
    }
    let segment = &bytes[segment_start..];
    segment.is_empty() || segment == b"." || segment == b".."
}

impl<W: Write> ZipWriter<W> {
    /// 包一层写入器。**不**接管所有权的语义由调用方决定（这里按值持有，
    /// 但 [`finish`](Self::finish) 只 flush 不 close —— Rust 的 `Write` 没有 `close`，
    /// 所以「不关闭调用方的流」是天然成立的）。
    pub fn new(out: W) -> Self {
        Self {
            out,
            offset: 0,
            central: Vec::new(),
            names: HashSet::new(),
            open: None,
            poisoned: false,
        }
    }

    /// 当前已写出的字节数。
    pub const fn offset(&self) -> u64 {
        self.offset
    }

    /// 开始一个条目：写出本地文件头。重复的条目名会被拒绝（与 JDK `ZipOutputStream` 一致）。
    pub fn begin_entry(&mut self, name: &str, entry: StoredEntry, time: EntryTime) -> Result<()> {
        self.ensure_usable()?;
        if self.open.is_some() {
            return Err(CoreError::Io(
                "上一个条目还没结束就开始了新条目".to_string(),
            ));
        }
        let name_len = validate_entry_name(name)?;
        if !self.names.insert(name.to_string()) {
            return Err(CoreError::DuplicateEntryName(name.to_string()));
        }
        let name_bytes = name.as_bytes();
        let dos_datetime = time.dos_datetime();
        let timestamp_extra = time.timestamp_extra();
        let offset = self.offset;

        // Zip64：size 超过 32 位字段上限时，32 位字段写 0xFFFFFFFF 并把真值放扩展字段。
        let zip64 = entry.size >= u64::from(MAX32);
        let mut extra = if zip64 {
            zip64_local_extra(entry.size)
        } else {
            Vec::new()
        };
        extra.extend_from_slice(&timestamp_extra);
        let size32 = if zip64 { MAX32 } else { entry.size as u32 };
        let version = if zip64 { VERSION_ZIP64 } else { VERSION };

        let mut head = Vec::with_capacity(30 + name_bytes.len() + extra.len());
        head.extend_from_slice(&SIG_LOCAL.to_le_bytes());
        head.extend_from_slice(&version.to_le_bytes());
        head.extend_from_slice(&FLAGS_UTF8.to_le_bytes());
        head.extend_from_slice(&METHOD_STORED.to_le_bytes());
        head.extend_from_slice(&dos_datetime.to_le_bytes());
        head.extend_from_slice(&entry.crc.to_le_bytes());
        head.extend_from_slice(&size32.to_le_bytes());
        head.extend_from_slice(&size32.to_le_bytes());
        head.extend_from_slice(&name_len.to_le_bytes());
        head.extend_from_slice(&(extra.len() as u16).to_le_bytes());
        head.extend_from_slice(name_bytes);
        head.extend_from_slice(&extra);

        self.write_all(&head)?;
        self.open = Some(OpenEntry {
            name: name_bytes.to_vec(),
            entry,
            dos_datetime,
            timestamp_extra,
            offset,
            written: 0,
            crc: crate::crc32::Crc32::new(),
        });
        Ok(())
    }

    /// 写条目数据。
    pub fn write_data(&mut self, bytes: &[u8]) -> Result<()> {
        self.ensure_usable()?;
        let open = self
            .open
            .as_mut()
            .ok_or_else(|| CoreError::Io("没有正在写的条目".to_string()))?;
        open.written += bytes.len() as u64;
        open.crc.update(bytes);
        self.write_all(bytes)
    }

    /// 结束条目：校验大小与 CRC，登记到中央目录。
    pub fn end_entry(&mut self) -> Result<()> {
        self.ensure_usable()?;
        let open = self
            .open
            .take()
            .ok_or_else(|| CoreError::Io("没有正在写的条目".to_string()))?;
        if open.written != open.entry.size {
            self.poisoned = true;
            return Err(CoreError::Io(format!(
                "条目 {} 声明 {} 字节但实际写了 {} 字节",
                String::from_utf8_lossy(&open.name),
                open.entry.size,
                open.written
            )));
        }
        let actual_crc = open.crc.finish();
        if actual_crc != open.entry.crc {
            self.poisoned = true;
            return Err(CoreError::Io(format!(
                "条目 {} 的 CRC 不匹配：声明 0x{:08x}，实际 0x{:08x}",
                String::from_utf8_lossy(&open.name),
                open.entry.crc,
                actual_crc
            )));
        }
        self.central.push(CentralRecord {
            name: open.name,
            entry: open.entry,
            dos_datetime: open.dos_datetime,
            timestamp_extra: open.timestamp_extra,
            offset: open.offset,
        });
        Ok(())
    }

    /// 写中央目录与 EOCD，然后 flush。
    ///
    /// 与 JDK 的 `finish() + flush()` 对应：写出结构、刷空缓冲，**不**关闭调用方的流。
    pub fn finish(mut self) -> Result<W> {
        self.ensure_usable()?;
        if self.open.is_some() {
            return Err(CoreError::Io("还有条目没结束就调用了 finish".to_string()));
        }

        let cd_offset = self.offset;
        let mut cd_size = 0u64;
        let mut cd = Vec::new();
        for rec in &self.central {
            // Zip64：size 或 offset 溢出 32 位时，对应字段写 0xFFFFFFFF 并把真值放扩展字段。
            let size64 = rec.entry.size >= u64::from(MAX32);
            let off64 = rec.offset >= u64::from(MAX32);
            let zip64 = size64 || off64;
            let mut extra = if zip64 {
                zip64_central_extra(rec.entry.size, rec.offset)
            } else {
                Vec::new()
            };
            extra.extend_from_slice(&rec.timestamp_extra);
            let version = if zip64 { VERSION_ZIP64 } else { VERSION };
            let size32 = if size64 { MAX32 } else { rec.entry.size as u32 };
            let offset32 = if off64 { MAX32 } else { rec.offset as u32 };
            let name_len =
                u16::try_from(rec.name.len()).map_err(|_| CoreError::EntryNameTooLong {
                    bytes: rec.name.len(),
                })?;

            let mut item = Vec::with_capacity(46 + rec.name.len() + extra.len());
            item.extend_from_slice(&SIG_CENTRAL.to_le_bytes());
            item.extend_from_slice(&version.to_le_bytes()); // version made by
            item.extend_from_slice(&version.to_le_bytes()); // version needed
            item.extend_from_slice(&FLAGS_UTF8.to_le_bytes());
            item.extend_from_slice(&METHOD_STORED.to_le_bytes());
            item.extend_from_slice(&rec.dos_datetime.to_le_bytes());
            item.extend_from_slice(&rec.entry.crc.to_le_bytes());
            item.extend_from_slice(&size32.to_le_bytes());
            item.extend_from_slice(&size32.to_le_bytes());
            item.extend_from_slice(&name_len.to_le_bytes());
            item.extend_from_slice(&(extra.len() as u16).to_le_bytes());
            item.extend_from_slice(&0u16.to_le_bytes()); // commentLen
            item.extend_from_slice(&0u16.to_le_bytes()); // diskStart
            item.extend_from_slice(&0u16.to_le_bytes()); // internal attrs
            item.extend_from_slice(&0u32.to_le_bytes()); // external attrs
            item.extend_from_slice(&offset32.to_le_bytes());
            item.extend_from_slice(&rec.name);
            item.extend_from_slice(&extra);
            cd_size += item.len() as u64;
            cd.extend_from_slice(&item);
        }
        self.write_all(&cd)?;

        let count = self.central.len();
        let count_overflows = count >= usize::from(MAX16);
        let need_zip64_eocd =
            count_overflows || cd_size >= u64::from(MAX32) || cd_offset >= u64::from(MAX32);

        if need_zip64_eocd {
            // Zip64 EOCD record（56 字节）+ locator（20 字节），EOCD 的溢出字段写哨兵。
            let zip64_eocd_offset = self.offset;
            let mut rec = Vec::with_capacity(56);
            rec.extend_from_slice(&SIG_ZIP64_EOCD.to_le_bytes());
            rec.extend_from_slice(&44u64.to_le_bytes()); // this record 的大小 - 12
            rec.extend_from_slice(&VERSION_ZIP64.to_le_bytes()); // version made by
            rec.extend_from_slice(&VERSION_ZIP64.to_le_bytes()); // version needed
            rec.extend_from_slice(&0u32.to_le_bytes()); // disk
            rec.extend_from_slice(&0u32.to_le_bytes()); // disk with cd
            rec.extend_from_slice(&(count as u64).to_le_bytes());
            rec.extend_from_slice(&(count as u64).to_le_bytes());
            rec.extend_from_slice(&cd_size.to_le_bytes());
            rec.extend_from_slice(&cd_offset.to_le_bytes());
            self.write_all(&rec)?;

            let mut loc = Vec::with_capacity(20);
            loc.extend_from_slice(&SIG_ZIP64_LOCATOR.to_le_bytes());
            loc.extend_from_slice(&0u32.to_le_bytes()); // disk with zip64 eocd
            loc.extend_from_slice(&zip64_eocd_offset.to_le_bytes());
            loc.extend_from_slice(&1u32.to_le_bytes()); // total disks
            self.write_all(&loc)?;
        }

        let mut eocd = Vec::with_capacity(22);
        eocd.extend_from_slice(&SIG_EOCD.to_le_bytes());
        eocd.extend_from_slice(&0u16.to_le_bytes()); // disk
        eocd.extend_from_slice(&0u16.to_le_bytes()); // disk with cd
        let count16 = if count_overflows { MAX16 } else { count as u16 };
        eocd.extend_from_slice(&count16.to_le_bytes());
        eocd.extend_from_slice(&count16.to_le_bytes());
        eocd.extend_from_slice(
            &(if cd_size >= u64::from(MAX32) {
                MAX32
            } else {
                cd_size as u32
            })
            .to_le_bytes(),
        );
        eocd.extend_from_slice(
            &(if cd_offset >= u64::from(MAX32) {
                MAX32
            } else {
                cd_offset as u32
            })
            .to_le_bytes(),
        );
        eocd.extend_from_slice(&0u16.to_le_bytes()); // commentLen
        self.write_all(&eocd)?;
        self.out.flush()?;
        Ok(self.out)
    }

    fn write_all(&mut self, bytes: &[u8]) -> Result<()> {
        if let Err(error) = self.out.write_all(bytes) {
            self.poisoned = true;
            return Err(error.into());
        }
        self.offset += bytes.len() as u64;
        Ok(())
    }

    fn ensure_usable(&self) -> Result<()> {
        if self.poisoned {
            return Err(CoreError::Io(
                "ZipWriter 已失效：此前写入或条目校验失败，拒绝继续写出".to_string(),
            ));
        }
        Ok(())
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    struct TempDirGuard(std::path::PathBuf);

    impl Drop for TempDirGuard {
        fn drop(&mut self) {
            let _ = std::fs::remove_dir_all(&self.0);
        }
    }

    #[test]
    fn dos_datetime_matches_jdk_for_a_known_instant() {
        // 1700000000000 ms + 东八区 ⇒ 2023-11-15 06:13:20 (+08:00)。
        // JDK 实测该时刻写出的 DOS 时间字段是 0x57AA（date=0x57AA? 见下）。
        let t = EntryTime {
            millis: 1_700_000_000_000,
            utc_offset_seconds: 28_800,
        };
        let dos = t.dos_datetime();
        let date = dos >> 16;
        let time = dos & 0xFFFF;
        // 2023 ⇒ year-1980 = 43；11 月；15 日
        assert_eq!(date >> 9, 43, "年份应是 2023");
        assert_eq!((date >> 5) & 0x0F, 11, "月份应是 11");
        assert_eq!(date & 0x1F, 15, "日应是 15");
        // 06:13:20 ⇒ hour=6, minute=13, second/2=10
        assert_eq!(time >> 11, 6, "小时应是 6");
        assert_eq!((time >> 5) & 0x3F, 13, "分钟应是 13");
        assert_eq!((time & 0x1F) * 2, 20, "秒应是 20");
    }

    #[test]
    fn dos_datetime_clamps_before_1980() {
        let t = EntryTime {
            millis: 0,
            utc_offset_seconds: 0,
        };
        let date = t.dos_datetime() >> 16;
        assert_eq!(date >> 9, 0, "1980 年 ⇒ 0");
        assert_eq!((date >> 5) & 0x0F, 1, "钳到 1 月");
        assert_eq!(date & 0x1F, 1, "钳到 1 日");
    }

    #[test]
    fn dos_datetime_matches_jdk_before_1980_and_after_2107() {
        let before_1980 = EntryTime {
            millis: (315_532_800 - 2) * 1000,
            utc_offset_seconds: 0,
        };
        assert_eq!(before_1980.dos_datetime(), 0x0021_0000);

        let last_representable = EntryTime {
            millis: 4_354_819_198_000,
            utc_offset_seconds: 0,
        };
        assert_eq!(last_representable.dos_datetime(), 0xFF9F_BF7D);

        let first_after_2107 = EntryTime {
            millis: 4_354_819_200_000,
            utc_offset_seconds: 0,
        };
        assert_eq!(first_after_2107.dos_datetime(), 0x0021_0000);

        let far_future = EntryTime {
            millis: i64::MAX,
            utc_offset_seconds: 0,
        };
        assert_eq!(far_future.dos_datetime(), 0x2D11_399B);
    }

    #[test]
    fn timestamp_extra_matches_jdk_outside_1980_to_2099() {
        let normal = EntryTime {
            millis: 1_700_000_000_000,
            utc_offset_seconds: 0,
        };
        assert!(normal.timestamp_extra().is_empty());

        let before_1980 = EntryTime {
            millis: 86_400_000,
            utc_offset_seconds: 0,
        };
        assert_eq!(
            before_1980.timestamp_extra(),
            vec![0x55, 0x54, 5, 0, 1, 0x80, 0x51, 0x01, 0x00]
        );

        let year_2108 = EntryTime {
            millis: 4_354_819_200_000,
            utc_offset_seconds: 0,
        };
        let extra = year_2108.timestamp_extra();
        assert_eq!(extra.len(), 36);
        assert_eq!(&extra[0..12], &[0x0A, 0, 32, 0, 0, 0, 0, 0, 1, 0, 24, 0]);
        assert_eq!(
            i64::from_le_bytes(extra[12..20].try_into().unwrap()),
            159_992_928_000_000_000
        );
        assert_eq!(
            i64::from_le_bytes(extra[20..28].try_into().unwrap()),
            i64::MIN
        );
        assert_eq!(
            i64::from_le_bytes(extra[28..36].try_into().unwrap()),
            i64::MIN
        );
    }

    #[test]
    fn zip64_and_timestamp_extras_keep_jdk_order() {
        let time = EntryTime {
            millis: 4_370_544_000_000,
            utc_offset_seconds: 0,
        };
        let mut zip = ZipWriter::new(Vec::new());
        zip.begin_entry(
            "x",
            StoredEntry {
                size: u64::from(MAX32),
                crc: 0,
            },
            time,
        )
        .unwrap();
        let local = &zip.out;
        let name_len = u16::from_le_bytes(local[26..28].try_into().unwrap()) as usize;
        let extra_len = u16::from_le_bytes(local[28..30].try_into().unwrap()) as usize;
        assert_eq!(extra_len, 20 + 36);
        let extra = &local[30 + name_len..30 + name_len + extra_len];
        assert_eq!(
            u16::from_le_bytes(extra[..2].try_into().unwrap()),
            ZIP64_EXTRA_ID
        );
        assert_eq!(
            u16::from_le_bytes(extra[20..22].try_into().unwrap()),
            EXTID_NTFS
        );

        let offset = u64::from(MAX32);
        let bytes = ZipWriter {
            out: Vec::new(),
            offset,
            central: vec![CentralRecord {
                name: b"x".to_vec(),
                entry: StoredEntry {
                    size: offset,
                    crc: 0,
                },
                dos_datetime: time.dos_datetime(),
                timestamp_extra: time.timestamp_extra(),
                offset,
            }],
            names: HashSet::new(),
            open: None,
            poisoned: false,
        }
        .finish()
        .unwrap();
        let cname_len = u16::from_le_bytes(bytes[28..30].try_into().unwrap()) as usize;
        let cextra_len = u16::from_le_bytes(bytes[30..32].try_into().unwrap()) as usize;
        assert_eq!(cextra_len, 28 + 36);
        let cextra = &bytes[46 + cname_len..46 + cname_len + cextra_len];
        assert_eq!(
            u16::from_le_bytes(cextra[..2].try_into().unwrap()),
            ZIP64_EXTRA_ID
        );
        assert_eq!(
            u16::from_le_bytes(cextra[28..30].try_into().unwrap()),
            EXTID_NTFS
        );
    }

    #[test]
    fn zip64_central_extra_only_writes_fields_whose_32_bit_slot_is_a_sentinel() {
        let size = 123u64;
        let offset = 0x1_0000_0000u64;
        let offset_only = zip64_central_extra(size, offset);
        assert_eq!(offset_only.len(), 12);
        assert_eq!(u16::from_le_bytes(offset_only[2..4].try_into().unwrap()), 8);
        assert_eq!(
            u64::from_le_bytes(offset_only[4..12].try_into().unwrap()),
            offset
        );

        let large_size = 0x1_0000_0000u64;
        let size_only = zip64_central_extra(large_size, size);
        assert_eq!(size_only.len(), 20);
        assert_eq!(u16::from_le_bytes(size_only[2..4].try_into().unwrap()), 16);
        assert_eq!(
            u64::from_le_bytes(size_only[4..12].try_into().unwrap()),
            large_size
        );
        assert_eq!(
            u64::from_le_bytes(size_only[12..20].try_into().unwrap()),
            large_size
        );
    }

    #[test]
    fn central_directory_uses_an_offset_only_zip64_extra_beyond_4gib() {
        let offset = 0x1_0000_0000u64;
        let zip = ZipWriter {
            out: Vec::new(),
            offset,
            central: vec![CentralRecord {
                name: b"001.jpg".to_vec(),
                entry: StoredEntry {
                    size: 3,
                    crc: 0x1234_5678,
                },
                dos_datetime: 0,
                timestamp_extra: Vec::new(),
                offset,
            }],
            names: HashSet::new(),
            open: None,
            poisoned: false,
        };
        let bytes = zip.finish().unwrap();
        assert_eq!(bytes[0..4], SIG_CENTRAL.to_le_bytes());
        assert_eq!(u32::from_le_bytes(bytes[20..24].try_into().unwrap()), 3);
        assert_eq!(u32::from_le_bytes(bytes[24..28].try_into().unwrap()), 3);
        assert_eq!(u32::from_le_bytes(bytes[42..46].try_into().unwrap()), MAX32);
        let name_len = u16::from_le_bytes(bytes[28..30].try_into().unwrap()) as usize;
        let extra_len = u16::from_le_bytes(bytes[30..32].try_into().unwrap()) as usize;
        assert_eq!(extra_len, 12);
        let extra = &bytes[46 + name_len..46 + name_len + extra_len];
        assert_eq!(
            u16::from_le_bytes(extra[0..2].try_into().unwrap()),
            ZIP64_EXTRA_ID
        );
        assert_eq!(u16::from_le_bytes(extra[2..4].try_into().unwrap()), 8);
        assert_eq!(u64::from_le_bytes(extra[4..12].try_into().unwrap()), offset);
    }

    #[test]
    fn eocd_keeps_the_actual_count_when_zip64_is_needed_only_by_offset() {
        let offset = 0x1_0000_0000u64;
        let zip = ZipWriter {
            out: Vec::new(),
            offset,
            central: vec![CentralRecord {
                name: b"001.jpg".to_vec(),
                entry: StoredEntry {
                    size: 3,
                    crc: 0x1234_5678,
                },
                dos_datetime: 0,
                timestamp_extra: Vec::new(),
                offset,
            }],
            names: HashSet::new(),
            open: None,
            poisoned: false,
        };
        let bytes = zip.finish().unwrap();
        let eocd = bytes.len() - 22;
        assert_eq!(
            u32::from_le_bytes(bytes[eocd..eocd + 4].try_into().unwrap()),
            SIG_EOCD
        );
        assert_eq!(
            u16::from_le_bytes(bytes[eocd + 8..eocd + 10].try_into().unwrap()),
            1
        );
        assert_eq!(
            u16::from_le_bytes(bytes[eocd + 10..eocd + 12].try_into().unwrap()),
            1,
            "Zip64 仅由偏移触发时，EOCD 条目数仍应写真实值 1"
        );
        let zip64 = bytes
            .windows(4)
            .position(|w| w == SIG_ZIP64_EOCD.to_le_bytes())
            .expect("必须写 Zip64 EOCD");
        assert_eq!(
            u64::from_le_bytes(bytes[zip64 + 32..zip64 + 40].try_into().unwrap()),
            1
        );
    }

    #[test]
    fn zip_writer_rejects_a_wrong_declared_crc() {
        let mut zip = ZipWriter::new(Vec::new());
        let time = EntryTime {
            millis: 1_700_000_000_000,
            utc_offset_seconds: 0,
        };
        zip.begin_entry("001.jpg", StoredEntry { size: 3, crc: 0 }, time)
            .unwrap();
        zip.write_data(b"abc").unwrap();
        let err = zip.end_entry().unwrap_err();
        assert!(
            err.to_string().contains("CRC"),
            "应报 CRC 不匹配，实际：{err}"
        );
    }

    #[test]
    fn zip_writer_rejects_a_name_longer_than_16_bits() {
        let long_name = "a".repeat(usize::from(u16::MAX) + 1);
        let mut zip = ZipWriter::new(Vec::new());
        let time = EntryTime {
            millis: 1_700_000_000_000,
            utc_offset_seconds: 0,
        };
        let err = zip
            .begin_entry(&long_name, StoredEntry::of(b""), time)
            .unwrap_err();
        assert!(
            err.to_string().contains("65535"),
            "应报条目名超长，实际：{err}"
        );
        assert_eq!(zip.offset(), 0, "校验失败时不能写出本地头");
    }

    #[test]
    fn zip_writer_poisoned_by_a_failed_end_entry_refuses_to_finish() {
        let time = EntryTime {
            millis: 1_700_000_000_000,
            utc_offset_seconds: 0,
        };
        let mut zip = ZipWriter::new(Vec::new());
        zip.begin_entry(
            "001.jpg",
            StoredEntry {
                size: 2,
                crc: crc32(b"A"),
            },
            time,
        )
        .unwrap();
        zip.write_data(b"A").unwrap();
        assert!(zip.end_entry().is_err());

        let err = zip.finish().unwrap_err();
        assert!(
            err.to_string().contains("失效"),
            "end_entry 失败后必须毒化写入器，实际：{err}"
        );
    }

    #[test]
    fn zip_writer_poisoned_by_a_failed_write_data_refuses_to_finish() {
        use std::io::{self, Write};

        #[derive(Debug, Default)]
        struct FailOnSecondWrite {
            calls: usize,
            bytes: Vec<u8>,
        }

        impl Write for FailOnSecondWrite {
            fn write(&mut self, buf: &[u8]) -> io::Result<usize> {
                self.calls += 1;
                if self.calls == 1 {
                    self.bytes.extend_from_slice(buf);
                    Ok(buf.len())
                } else {
                    Err(io::Error::other("写失败"))
                }
            }

            fn flush(&mut self) -> io::Result<()> {
                Ok(())
            }
        }

        let time = EntryTime {
            millis: 1_700_000_000_000,
            utc_offset_seconds: 0,
        };
        let mut sink = FailOnSecondWrite::default();
        let mut zip = ZipWriter::new(&mut sink);
        zip.begin_entry("001.jpg", StoredEntry::of(b"A"), time)
            .unwrap();
        assert!(zip.write_data(b"A").is_err());
        let err = zip.finish().unwrap_err();
        assert!(
            err.to_string().contains("失效"),
            "write_data 失败后必须毒化写入器，实际：{err}"
        );
        assert!(
            !sink
                .bytes
                .windows(4)
                .any(|w| w == SIG_CENTRAL.to_le_bytes()),
            "写数据失败后不能继续写出中央目录"
        );
    }

    #[test]
    fn an_offset_only_zip64_archive_can_be_read_by_jdk_and_python() {
        use std::fs::{self, OpenOptions};
        use std::io::{Seek, SeekFrom};
        use std::process::Command;
        use std::sync::atomic::{AtomicU64, Ordering};

        static NEXT: AtomicU64 = AtomicU64::new(0);
        let dir = std::path::Path::new(env!("CARGO_MANIFEST_DIR"))
            .join("../target/tmp")
            .join(format!(
                "pixfold-zip64-{}-{}",
                std::process::id(),
                NEXT.fetch_add(1, Ordering::Relaxed)
            ));
        fs::create_dir_all(&dir).unwrap();
        let _cleanup = TempDirGuard(dir.clone());
        let zip_path = dir.join("offset-only.zip");
        let java_path = dir.join("ReadZip64.java");

        OpenOptions::new()
            .create(true)
            .read(true)
            .write(true)
            .open(&zip_path)
            .unwrap();
        #[cfg(windows)]
        {
            let status = Command::new("fsutil")
                .args(["sparse", "setflag"])
                .arg(&zip_path)
                .status()
                .expect("fsutil 应可执行");
            assert!(status.success(), "fsutil sparse setflag 失败");
        }

        let offset = 0x1_0000_0000u64;
        let mut file = OpenOptions::new()
            .read(true)
            .write(true)
            .open(&zip_path)
            .unwrap();
        file.set_len(offset).unwrap();
        file.seek(SeekFrom::Start(offset)).unwrap();

        let mut zip = ZipWriter::new(file);
        zip.offset = offset;
        let time = EntryTime {
            millis: 1_700_000_000_000,
            utc_offset_seconds: 28_800,
        };
        zip.begin_entry("001.jpg", StoredEntry::of(b"A"), time)
            .unwrap();
        zip.write_data(b"A").unwrap();
        zip.end_entry().unwrap();
        drop(zip.finish().unwrap());

        fs::write(
            &java_path,
            r#"
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

public class ReadZip64 {
    public static void main(String[] args) throws Exception {
        try (ZipFile zip = new ZipFile(args[0])) {
            ZipEntry entry = zip.getEntry("001.jpg");
            if (entry == null) throw new AssertionError("missing entry");
            byte[] data = zip.getInputStream(entry).readAllBytes();
            if (data.length != 1 || data[0] != 'A') {
                throw new AssertionError("bad payload");
            }
        }
    }
}
"#,
        )
        .unwrap();
        let java = Command::new("java")
            .arg(&java_path)
            .arg(&zip_path)
            .output()
            .expect("java 应可执行");
        assert!(
            java.status.success(),
            "JDK ZipFile 回读失败：stdout={} stderr={}",
            String::from_utf8_lossy(&java.stdout),
            String::from_utf8_lossy(&java.stderr)
        );

        let uv_cache = dir.join("uv-cache");
        let python = run_python_check(
            "uv",
            "python3",
            "import sys, zipfile\nwith zipfile.ZipFile(sys.argv[1]) as z:\n    assert z.read('001.jpg') == b'A'\n",
            &zip_path,
            &uv_cache,
        );
        assert!(
            python.status.success(),
            "Python zipfile 回读失败：stdout={} stderr={}",
            String::from_utf8_lossy(&python.stdout),
            String::from_utf8_lossy(&python.stderr)
        );
    }

    fn run_python_check(
        uv_program: &str,
        fallback_program: &str,
        py_script: &str,
        zip_path: &std::path::Path,
        uv_cache: &std::path::Path,
    ) -> std::process::Output {
        use std::io::ErrorKind;
        use std::process::Command;

        match Command::new(uv_program)
            .args(["run", "--no-project", "python", "-c", py_script])
            .env("UV_CACHE_DIR", uv_cache)
            .arg(zip_path)
            .output()
        {
            Ok(out) => out,
            Err(err) if err.kind() == ErrorKind::NotFound => Command::new(fallback_program)
                .args(["-c", py_script])
                .arg(zip_path)
                .output()
                .unwrap_or_else(|e| {
                    panic!("{uv_program} 不存在且 {fallback_program} 不可执行：{e}")
                }),
            Err(err) => panic!("{uv_program} 执行失败：{err}"),
        }
    }

    #[test]
    fn run_python_check_falls_back_when_uv_is_missing() {
        use std::process::Command;

        let dir = std::path::Path::new(env!("CARGO_MANIFEST_DIR")).join("../target/tmp");
        let uv_cache = dir.join("uv-cache-fallback");

        #[cfg(windows)]
        let fallback = {
            let out = Command::new("uv")
                .args(["python", "find", "--no-project"])
                .env("UV_CACHE_DIR", &uv_cache)
                .output()
                .expect("Windows 宿主应可通过 uv 定位 python");
            assert!(
                out.status.success(),
                "uv python find 失败：stdout={} stderr={}",
                String::from_utf8_lossy(&out.stdout),
                String::from_utf8_lossy(&out.stderr)
            );
            String::from_utf8(out.stdout).unwrap().trim().to_string()
        };
        #[cfg(not(windows))]
        let fallback = "python3".to_string();

        let target = std::path::Path::new(env!("CARGO_MANIFEST_DIR")).join("Cargo.toml");
        let out = run_python_check(
            "pixfold-missing-uv-for-test",
            &fallback,
            "import pathlib, sys; assert pathlib.Path(sys.argv[1]).is_file()",
            &target,
            &uv_cache,
        );
        assert!(
            out.status.success(),
            "缺少 uv 时应回退到备用 python：stdout={} stderr={}",
            String::from_utf8_lossy(&out.stdout),
            String::from_utf8_lossy(&out.stderr)
        );
    }
}
