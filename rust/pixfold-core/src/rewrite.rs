//! 把已有 CBZ 里的 `ComicInfo.xml` 换掉，其余条目原样搬运。
//!
//! # 为什么是「整包重写」而不是「就地改一个条目」
//!
//! ZIP 的中央目录记录了每个条目的**偏移、大小、CRC**。替换一个条目会改变其后所有条目的
//! 偏移，因此「只改一个条目」在 ZIP 格式里不存在 —— 要么整包重写，要么尾部追加同名条目
//! （ZIP 对重名的行为未定义，阅读器取哪个不确定）。
//!
//! 代价是明确的：4.73 GiB 的包只改一行元数据，也要读写 4.73 GiB。这是格式决定的。
//!
//! # 三条兼容性契约（与 [`crate::writer`] 同源）
//!
//! 1. `ComicInfo.xml` **恒为第 0 条**；
//! 2. 所有条目 **STORED**；
//! 3. 合法 UTF-8 页条目名**逐字节保留**，不重新编号；非法 UTF-8 与 JDK `ZipInputStream` 一致地拒绝；
//!    绝对路径与含 `..` 路径分量的条目名与 Android `ZipPathValidator` 一致地拒绝。
//!
//! # 输入解析：为什么自己解而不是用 crate
//!
//! 这里只实现转写真正需要的那一小部分：顺序读本地文件头、跳过数据、必要时用 STORED
//! 的 size 直接跳过。这与 JDK `ZipInputStream` 的能力范围一致 —— Kotlin 侧本来就只走
//! 顺序读，从不看中央目录。

use crate::crc32::Crc32;
use crate::error::{CoreError, Result};
use crate::spill::{SpillSlot, SpillStore};
use crate::writer::COMIC_INFO_ENTRY;
use crate::zip::{EntryTime, StoredEntry, ZipWriter, validate_entry_path};
use std::io::{Read, Write};

/// 小于这个大小的条目留在内存里，超过就落 spill 槽位。
///
/// 数值与 Kotlin 侧 `CbzMetaRewriter.INLINE_LIMIT_BYTES` 必须一致。
pub const INLINE_LIMIT_BYTES: u64 = 8 * 1024 * 1024;

const IO_BUFFER_BYTES: usize = 64 * 1024;

/// ZIP 魔数的字节数。
const ZIP_MAGIC_BYTES: usize = 4;
/// 空 ZIP 的 EOCD 固定部分最小字节数（不含注释）。
const ZIP_EOCD_MIN_BYTES: usize = 22;
/// 中央目录项的固定头字节数。
const ZIP_CENTRAL_DIRECTORY_MIN_BYTES: usize = 46;
/// Zip64 EOCD 记录在固定大小字段之后至少还有 44 字节。
const ZIP64_EOCD_MIN_BYTES: u64 = 44;

/// 本地文件头签名。
const SIG_LOCAL: u32 = 0x0403_4b50;
/// 中央目录项签名 —— 顺序读到它就说明数据区读完了。
const SIG_CENTRAL: u32 = 0x0201_4b50;
/// EOCD 签名。
const SIG_EOCD: u32 = 0x0605_4b50;
/// Zip64 EOCD 记录签名。
const SIG_ZIP64_EOCD: u32 = 0x0606_4b50;
/// Zip64 EOCD locator 签名。
const SIG_ZIP64_LOCATOR: u32 = 0x0706_4b50;
/// 跨卷分片标记。**不认**它 —— 那说明这只是多卷包的一片，单独转写产出的是残缺包。
const SIG_SPANNED: u32 = 0x0807_4b50;
/// 加密条目的通用标志位：traditional / strong / masked header。
const ENCRYPTED_FLAGS: u16 = 0x0001 | 0x0040 | 0x2000;
/// Zip64 扩展字段的 id。
const ZIP64_EXTRA_ID: u16 = 0x0001;
/// 本地头 Zip64 extra 中 uncompressed size 与 compressed size 各占 8 字节。
const ZIP64_LOCAL_SIZES_BYTES: usize = 16;

/// 转写参数。
#[derive(Debug, Clone)]
pub struct RewriteOptions {
    /// 新写入的 `ComicInfo.xml` 文本（UTF-8）。
    pub comic_info_xml: String,
    /// 条目时间戳（毫秒）。**必须显式给定**：取系统时钟会让同一输入产出不同字节。
    pub time: EntryTime,
    /// 单条目内联上限，超过就落 spill。生产用 [`INLINE_LIMIT_BYTES`]。
    pub inline_limit: u64,
}

impl RewriteOptions {
    pub fn new(comic_info_xml: impl Into<String>, time: EntryTime) -> Self {
        Self {
            comic_info_xml: comic_info_xml.into(),
            time,
            inline_limit: INLINE_LIMIT_BYTES,
        }
    }
}

/// 转写结果。
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct RewriteStats {
    /// 写出的条目总数（含新的 ComicInfo.xml）。
    pub written_entries: usize,
}

/// 把 `input` 里的 CBZ 转写成 `out`，只把 `ComicInfo.xml` 换成新的。
///
/// # 参数
///
/// - `spill`：大条目与大小未知条目的落盘方式。传 `None` 表示「我确认不会有需要落盘的
///   条目」：遇到 DEFLATED 或超限条目会**报错**，而不是退化成爆内存。
/// - `on_entry_written`：每写完一条回调 `(已写条目数, 总条目数)`。总数恒传 `0` 表示
///   **未知** —— 顺序读要读到末尾才知道有几条，调用方据此显示不确定态进度。
///   回调返回错误时立即停止。
/// - `should_stop`：**只在条目边界**询问；返回 `Ok(true)` 取消，返回错误则原样向上传播。
///   停在条目中间会留下中央目录不完整的包。
///
/// # 错误
///
/// [`CoreError::NotAZip`] 时 `out` **一个字节都没写** —— 这是「静默清空用户内容」那个
/// 真机缺陷的防线。
pub fn rewrite_cbz<R, W, F, S>(
    input: R,
    out: W,
    options: &RewriteOptions,
    spill: Option<&dyn SpillStore>,
    mut on_entry_written: F,
    mut should_stop: S,
) -> Result<(W, RewriteStats)>
where
    R: Read,
    W: Write,
    F: FnMut(usize, usize) -> Result<()>,
    S: FnMut() -> Result<bool>,
{
    if options.time.millis <= 0 {
        return Err(CoreError::NonPositiveTime(options.time.millis));
    }

    let mut source = BufReader::new(input);

    // 探测必须在建写入器**之前**：一旦开始写，非 ZIP 输入就会静默产出一个
    // 只含 ComicInfo 的包（真机缺陷，2026-10-27）。
    let head = source.peek_magic()?;
    if !looks_like_zip(&head) {
        return Err(CoreError::NotAZip {
            head: head[..head.len().min(ZIP_MAGIC_BYTES)].to_vec(),
        });
    }
    if should_stop()? {
        return Err(CoreError::Cancelled);
    }

    let mut zip = ZipWriter::new(out);
    let mut written = 0usize;

    let xml_bytes = options.comic_info_xml.as_bytes();
    zip.begin_entry(COMIC_INFO_ENTRY, StoredEntry::of(xml_bytes), options.time)?;
    zip.write_data(xml_bytes)?;
    zip.end_entry()?;
    written += 1;
    on_entry_written(written, 0)?;

    let mut io_buffer = vec![0u8; IO_BUFFER_BYTES];
    let mut local_records: Vec<LocalEntryRecord> = Vec::new();

    loop {
        if should_stop()? {
            return Err(CoreError::Cancelled);
        }
        let Some(header) = source.next_local_header(&local_records)? else {
            break;
        };

        // 目录项（以 / 结尾）与旧 ComicInfo 整条丢弃：
        // 前者阅读器会当目录，后者会让产出包出现两个同名元数据条目。
        let dropped = header.is_directory || is_comic_info_entry(&header.name);
        let facts = if dropped {
            source.skip_data(&header, &mut io_buffer)?
        } else {
            copy_entry(
                &mut source,
                &header,
                &mut zip,
                options,
                spill,
                &mut io_buffer,
            )?
        };

        let (crc, compressed_size, uncompressed_size) = if header.flags & 0x0008 != 0 {
            // bit 3：本地头里的 crc/size 是占位值，中央目录记录的是数据描述符里的真实值。
            (facts.crc, facts.compressed_size, facts.uncompressed_size)
        } else {
            (header.crc, header.compressed_size, header.uncompressed_size)
        };
        local_records.push(LocalEntryRecord {
            offset: header.offset,
            name: header.name,
            crc,
            compressed_size,
            uncompressed_size,
        });

        if dropped {
            continue;
        }
        written += 1;
        on_entry_written(written, 0)?;
    }

    let out = zip.finish()?;
    Ok((
        out,
        RewriteStats {
            written_entries: written,
        },
    ))
}

/// 判断一个 ZIP 条目名是不是 ComicInfo.xml。
///
/// **大小写不敏感 + 忽略目录前缀**：第三方工具可能写成 `comicinfo.xml`，也可能塞进
/// 子目录。两种都必须被识别成「旧的元数据条目」并丢弃。
pub fn is_comic_info_entry(name: &str) -> bool {
    let base = name.rsplit('/').next().unwrap_or(name);
    base.eq_ignore_ascii_case(COMIC_INFO_ENTRY)
}

/// 认两种魔数：`PK\003\004`（有本地头，正常包）与 `PK\005\006`（空包）。
///
/// 空包至少要有 22 字节的 EOCD 固定头；只有 4 字节签名（或 21 字节以内的截断
/// EOCD）不能当成合法空 ZIP，否则截断输入会被静默重写成只剩 ComicInfo 的包。
///
/// **不认** `PK\007\008`（跨卷分片）：那说明这只是一个多卷包的一片。
fn looks_like_zip(head: &[u8]) -> bool {
    if head.len() < ZIP_MAGIC_BYTES {
        return false;
    }
    if head[0] != b'P' || head[1] != b'K' {
        return false;
    }
    match (head[2], head[3]) {
        (0x03, 0x04) => true,
        (0x05, 0x06) => head.len() >= ZIP_EOCD_MIN_BYTES,
        _ => false,
    }
}

/// 校验输入条目的名字：空名拒绝；绝对路径与 `..` 路径分量按 Android
/// `ZipPathValidator` 的规则拒绝，避免 Rust 实现接受 Kotlin 回退实现会拒绝的包。
fn validate_input_entry_name(name: &str) -> Result<()> {
    validate_entry_path(name)
}

/// 一个解析出来的本地文件头。
#[derive(Debug, Clone)]
struct LocalHeader {
    offset: u64,
    name: String,
    method: u16,
    flags: u16,
    crc: u32,
    compressed_size: u64,
    uncompressed_size: u64,
    is_directory: bool,
}

/// 一个条目的真实数据事实（用于带数据描述符时与中央目录对账）。
#[derive(Debug, Clone, Copy)]
struct EntryFacts {
    crc: u32,
    compressed_size: u64,
    uncompressed_size: u64,
}

/// 已顺序读过的本地条目摘要。
///
/// 中央目录在文件末尾，只有保留这些字段才能逐项对账；只留元数据，不缓存条目内容。
#[derive(Debug, Clone)]
struct LocalEntryRecord {
    offset: u64,
    name: String,
    crc: u32,
    compressed_size: u64,
    uncompressed_size: u64,
}

/// 中央目录项中需要与本地头对账的字段。
#[derive(Debug, Clone, Copy)]
struct CentralEntryFields {
    crc: u32,
    compressed_size: u64,
    uncompressed_size: u64,
    local_offset: u64,
    disk_start: u32,
}

/// EOCD 中需要校验分卷与中央目录边界的字段。
#[derive(Debug, Clone, Copy)]
struct EocdFields {
    disk: u16,
    cd_start_disk: u16,
    entries_on_disk: u16,
    total_entries: u16,
    cd_size: u32,
    cd_offset: u32,
}

/// Zip64 EOCD 记录中的实际计数字段。
#[derive(Debug, Clone, Copy)]
struct Zip64EocdFields {
    disk: u32,
    cd_start_disk: u32,
    entries_on_disk: u64,
    total_entries: u64,
    cd_size: u64,
    cd_offset: u64,
}

/// 带 4 字节回看的读取器。
///
/// 探测魔数需要「看一眼但不消费」，故自己实现 `peek` —— 比拉 `BufRead::fill_buf` 的
/// 边界处理更直接，也让「拒绝时一个字节都没读走」这件事在类型上成立。
struct BufReader<R: Read> {
    inner: R,
    buf: Vec<u8>,
    pos: usize,
    offset: u64,
}

impl<R: Read> BufReader<R> {
    fn new(inner: R) -> Self {
        Self {
            inner,
            buf: Vec::new(),
            pos: 0,
            offset: 0,
        }
    }

    fn position(&self) -> u64 {
        self.offset
    }

    /// 取前 22 个字节（不足则取到 EOF），**不**消费。
    ///
    /// 普通 ZIP 只需要前 4 字节魔数；但空 ZIP 以 EOCD 开头，必须看到完整的
    /// 22 字节固定头才能区分合法空包与只有 4 字节签名的截断文件。
    fn peek_magic(&mut self) -> Result<Vec<u8>> {
        while self.buf.len() < ZIP_EOCD_MIN_BYTES {
            let mut chunk = [0u8; ZIP_EOCD_MIN_BYTES];
            let want = ZIP_EOCD_MIN_BYTES - self.buf.len();
            let n = self.inner.read(&mut chunk[..want])?;
            if n == 0 {
                break;
            }
            self.buf.extend_from_slice(&chunk[..n]);
        }
        let n = self.buf.len().min(ZIP_EOCD_MIN_BYTES);
        Ok(self.buf[..n].to_vec())
    }

    /// 偷看接下来的 4 字节（不推进读取位置与 `offset`；到达 EOF 不足 4 字节返回 `None`）。
    fn peek_u32(&mut self) -> Result<Option<u32>> {
        let available = self.buf.len() - self.pos;
        if available < 4 {
            if self.pos > 0 {
                self.buf.drain(..self.pos);
                self.pos = 0;
            }
            while self.buf.len() < 4 {
                let mut chunk = [0u8; 4];
                let want = 4 - self.buf.len();
                let n = self.inner.read(&mut chunk[..want])?;
                if n == 0 {
                    break;
                }
                self.buf.extend_from_slice(&chunk[..n]);
            }
        }
        if self.buf.len() - self.pos < 4 {
            return Ok(None);
        }
        Ok(Some(u32_at(&self.buf, self.pos)))
    }

    fn read_exact_or_eof(&mut self, buf: &mut [u8]) -> Result<bool> {
        let mut filled = 0usize;
        while filled < buf.len() {
            // 先吃回看缓冲。
            if self.pos < self.buf.len() {
                let n = (self.buf.len() - self.pos).min(buf.len() - filled);
                buf[filled..filled + n].copy_from_slice(&self.buf[self.pos..self.pos + n]);
                self.pos += n;
                self.offset += n as u64;
                filled += n;
                continue;
            }
            let n = self.inner.read(&mut buf[filled..])?;
            if n == 0 {
                return if filled == 0 {
                    Ok(false)
                } else {
                    Err(CoreError::Io("输入在条目头中间结束".to_string()))
                };
            }
            self.offset += n as u64;
            filled += n;
        }
        Ok(true)
    }

    fn read_exact_required(&mut self, buf: &mut [u8]) -> Result<()> {
        self.read_exact_required_named(buf, "条目头或数据描述符")
    }

    fn read_exact_required_named(&mut self, buf: &mut [u8], what: &str) -> Result<()> {
        let mut filled = 0usize;
        while filled < buf.len() {
            if self.pos < self.buf.len() {
                let n = (self.buf.len() - self.pos).min(buf.len() - filled);
                buf[filled..filled + n].copy_from_slice(&self.buf[self.pos..self.pos + n]);
                self.pos += n;
                self.offset += n as u64;
                filled += n;
                continue;
            }
            let n = self.inner.read(&mut buf[filled..])?;
            if n == 0 {
                return Err(CoreError::Io(format!("输入在{what}中提前结束")));
            }
            self.offset += n as u64;
            filled += n;
        }
        Ok(())
    }

    fn read_u32(&mut self) -> Result<u32> {
        let mut b = [0u8; 4];
        self.read_exact_required(&mut b)?;
        Ok(u32::from_le_bytes(b))
    }

    fn read_u64(&mut self) -> Result<u64> {
        let mut b = [0u8; 8];
        self.read_exact_required(&mut b)?;
        Ok(u64::from_le_bytes(b))
    }

    fn read_u16(&mut self) -> Result<u16> {
        let mut b = [0u8; 2];
        self.read_exact_required(&mut b)?;
        Ok(u16::from_le_bytes(b))
    }

    fn read_u32_named(&mut self, what: &str) -> Result<u32> {
        let mut b = [0u8; 4];
        self.read_exact_required_named(&mut b, what)?;
        Ok(u32::from_le_bytes(b))
    }

    fn skip_exact(&mut self, mut remaining: u64, what: &str) -> Result<()> {
        let mut buffer = [0u8; 4096];
        while remaining > 0 {
            let want = remaining.min(buffer.len() as u64) as usize;
            self.read_exact_required_named(&mut buffer[..want], what)?;
            remaining -= want as u64;
        }
        Ok(())
    }

    /// 读下一个本地文件头；到中央目录 / EOCD 时返回 `None`。
    fn next_local_header(
        &mut self,
        local_records: &[LocalEntryRecord],
    ) -> Result<Option<LocalHeader>> {
        let offset = self.position();
        let mut sig_bytes = [0u8; 4];
        if !self.read_exact_or_eof(&mut sig_bytes)? {
            return Err(CoreError::Io(
                "输入在条目后直接结束，缺少中央目录与 EOCD".to_string(),
            ));
        }
        let sig = u32::from_le_bytes(sig_bytes);
        if sig == SIG_CENTRAL || sig == SIG_EOCD || sig == SIG_ZIP64_EOCD {
            self.finish_archive(sig, offset, local_records)?;
            return Ok(None);
        }
        if sig == SIG_SPANNED {
            return Err(CoreError::Io(
                "这是多卷 ZIP 的一片（PK\\007\\008），单独转写会产出残缺包".to_string(),
            ));
        }
        if sig != SIG_LOCAL {
            return Err(CoreError::Io(format!("未知的条目签名 0x{sig:08x}")));
        }

        let _version = self.read_u16()?;
        let flags = self.read_u16()?;
        let method = self.read_u16()?;
        let _time = self.read_u32()?;
        let crc = self.read_u32()?;
        let compressed_size = u64::from(self.read_u32()?);
        let uncompressed_size = u64::from(self.read_u32()?);
        let name_len = self.read_u16()? as usize;
        let extra_len = self.read_u16()? as usize;

        let mut name_bytes = vec![0u8; name_len];
        if name_len > 0 {
            self.read_exact_required(&mut name_bytes)?;
        }
        let mut extra = vec![0u8; extra_len];
        if extra_len > 0 {
            self.read_exact_required(&mut extra)?;
        }

        // 数据描述符（bit 3）：此时头里的 size/crc 是 0，真实值在数据之后。
        // DEFLATED 的流式写入常见这种形态。转写要靠数据后的描述符补上。
        let has_descriptor = flags & 0x0008 != 0;

        let name = String::from_utf8(name_bytes)
            .map_err(|err| CoreError::InvalidUtf8EntryName(err.into_bytes()))?;
        validate_input_entry_name(&name)?;
        let is_directory = name.ends_with('/');
        if flags & ENCRYPTED_FLAGS != 0 {
            return Err(CoreError::Io(format!(
                "条目 {name} 已加密（flags=0x{flags:04x}），不支持转写"
            )));
        }
        let (compressed_size, uncompressed_size) = if !has_descriptor
            && (compressed_size == 0xFFFF_FFFF || uncompressed_size == 0xFFFF_FFFF)
        {
            let (uncompressed, compressed) =
                read_local_zip64_sizes(&extra, compressed_size, uncompressed_size).ok_or_else(
                    || {
                        CoreError::Io(format!(
                            "条目 {name} 使用了 Zip64 扩展大小，但本地 extra 缺少有效的 Zip64 字段"
                        ))
                    },
                )?;
            (compressed, uncompressed)
        } else {
            (compressed_size, uncompressed_size)
        };

        Ok(Some(LocalHeader {
            offset,
            name,
            method,
            flags: if has_descriptor {
                flags
            } else {
                flags & !0x0008
            },
            crc,
            compressed_size,
            uncompressed_size,
            is_directory,
        }))
    }

    /// 严格读完中央目录与 EOCD，并与已读到的本地条目逐项对账。
    fn finish_archive(
        &mut self,
        first_sig: u32,
        first_sig_offset: u64,
        local_records: &[LocalEntryRecord],
    ) -> Result<()> {
        let mut central_entries = 0u64;
        let mut central_start = if first_sig == SIG_CENTRAL {
            Some(first_sig_offset)
        } else {
            None
        };
        let mut matched = vec![false; local_records.len()];
        let mut sig = first_sig;
        let mut sig_offset = first_sig_offset;
        loop {
            match sig {
                SIG_CENTRAL => {
                    if central_start.is_none() {
                        central_start = Some(sig_offset);
                    }
                    let mut rest = [0u8; ZIP_CENTRAL_DIRECTORY_MIN_BYTES - 4];
                    self.read_exact_required_named(&mut rest, "中央目录项")?;
                    let name_len = usize::from(u16::from_le_bytes([rest[24], rest[25]]));
                    let extra_len = usize::from(u16::from_le_bytes([rest[26], rest[27]]));
                    let comment_len = u64::from(u16::from_le_bytes([rest[28], rest[29]]));
                    let mut name_bytes = vec![0u8; name_len];
                    if name_len > 0 {
                        self.read_exact_required_named(&mut name_bytes, "中央目录条目名")?;
                    }
                    let mut extra = vec![0u8; extra_len];
                    if extra_len > 0 {
                        self.read_exact_required_named(&mut extra, "中央目录 extra")?;
                    }
                    self.skip_exact(comment_len, "中央目录条目 comment")?;
                    let fields = parse_central_entry_fields(&rest, &extra)?;
                    validate_central_entry(local_records, &mut matched, &name_bytes, fields)?;
                    central_entries += 1;
                    sig_offset = self.position();
                    sig = self.read_u32_named("中央目录结束记录或 EOCD")?;
                }
                SIG_ZIP64_EOCD => {
                    let central_end = sig_offset;
                    let zip64_offset = sig_offset;
                    let zip64 = self.read_zip64_eocd_after_signature()?;
                    let locator_sig = self.read_u32_named("Zip64 EOCD locator")?;
                    if locator_sig != SIG_ZIP64_LOCATOR {
                        return Err(CoreError::Io(format!(
                            "Zip64 EOCD 后缺少 locator：0x{locator_sig:08x}"
                        )));
                    }
                    let mut locator = [0u8; 16];
                    self.read_exact_required_named(&mut locator, "Zip64 EOCD locator")?;
                    let locator_disk = u32_at(&locator, 0);
                    let locator_record_offset = u64_at(&locator, 4);
                    let total_disks = u32_at(&locator, 12);
                    if locator_disk != 0 || total_disks != 1 {
                        return Err(CoreError::Io(format!(
                            "Zip64 locator 指示多卷 ZIP（disk={locator_disk}, total_disks={total_disks}），不支持转写"
                        )));
                    }
                    if locator_record_offset != zip64_offset {
                        return Err(CoreError::Io(format!(
                            "Zip64 locator 记录的 EOCD 偏移（{locator_record_offset}）与实际位置（{zip64_offset}）不一致"
                        )));
                    }
                    let eocd_sig = self.read_u32_named("EOCD")?;
                    if eocd_sig != SIG_EOCD {
                        return Err(CoreError::Io(format!(
                            "Zip64 locator 后缺少 EOCD：0x{eocd_sig:08x}"
                        )));
                    }
                    let eocd = self.read_eocd_after_signature()?;
                    let cd_start = central_start.unwrap_or(central_end);
                    self.validate_eocd_and_zip64(&eocd, &zip64, cd_start, central_end)?;
                    self.validate_archive_counts(
                        local_records.len() as u64,
                        central_entries,
                        zip64.total_entries,
                    )?;
                    self.validate_all_central_matched(&matched)?;
                    return Ok(());
                }
                SIG_EOCD => {
                    let central_end = sig_offset;
                    let eocd = self.read_eocd_after_signature()?;
                    let cd_start = central_start.unwrap_or(central_end);
                    self.validate_eocd(&eocd, cd_start, central_end)?;
                    self.validate_archive_counts(
                        local_records.len() as u64,
                        central_entries,
                        u64::from(eocd.total_entries),
                    )?;
                    self.validate_all_central_matched(&matched)?;
                    return Ok(());
                }
                SIG_SPANNED => {
                    return Err(CoreError::Io(
                        "这是多卷 ZIP 的一片（PK\\007\\008），单独转写会产出残缺包".to_string(),
                    ));
                }
                other => {
                    return Err(CoreError::Io(format!(
                        "中央目录后遇到未知的结束签名 0x{other:08x}"
                    )));
                }
            }
        }
    }

    fn read_eocd_after_signature(&mut self) -> Result<EocdFields> {
        let mut rest = [0u8; ZIP_EOCD_MIN_BYTES - 4];
        self.read_exact_required_named(&mut rest, "EOCD")?;
        let eocd = EocdFields {
            disk: u16_at(&rest, 0),
            cd_start_disk: u16_at(&rest, 2),
            entries_on_disk: u16_at(&rest, 4),
            total_entries: u16_at(&rest, 6),
            cd_size: u32_at(&rest, 8),
            cd_offset: u32_at(&rest, 12),
        };
        let comment_len = u64::from(u16::from_le_bytes([rest[16], rest[17]]));
        self.skip_exact(comment_len, "EOCD 注释")?;
        let mut trailing = [0u8; 1];
        if self.read_exact_or_eof(&mut trailing)? {
            return Err(CoreError::Io(
                "EOCD 后存在多余字节，拒绝尾随垃圾或拼接的 ZIP".to_string(),
            ));
        }
        Ok(eocd)
    }

    fn read_zip64_eocd_after_signature(&mut self) -> Result<Zip64EocdFields> {
        let record_size = self.read_u64()?;
        if record_size < ZIP64_EOCD_MIN_BYTES {
            return Err(CoreError::Io(format!(
                "Zip64 EOCD 记录过短：声明 {record_size} 字节，至少需要 {ZIP64_EOCD_MIN_BYTES} 字节"
            )));
        }
        let mut core = [0u8; ZIP64_EOCD_MIN_BYTES as usize];
        self.read_exact_required_named(&mut core, "Zip64 EOCD")?;
        let zip64 = Zip64EocdFields {
            disk: u32_at(&core, 4),
            cd_start_disk: u32_at(&core, 8),
            entries_on_disk: u64_at(&core, 12),
            total_entries: u64_at(&core, 20),
            cd_size: u64_at(&core, 28),
            cd_offset: u64_at(&core, 36),
        };
        self.skip_exact(record_size - ZIP64_EOCD_MIN_BYTES, "Zip64 EOCD 扩展字段")?;
        Ok(zip64)
    }

    fn validate_eocd(&self, eocd: &EocdFields, cd_start: u64, cd_end: u64) -> Result<()> {
        self.validate_disk_fields(
            "EOCD",
            u32::from(eocd.disk),
            u32::from(eocd.cd_start_disk),
            u64::from(eocd.entries_on_disk),
            u64::from(eocd.total_entries),
        )?;
        self.validate_central_bounds(
            "EOCD",
            cd_start,
            cd_end,
            u64::from(eocd.cd_offset),
            u64::from(eocd.cd_size),
        )
    }

    fn validate_eocd_and_zip64(
        &self,
        eocd: &EocdFields,
        zip64: &Zip64EocdFields,
        cd_start: u64,
        cd_end: u64,
    ) -> Result<()> {
        self.validate_disk_fields(
            "EOCD",
            u32::from(eocd.disk),
            u32::from(eocd.cd_start_disk),
            u64::from(eocd.entries_on_disk),
            u64::from(eocd.total_entries),
        )?;
        self.validate_disk_fields(
            "Zip64 EOCD",
            zip64.disk,
            zip64.cd_start_disk,
            zip64.entries_on_disk,
            zip64.total_entries,
        )?;
        if eocd.total_entries != u16::MAX && u64::from(eocd.total_entries) != zip64.total_entries {
            return Err(CoreError::Io(format!(
                "EOCD 条目数（{}）与 Zip64 EOCD 条目数（{}）不一致",
                eocd.total_entries, zip64.total_entries
            )));
        }
        if eocd.cd_size != u32::MAX && u64::from(eocd.cd_size) != zip64.cd_size {
            return Err(CoreError::Io(format!(
                "EOCD 中央目录大小（{}）与 Zip64 EOCD（{}）不一致",
                eocd.cd_size, zip64.cd_size
            )));
        }
        if eocd.cd_offset != u32::MAX && u64::from(eocd.cd_offset) != zip64.cd_offset {
            return Err(CoreError::Io(format!(
                "EOCD 中央目录偏移（{}）与 Zip64 EOCD（{}）不一致",
                eocd.cd_offset, zip64.cd_offset
            )));
        }
        self.validate_central_bounds(
            "Zip64 EOCD",
            cd_start,
            cd_end,
            zip64.cd_offset,
            zip64.cd_size,
        )
    }

    fn validate_disk_fields(
        &self,
        label: &str,
        disk: u32,
        cd_start_disk: u32,
        entries_on_disk: u64,
        total_entries: u64,
    ) -> Result<()> {
        if disk != 0 || cd_start_disk != 0 {
            return Err(CoreError::Io(format!(
                "{label} 指示多卷 ZIP（disk={disk}, cd_start_disk={cd_start_disk}），不支持转写"
            )));
        }
        if entries_on_disk != total_entries {
            return Err(CoreError::Io(format!(
                "{label} 本卷条目数（{entries_on_disk}）与总条目数（{total_entries}）不一致"
            )));
        }
        Ok(())
    }

    fn validate_central_bounds(
        &self,
        label: &str,
        cd_start: u64,
        cd_end: u64,
        declared_offset: u64,
        declared_size: u64,
    ) -> Result<()> {
        let actual_size = cd_end
            .checked_sub(cd_start)
            .ok_or_else(|| CoreError::Io(format!("{label} 记录的位置早于中央目录起点")))?;
        if declared_offset != cd_start {
            return Err(CoreError::Io(format!(
                "{label} 声明的中央目录偏移（{declared_offset}）与实际位置（{cd_start}）不一致"
            )));
        }
        if declared_size != actual_size {
            return Err(CoreError::Io(format!(
                "{label} 声明的中央目录大小（{declared_size}）与实际大小（{actual_size}）不一致"
            )));
        }
        Ok(())
    }

    fn validate_all_central_matched(&self, matched: &[bool]) -> Result<()> {
        if matched.iter().any(|matched| !matched) {
            return Err(CoreError::Io("中央目录未覆盖全部本地条目".to_string()));
        }
        Ok(())
    }

    fn validate_archive_counts(
        &self,
        local_entries: u64,
        central_entries: u64,
        total_entries: u64,
    ) -> Result<()> {
        if central_entries != local_entries {
            return Err(CoreError::Io(format!(
                "中央目录条目数（{central_entries}）与本地条目数（{local_entries}）不一致"
            )));
        }
        if total_entries != central_entries {
            return Err(CoreError::Io(format!(
                "EOCD 条目数（{total_entries}）与中央目录条目数（{central_entries}）不一致"
            )));
        }
        Ok(())
    }

    /// 跳过条目数据。仅用于「要丢弃的条目」（目录项、旧 ComicInfo）。
    ///
    /// 即使要丢弃，也必须像 JDK `ZipInputStream.closeEntry()` 一样读完并校验
    /// CRC / 大小 / 压缩方式，不能把损坏输入静默放过。
    fn skip_data(&mut self, header: &LocalHeader, buffer: &mut [u8]) -> Result<EntryFacts> {
        if header.flags & 0x0008 != 0 {
            // 数据描述符（bit 3）：头里的 size/crc 是 0，真实大小在数据之后。
            // 2026-12-16 真机：第三方 CBZ（Java ZipOutputStream 写的）**每个条目**都带
            // 描述符，旧 ComicInfo.xml 也是这样 —— 不能再「明确拒绝」，得把它吃掉。
            match header.method {
                8 => {
                    // DEFLATED：用 inflate 读到底 —— 解码器恰好在流结束处停下，
                    // 之后把数据描述符吃掉即可（与 copy_entry 的 DEFLATED 分支同一套路）。
                    let mut crc = Crc32::new();
                    let mut size = 0u64;
                    let mut decoder = flate2::bufread::DeflateDecoder::new(&mut *self);
                    loop {
                        let n = decoder.read(buffer)?;
                        if n == 0 {
                            break;
                        }
                        crc.update(&buffer[..n]);
                        size += n as u64;
                    }
                    let compressed_size = decoder.total_in();
                    drop(decoder);
                    let actual_crc = crc.finish();
                    let descriptor = read_data_descriptor(self, actual_crc, size, compressed_size)?;
                    validate_descriptor(
                        &header.name,
                        descriptor,
                        actual_crc,
                        size,
                        compressed_size,
                    )?;
                    return Ok(EntryFacts {
                        crc: actual_crc,
                        compressed_size,
                        uncompressed_size: size,
                    });
                }
                0 => {
                    // STORED 带描述符：没有长度只能扫描描述符签名，有误判风险 ⇒ 仍拒绝。
                    return Err(CoreError::Io(format!(
                        "要丢弃的 STORED 条目 {} 带数据描述符，无法安全跳过",
                        header.name
                    )));
                }
                _ => {
                    return Err(CoreError::UnsupportedCompression {
                        method: header.method,
                        name: header.name.clone(),
                    });
                }
            }
        }

        match header.method {
            0 => {
                let mut crc = Crc32::new();
                // JDK ZipInputStream 对 STORED 条目按未压缩大小读取并校验 CRC；
                // 合法 ZIP 中两个大小相等，畸形头不一致时也按 JDK 的语义处理。
                let mut remaining = header.uncompressed_size;
                while remaining > 0 {
                    let want = remaining.min(buffer.len() as u64) as usize;
                    if !self.read_exact_or_eof(&mut buffer[..want])? {
                        return Err(CoreError::Io("条目数据提前结束".to_string()));
                    }
                    crc.update(&buffer[..want]);
                    remaining -= want as u64;
                }
                let actual_crc = crc.finish();
                if actual_crc != header.crc {
                    return Err(CoreError::Io(format!(
                        "条目 {} 的 CRC 不匹配：声明 0x{:08x}，实际 0x{:08x}",
                        header.name, header.crc, actual_crc
                    )));
                }
                Ok(EntryFacts {
                    crc: actual_crc,
                    compressed_size: header.uncompressed_size,
                    uncompressed_size: header.uncompressed_size,
                })
            }
            8 => {
                let mut crc = Crc32::new();
                let mut size = 0u64;
                let mut decoder = flate2::bufread::DeflateDecoder::new(&mut *self);
                loop {
                    let n = decoder.read(buffer)?;
                    if n == 0 {
                        break;
                    }
                    crc.update(&buffer[..n]);
                    size += n as u64;
                }
                let compressed_size = decoder.total_in();
                drop(decoder);
                let actual_crc = crc.finish();
                if header.crc != actual_crc
                    || header.uncompressed_size != size
                    || header.compressed_size != compressed_size
                {
                    return Err(CoreError::Io(format!(
                        "要丢弃的 DEFLATED 条目 {} 的头部元数据与解压结果不一致",
                        header.name
                    )));
                }
                Ok(EntryFacts {
                    crc: actual_crc,
                    compressed_size,
                    uncompressed_size: size,
                })
            }
            _ => Err(CoreError::UnsupportedCompression {
                method: header.method,
                name: header.name.clone(),
            }),
        }
    }
}

/// 用本地头 Zip64 extra 解析哨兵字段对应的真实大小，返回
/// `(uncompressed_size, compressed_size)`。
///
/// APPNOTE 4.5.3 规定：本地头 extra 中固定按 uncompressed、compressed 顺序排列，
/// 但只包含对应 32 位字段为 `0xFFFFFFFF` 的值。JDK 在只有一个字段溢出时仍会写出
/// 两个 8 字节值，因此单 compressed 哨兵且 extra 为 16 字节时取第二个值。
fn read_local_zip64_sizes(
    extra: &[u8],
    compressed_size: u64,
    uncompressed_size: u64,
) -> Option<(u64, u64)> {
    let need_uncompressed = uncompressed_size == 0xFFFF_FFFF;
    let need_compressed = compressed_size == 0xFFFF_FFFF;
    if !need_uncompressed && !need_compressed {
        return Some((uncompressed_size, compressed_size));
    }

    let mut offset = 0usize;
    while offset + 4 <= extra.len() {
        let id = u16::from_le_bytes([extra[offset], extra[offset + 1]]);
        let len = usize::from(u16::from_le_bytes([extra[offset + 2], extra[offset + 3]]));
        let data_start = offset + 4;
        let data_end = data_start.checked_add(len)?;
        if data_end > extra.len() {
            return None;
        }
        if id == ZIP64_EXTRA_ID {
            let data = &extra[data_start..data_end];
            let uncompressed = if need_uncompressed {
                if data.len() < 8 {
                    return None;
                }
                u64::from_le_bytes(data[..8].try_into().ok()?)
            } else {
                uncompressed_size
            };
            let compressed = if need_compressed {
                if need_uncompressed {
                    if data.len() < ZIP64_LOCAL_SIZES_BYTES {
                        return None;
                    }
                    u64::from_le_bytes(data[8..16].try_into().ok()?)
                } else if data.len() == 8 {
                    u64::from_le_bytes(data[..8].try_into().ok()?)
                } else if data.len() >= ZIP64_LOCAL_SIZES_BYTES {
                    u64::from_le_bytes(data[8..16].try_into().ok()?)
                } else {
                    return None;
                }
            } else {
                compressed_size
            };
            return Some((uncompressed, compressed));
        }
        offset = data_end;
    }
    None
}

fn u16_at(bytes: &[u8], offset: usize) -> u16 {
    u16::from_le_bytes([bytes[offset], bytes[offset + 1]])
}

fn u32_at(bytes: &[u8], offset: usize) -> u32 {
    u32::from_le_bytes([
        bytes[offset],
        bytes[offset + 1],
        bytes[offset + 2],
        bytes[offset + 3],
    ])
}

fn u64_at(bytes: &[u8], offset: usize) -> u64 {
    u64::from_le_bytes([
        bytes[offset],
        bytes[offset + 1],
        bytes[offset + 2],
        bytes[offset + 3],
        bytes[offset + 4],
        bytes[offset + 5],
        bytes[offset + 6],
        bytes[offset + 7],
    ])
}

fn find_extra_field(extra: &[u8], wanted: u16) -> Option<&[u8]> {
    let mut offset = 0usize;
    while offset + 4 <= extra.len() {
        let id = u16_at(extra, offset);
        let len = usize::from(u16_at(extra, offset + 2));
        let start = offset + 4;
        let end = start.checked_add(len)?;
        if end > extra.len() {
            return None;
        }
        if id == wanted {
            return Some(&extra[start..end]);
        }
        offset = end;
    }
    None
}

fn take_u64_le(data: &[u8], pos: &mut usize, what: &str) -> Result<u64> {
    let end = pos
        .checked_add(8)
        .ok_or_else(|| CoreError::Io(format!("中央目录项 Zip64 extra 缺少{what}")))?;
    if end > data.len() {
        return Err(CoreError::Io(format!("中央目录项 Zip64 extra 缺少{what}")));
    }
    let value = u64_at(data, *pos);
    *pos = end;
    Ok(value)
}

fn take_u32_le(data: &[u8], pos: &mut usize, what: &str) -> Result<u32> {
    let end = pos
        .checked_add(4)
        .ok_or_else(|| CoreError::Io(format!("中央目录项 Zip64 extra 缺少{what}")))?;
    if end > data.len() {
        return Err(CoreError::Io(format!("中央目录项 Zip64 extra 缺少{what}")));
    }
    let value = u32_at(data, *pos);
    *pos = end;
    Ok(value)
}

fn parse_central_entry_fields(rest: &[u8], extra: &[u8]) -> Result<CentralEntryFields> {
    let crc = u32_at(rest, 12);
    let compressed_size32 = u32_at(rest, 16);
    let uncompressed_size32 = u32_at(rest, 20);
    let disk_start16 = u16_at(rest, 30);
    let local_offset32 = u32_at(rest, 38);

    let mut compressed_size = u64::from(compressed_size32);
    let mut uncompressed_size = u64::from(uncompressed_size32);
    let mut local_offset = u64::from(local_offset32);
    let mut disk_start = u32::from(disk_start16);

    let need_u = uncompressed_size32 == u32::MAX;
    let need_c = compressed_size32 == u32::MAX;
    let need_o = local_offset32 == u32::MAX;
    let need_d = disk_start16 == u16::MAX;

    if need_u || need_c || need_o || need_d {
        let data = find_extra_field(extra, ZIP64_EXTRA_ID).ok_or_else(|| {
            CoreError::Io(
                "中央目录项使用了 Zip64 字段，但 extra 缺少有效的 0x0001 字段".to_string(),
            )
        })?;
        let strict_len = (if need_u { 8 } else { 0 })
            + (if need_c { 8 } else { 0 })
            + (if need_o { 8 } else { 0 })
            + (if need_d { 4 } else { 0 });

        let mut handled_legacy = false;
        if data.len() > strict_len {
            if (!need_u || !need_c) && need_o && (data.len() == 24 || data.len() == 28) {
                let cand_u = u64_at(data, 0);
                let cand_c = u64_at(data, 8);
                let cand_o = u64_at(data, 16);
                if (!need_u && cand_u != u64::from(uncompressed_size32))
                    || (!need_c && cand_c != u64::from(compressed_size32))
                {
                    return Err(CoreError::Io(
                        "中央目录项 Zip64 extra 与 32 位大小字段不一致".to_string(),
                    ));
                }
                let cand_d = if need_d {
                    if data.len() != 28 {
                        return Err(CoreError::Io(
                            "中央目录项 Zip64 extra 缺少分卷号".to_string(),
                        ));
                    }
                    u32_at(data, 24)
                } else if data.len() == 28 {
                    let d = u32_at(data, 24);
                    if d != u32::from(disk_start16) {
                        return Err(CoreError::Io(
                            "中央目录项 Zip64 extra 与 16 位分卷号不一致".to_string(),
                        ));
                    }
                    d
                } else {
                    u32::from(disk_start16)
                };
                uncompressed_size = cand_u;
                compressed_size = cand_c;
                local_offset = cand_o;
                disk_start = cand_d;
                handled_legacy = true;
            } else if !need_u && need_c && !need_o && !need_d && data.len() == 16 {
                let cand_u = u64_at(data, 0);
                if cand_u != u64::from(uncompressed_size32) {
                    return Err(CoreError::Io(
                        "中央目录项 Zip64 extra 与 32 位未压缩大小不一致".to_string(),
                    ));
                }
                compressed_size = u64_at(data, 8);
                handled_legacy = true;
            }
        }

        if !handled_legacy {
            let mut pos = 0usize;
            if need_u {
                uncompressed_size = take_u64_le(data, &mut pos, "未压缩大小")?;
            }
            if need_c {
                compressed_size = take_u64_le(data, &mut pos, "压缩大小")?;
            }
            if need_o {
                local_offset = take_u64_le(data, &mut pos, "本地头偏移")?;
            }
            if need_d {
                disk_start = take_u32_le(data, &mut pos, "分卷号")?;
            }
        }
    }

    Ok(CentralEntryFields {
        crc,
        compressed_size,
        uncompressed_size,
        local_offset,
        disk_start,
    })
}

fn validate_central_entry(
    local_records: &[LocalEntryRecord],
    matched: &mut [bool],
    name_bytes: &[u8],
    fields: CentralEntryFields,
) -> Result<()> {
    let central_name = String::from_utf8_lossy(name_bytes);
    if fields.disk_start != 0 {
        return Err(CoreError::Io(format!(
            "中央目录条目 {central_name} 的分卷号非零（{}）",
            fields.disk_start
        )));
    }
    let Ok(index) =
        local_records.binary_search_by_key(&fields.local_offset, |record| record.offset)
    else {
        return Err(CoreError::Io(format!(
            "中央目录条目 {central_name} 的本地头偏移（{}）找不到对应本地条目",
            fields.local_offset
        )));
    };
    if matched[index] {
        return Err(CoreError::Io(format!(
            "中央目录重复引用了本地头偏移 {}",
            fields.local_offset
        )));
    }
    let local = &local_records[index];
    if name_bytes != local.name.as_bytes() {
        return Err(CoreError::Io(format!(
            "中央目录条目名（{central_name}）与本地头（{}）不一致",
            local.name
        )));
    }
    if fields.crc != local.crc
        || fields.compressed_size != local.compressed_size
        || fields.uncompressed_size != local.uncompressed_size
    {
        return Err(CoreError::Io(format!(
            "中央目录条目 {} 的 CRC 或大小与本地头不一致",
            local.name
        )));
    }
    matched[index] = true;
    Ok(())
}

/// 搬运一个条目：STORED 且大小已知时直通流式透传，否则按需落 spill。
fn copy_entry<W: Write, R: Read>(
    source: &mut BufReader<R>,
    header: &LocalHeader,
    zip: &mut ZipWriter<W>,
    options: &RewriteOptions,
    spill: Option<&dyn SpillStore>,
    buffer: &mut [u8],
) -> Result<EntryFacts> {
    if header.method == 0 && header.flags & 0x0008 != 0 {
        return Err(CoreError::Io(format!(
            "STORED 条目 {} 带数据描述符，无法确定安全的数据边界",
            header.name
        )));
    }

    // 直通：STORED + 头里给了非负 size 与 crc ⇒ 直接流式拷贝，
    // 不分配整条目缓冲也不建 spill 文件。
    if header.method == 0 && header.flags & 0x0008 == 0 {
        zip.begin_entry(
            &header.name,
            StoredEntry {
                size: header.uncompressed_size,
                crc: header.crc,
            },
            options.time,
        )?;
        // 与 JDK ZipInputStream 对齐：STORED 的长度以未压缩大小为准。
        let mut remaining = header.uncompressed_size;
        while remaining > 0 {
            let want = remaining.min(buffer.len() as u64) as usize;
            if !source.read_exact_or_eof(&mut buffer[..want])? {
                return Err(CoreError::Io("条目数据提前结束".to_string()));
            }
            zip.write_data(&buffer[..want])?;
            remaining -= want as u64;
        }
        zip.end_entry()?;
        return Ok(EntryFacts {
            crc: header.crc,
            compressed_size: header.uncompressed_size,
            uncompressed_size: header.uncompressed_size,
        });
    }

    // 大小未知（DEFLATED 的 ZipInputStream 给 -1）时，落盘是唯一安全选择 ——
    // 不能先把未知大小的东西读进内存再判断，那正是 OOM 的触发方式。
    if header.flags & 0x0008 != 0 && spill.is_none() {
        return Err(CoreError::SizeUnknown {
            name: header.name.clone(),
        });
    }

    // 其余情况：读到内存，超过内联上限就转到 spill。
    //
    // DEFLATED（method == 8）必须解压：ZipInputStream 读的是解压后的字节，Kotlin 版与
    // 它等价 —— 不解压就会把压缩流当内容原样写进 STORED 条目。
    let deflated = header.method == 8;
    if !deflated && header.method != 0 {
        return Err(CoreError::UnsupportedCompression {
            method: header.method,
            name: header.name.clone(),
        });
    }

    let mut memory: Vec<u8> = Vec::new();
    let mut slot: Option<Box<dyn SpillSlot + '_>> = None;
    let mut crc = Crc32::new();
    let mut size = 0u64;

    let result = (|| -> Result<EntryFacts> {
        let mut actual_compressed_size = None;
        if deflated {
            // `flate2::bufread::DeflateDecoder` 只 `consume` 它真正用掉的字节 —— 流结束后
            // 剩下的（数据描述符 / 下一条目的头）仍在 `source` 的缓冲里，可以接着解析。
            let mut decoder = flate2::bufread::DeflateDecoder::new(&mut *source);
            loop {
                let n = decoder.read(buffer)?;
                if n == 0 {
                    break;
                }
                absorb(
                    &buffer[..n],
                    &mut crc,
                    &mut size,
                    &mut memory,
                    &mut slot,
                    spill,
                    options,
                    &header.name,
                )?;
            }
            actual_compressed_size = Some(decoder.total_in());
            drop(decoder);
        } else {
            loop {
                let n = source.read_some(buffer)?;
                if n == 0 {
                    break;
                }
                absorb(
                    &buffer[..n],
                    &mut crc,
                    &mut size,
                    &mut memory,
                    &mut slot,
                    spill,
                    options,
                    &header.name,
                )?;
            }
        }

        // 带 bit 3 的条目在数据之后有一段数据描述符（可选签名 0x08074b50 + crc + csize + usize）。
        // 解析并核对内容，不把描述符里的值原样当成事实。
        let (entry_crc, entry_compressed_size) = if header.flags & 0x0008 != 0 {
            let compressed_size = actual_compressed_size.ok_or_else(|| {
                CoreError::Io(format!(
                    "条目 {} 带数据描述符但没有经过解压路径",
                    header.name
                ))
            })?;
            let actual_crc = crc.finish();
            let descriptor = read_data_descriptor(source, actual_crc, size, compressed_size)?;
            validate_descriptor(&header.name, descriptor, actual_crc, size, compressed_size)?;
            (actual_crc, compressed_size)
        } else if deflated {
            let actual_compressed = actual_compressed_size.ok_or_else(|| {
                CoreError::Io(format!(
                    "条目 {} 的 DEFLATED 路径缺少解码器结果",
                    header.name
                ))
            })?;
            if header.crc != crc.finish()
                || header.uncompressed_size != size
                || header.compressed_size != actual_compressed
            {
                return Err(CoreError::Io(format!(
                    "DEFLATED 条目 {} 的头部元数据与解压结果不一致",
                    header.name
                )));
            }
            (crc.finish(), actual_compressed)
        } else {
            (crc.finish(), size)
        };

        zip.begin_entry(
            &header.name,
            StoredEntry {
                size,
                crc: entry_crc,
            },
            options.time,
        )?;
        match slot.as_mut() {
            Some(s) => {
                s.finish_write()?;
                loop {
                    let n = s.read(buffer)?;
                    if n == 0 {
                        break;
                    }
                    zip.write_data(&buffer[..n])?;
                }
            }
            None => zip.write_data(&memory)?,
        }
        zip.end_entry()?;
        Ok(EntryFacts {
            crc: entry_crc,
            compressed_size: entry_compressed_size,
            uncompressed_size: size,
        })
    })();

    // 失败路径也必须清掉临时资源 —— 清理者不能把原始错误盖掉，故忽略其结果。
    if let Some(s) = slot.as_mut() {
        s.discard();
    }
    result
}

/// 把一块数据收进「内存或 spill 槽位」。
///
/// 与 [copy_entry] 的两条读取路径（DEFLATED 解压 / STORED 直读）共用，免得两边漂移。
#[allow(clippy::too_many_arguments)]
fn absorb<'a>(
    chunk: &[u8],
    crc: &mut Crc32,
    size: &mut u64,
    memory: &mut Vec<u8>,
    slot: &mut Option<Box<dyn SpillSlot + 'a>>,
    spill: Option<&'a dyn SpillStore>,
    options: &RewriteOptions,
    name: &str,
) -> Result<()> {
    crc.update(chunk);
    *size += chunk.len() as u64;
    match slot.as_mut() {
        Some(s) => s.write(chunk)?,
        None => {
            if *size > options.inline_limit {
                let store = spill.ok_or_else(|| CoreError::EntryTooLarge {
                    name: name.to_string(),
                    size: *size,
                    limit: options.inline_limit,
                })?;
                let mut s = store.create().ok_or_else(|| CoreError::EntryTooLarge {
                    name: name.to_string(),
                    size: *size,
                    limit: options.inline_limit,
                })?;
                // 把已经攒下的部分倒过去，再接着写这一块。
                if let Err(err) = s.write(memory) {
                    s.discard();
                    return Err(err);
                }
                memory.clear();
                memory.shrink_to_fit();
                if let Err(err) = s.write(chunk) {
                    s.discard();
                    return Err(err);
                }
                *slot = Some(s);
            } else {
                memory.extend_from_slice(chunk);
            }
        }
    }
    Ok(())
}

/// 一个数据描述符（32 位或 Zip64）。
#[derive(Debug, Clone, Copy)]
struct DataDescriptor {
    crc: u32,
    compressed_size: u64,
    uncompressed_size: u64,
}

/// Zip64 数据描述符阈值与 JDK `ZipOutputStream.writeEXT` 一致：
/// 任一大小达到 `0xFFFFFFFF` 时，csize / usize 都用 8 字节。
fn uses_zip64_descriptor(compressed_size: u64, uncompressed_size: u64) -> bool {
    compressed_size >= u64::from(u32::MAX) || uncompressed_size >= u64::from(u32::MAX)
}

/// 读取数据描述符（bit 3 的条目在数据之后）。
///
/// 格式：可选签名 `0x08074b50` + crc(4) + csize + usize；
/// 非 Zip64 时两个大小各 4 字节，Zip64 时各 8 字节。
///
/// 宽度不能由 version / extra 猜：JDK 会因条目数、cd_offset 超 4 GiB 给小条目写
/// version=45 + 32 位描述符，也会给强制 Zip64 的小条目写 64 位描述符。先按 32 位读
/// 8 字节，对不上再把同一 8 字节当作 csize64（低/高 4 字节）补读 usize64。这样无需
/// 回退流位置，也不会多读下一条目的字节。实际大小达到 32 位哨兵时只可能命中 64 位。
///
/// 无签名描述符的 CRC 恰好等于 `0x08074b50` 时，单凭字节流无法判断首字段是签名还是 CRC；
/// JDK `ZipInputStream.readEnd` 也按签名解释，Kotlin 回退路径无法规避。这里保持同一边界，
/// 不为该极端输入制造 Rust 与 Kotlin 的行为分叉。
fn read_data_descriptor<R: Read>(
    source: &mut BufReader<R>,
    expected_crc: u32,
    expected_uncompressed_size: u64,
    expected_compressed_size: u64,
) -> Result<DataDescriptor> {
    let first = source.read_u32()?;
    let signed = first == 0x0807_4b50;
    let crc = if signed { source.read_u32()? } else { first };

    let first_size_word = source.read_u32()?;
    let second_size_word = source.read_u32()?;
    let narrow = DataDescriptor {
        crc,
        compressed_size: u64::from(first_size_word),
        uncompressed_size: u64::from(second_size_word),
    };
    if !uses_zip64_descriptor(expected_compressed_size, expected_uncompressed_size)
        && descriptor_matches(
            narrow,
            expected_crc,
            expected_uncompressed_size,
            expected_compressed_size,
        )
    {
        // 当未压缩大小为 0 时，64 位 Zip64 描述符中 csize64 的高 32 位也是 0，
        // 会与 32 位窄描述符的 (csize32, usize32=0) 发生值碰撞；此时紧随合法窄描述符的
        // 应是下一个 ZIP 记录签名（PK..），绝不会是 0x00000000（64 位 usize64 的低 4 字节）。
        if expected_uncompressed_size != 0 || source.peek_u32()? != Some(0) {
            return Ok(narrow);
        }
    }

    let uncompressed_low = source.read_u32()?;
    let uncompressed_high = source.read_u32()?;
    Ok(DataDescriptor {
        crc,
        compressed_size: (u64::from(second_size_word) << 32) | u64::from(first_size_word),
        uncompressed_size: (u64::from(uncompressed_high) << 32) | u64::from(uncompressed_low),
    })
}

fn validate_descriptor(
    name: &str,
    descriptor: DataDescriptor,
    crc: u32,
    size: u64,
    compressed_size: u64,
) -> Result<()> {
    if !descriptor_matches(descriptor, crc, size, compressed_size) {
        return Err(CoreError::Io(format!(
            "条目 {name} 的数据描述符与内容不一致"
        )));
    }
    Ok(())
}

fn descriptor_matches(
    descriptor: DataDescriptor,
    crc: u32,
    uncompressed_size: u64,
    compressed_size: u64,
) -> bool {
    descriptor.crc == crc
        && descriptor.uncompressed_size == uncompressed_size
        && descriptor.compressed_size == compressed_size
}

impl<R: Read> std::io::Read for BufReader<R> {
    fn read(&mut self, buf: &mut [u8]) -> std::io::Result<usize> {
        self.read_some(buf)
            .map_err(|e| std::io::Error::other(e.to_string()))
    }
}

impl<R: Read> std::io::BufRead for BufReader<R> {
    fn fill_buf(&mut self) -> std::io::Result<&[u8]> {
        if self.pos >= self.buf.len() {
            self.buf.clear();
            self.pos = 0;
            let mut tmp = vec![0u8; 64 * 1024];
            let n = self.inner.read(&mut tmp)?;
            tmp.truncate(n);
            self.buf = tmp;
        }
        Ok(&self.buf[self.pos..])
    }

    fn consume(&mut self, amt: usize) {
        self.pos += amt;
        self.offset += amt as u64;
    }
}

impl<R: Read> BufReader<R> {
    /// 读一块数据（不保证填满）。返回 `0` 表示本条目读完。
    fn read_some(&mut self, buf: &mut [u8]) -> Result<usize> {
        if self.pos < self.buf.len() {
            let n = (self.buf.len() - self.pos).min(buf.len());
            buf[..n].copy_from_slice(&self.buf[self.pos..self.pos + n]);
            self.pos += n;
            self.offset += n as u64;
            return Ok(n);
        }
        let n = self.inner.read(buf)?;
        self.offset += n as u64;
        Ok(n)
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::io::Cursor;

    fn descriptor_bytes(
        signed: bool,
        zip64: bool,
        crc: u32,
        compressed_size: u64,
        uncompressed_size: u64,
    ) -> Vec<u8> {
        let mut bytes = Vec::new();
        if signed {
            bytes.extend_from_slice(&0x0807_4b50u32.to_le_bytes());
        }
        bytes.extend_from_slice(&crc.to_le_bytes());
        if zip64 {
            bytes.extend_from_slice(&compressed_size.to_le_bytes());
            bytes.extend_from_slice(&uncompressed_size.to_le_bytes());
        } else {
            bytes.extend_from_slice(&(compressed_size as u32).to_le_bytes());
            bytes.extend_from_slice(&(uncompressed_size as u32).to_le_bytes());
        }
        bytes
    }

    #[test]
    fn reads_a_signed_zip64_data_descriptor() {
        let bytes = descriptor_bytes(true, true, 0x1122_3344, 0x1_0000_0005, 0x2_0000_0007);
        let mut source = BufReader::new(Cursor::new(bytes));
        let descriptor =
            read_data_descriptor(&mut source, 0x1122_3344, 0x2_0000_0007, 0x1_0000_0005).unwrap();
        assert_eq!(descriptor.crc, 0x1122_3344);
        assert_eq!(descriptor.compressed_size, 0x1_0000_0005);
        assert_eq!(descriptor.uncompressed_size, 0x2_0000_0007);
    }

    #[test]
    fn reads_an_unsigned_zip64_data_descriptor() {
        let bytes = descriptor_bytes(false, true, 0x5566_7788, 0x3_0000_0009, 0x4_0000_000B);
        let mut source = BufReader::new(Cursor::new(bytes));
        let descriptor =
            read_data_descriptor(&mut source, 0x5566_7788, 0x4_0000_000B, 0x3_0000_0009).unwrap();
        assert_eq!(descriptor.crc, 0x5566_7788);
        assert_eq!(descriptor.compressed_size, 0x3_0000_0009);
        assert_eq!(descriptor.uncompressed_size, 0x4_0000_000B);
    }

    #[test]
    fn rejects_a_truncated_zip64_data_descriptor() {
        let bytes = descriptor_bytes(true, true, 0x1122_3344, 0x1_0000_0005, 0x2_0000_0007);
        let mut source = BufReader::new(Cursor::new(bytes[..23].to_vec()));
        let err = read_data_descriptor(&mut source, 0x1122_3344, 0x2_0000_0007, 0x1_0000_0005)
            .unwrap_err();
        assert!(
            err.to_string().contains("结束"),
            "应报描述符截断，实际：{err}"
        );
    }

    #[test]
    fn reads_narrow_descriptors_without_consuming_following_bytes() {
        for signed in [false, true] {
            let mut bytes = descriptor_bytes(signed, false, 0x1122_3344, 0x1234, 0x5678);
            bytes.extend_from_slice(b"NEXT");
            let mut source = BufReader::new(Cursor::new(bytes));
            let descriptor =
                read_data_descriptor(&mut source, 0x1122_3344, 0x5678, 0x1234).unwrap();
            assert_eq!(descriptor.crc, 0x1122_3344);
            assert_eq!(descriptor.compressed_size, 0x1234);
            assert_eq!(descriptor.uncompressed_size, 0x5678);
            let mut rest = [0u8; 4];
            assert!(source.read_exact_or_eof(&mut rest).unwrap());
            assert_eq!(&rest, b"NEXT", "signed={signed}");
        }
    }

    #[test]
    fn selects_zip64_descriptors_at_or_above_the_32_bit_sentinel() {
        assert!(!uses_zip64_descriptor(0xFFFF_FFFE, 0xFFFF_FFFE));
        assert!(uses_zip64_descriptor(0xFFFF_FFFF, 0));
        assert!(uses_zip64_descriptor(0, 0xFFFF_FFFF));
        assert!(uses_zip64_descriptor(0x1_0000_0000, 0));
    }

    #[test]
    fn reads_local_zip64_sizes_after_another_extra_field() {
        let mut extra = vec![0x55, 0x54, 5, 0, 1, 0, 0, 0, 0];
        extra.extend_from_slice(&ZIP64_EXTRA_ID.to_le_bytes());
        extra.extend_from_slice(&16u16.to_le_bytes());
        extra.extend_from_slice(&1234u64.to_le_bytes());
        extra.extend_from_slice(&56u64.to_le_bytes());

        assert_eq!(
            read_local_zip64_sizes(&extra, 0xFFFF_FFFF, 0xFFFF_FFFF),
            Some((1234, 56))
        );
    }

    #[test]
    fn rejects_local_zip64_extra_missing_compressed_size_when_both_are_sentinels() {
        let mut extra = Vec::new();
        extra.extend_from_slice(&ZIP64_EXTRA_ID.to_le_bytes());
        extra.extend_from_slice(&8u16.to_le_bytes());
        extra.extend_from_slice(&1234u64.to_le_bytes());

        assert_eq!(
            read_local_zip64_sizes(&extra, 0xFFFF_FFFF, 0xFFFF_FFFF),
            None
        );
    }

    fn local_header_with_extra(
        compressed_size: u32,
        uncompressed_size: u32,
        extra: &[u8],
    ) -> Vec<u8> {
        let name = b"001.jpg";
        let mut bytes = Vec::new();
        bytes.extend_from_slice(&SIG_LOCAL.to_le_bytes());
        bytes.extend_from_slice(&45u16.to_le_bytes());
        bytes.extend_from_slice(&0u16.to_le_bytes());
        bytes.extend_from_slice(&0u16.to_le_bytes());
        bytes.extend_from_slice(&0u32.to_le_bytes());
        bytes.extend_from_slice(&0u32.to_le_bytes());
        bytes.extend_from_slice(&compressed_size.to_le_bytes());
        bytes.extend_from_slice(&uncompressed_size.to_le_bytes());
        bytes.extend_from_slice(&(name.len() as u16).to_le_bytes());
        bytes.extend_from_slice(&(extra.len() as u16).to_le_bytes());
        bytes.extend_from_slice(name);
        bytes.extend_from_slice(extra);
        bytes
    }

    #[test]
    fn reads_local_zip64_uncompressed_size_when_only_it_is_a_sentinel() {
        let mut extra = Vec::new();
        extra.extend_from_slice(&ZIP64_EXTRA_ID.to_le_bytes());
        extra.extend_from_slice(&8u16.to_le_bytes());
        extra.extend_from_slice(&0x1_0000_0000u64.to_le_bytes());
        let bytes = local_header_with_extra(77, 0xFFFF_FFFF, &extra);
        let mut source = BufReader::new(Cursor::new(bytes));

        let header = source.next_local_header(&[]).unwrap().unwrap();
        assert_eq!(header.compressed_size, 77);
        assert_eq!(header.uncompressed_size, 0x1_0000_0000);
    }

    #[test]
    fn reads_local_zip64_compressed_size_when_only_it_is_a_sentinel() {
        let mut extra = Vec::new();
        extra.extend_from_slice(&ZIP64_EXTRA_ID.to_le_bytes());
        extra.extend_from_slice(&8u16.to_le_bytes());
        extra.extend_from_slice(&0x1_0000_0005u64.to_le_bytes());
        let bytes = local_header_with_extra(0xFFFF_FFFF, 77, &extra);
        let mut source = BufReader::new(Cursor::new(bytes));

        let header = source.next_local_header(&[]).unwrap().unwrap();
        assert_eq!(header.compressed_size, 0x1_0000_0005);
        assert_eq!(header.uncompressed_size, 77);
    }

    #[test]
    fn disambiguates_zero_byte_deflated_zip64_and_narrow_descriptors_without_consuming_next_sig() {
        // 0 字节 DEFLATED 条目（compressed_size=2, uncompressed_size=0, crc=0）：
        // 64 位描述符的前两个 u32 为 (2, 0)，与 32 位窄描述符完全一致；必须靠后续字节区分，
        // 且两种情形下紧随其后的下一记录签名（PK\x03\x04 / PK\x01\x02）都不得被误吞。
        for signed in [false, true] {
            for zip64 in [false, true] {
                for next_sig in [SIG_LOCAL, SIG_CENTRAL] {
                    let mut bytes = descriptor_bytes(signed, zip64, 0, 2, 0);
                    bytes.extend_from_slice(&next_sig.to_le_bytes());
                    let mut source = BufReader::new(Cursor::new(bytes));
                    let descriptor = read_data_descriptor(&mut source, 0, 0, 2).unwrap();
                    assert_eq!(descriptor.crc, 0);
                    assert_eq!(descriptor.compressed_size, 2);
                    assert_eq!(descriptor.uncompressed_size, 0);
                    assert_eq!(
                        source.read_u32().unwrap(),
                        next_sig,
                        "signed={signed} zip64={zip64} 后续签名必须完整保留"
                    );
                }
            }
        }
    }
}
