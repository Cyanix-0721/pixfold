//! 把一卷的内容写成 CBZ。
//!
//! # 与 Kotlin 侧 `CbzWriter` 的对应关系
//!
//! | Kotlin | 这里 |
//! |---|---|
//! | `CbzWriter.write(xml, List<CbzEntry>, out, t)` | [`write_cbz_in_memory`] |
//! | `CbzWriter.writeStreaming(xml, pages, source, out, t, cb)` | [`write_cbz`] |
//!
//! 两者共用同一个内核：[`write_cbz`]。内存版只是把「按 id 开流」实现成
//! 「从内存切片开流」—— 刻意不写第二套写入逻辑，否则两条路径的字节迟早会分叉。
//!
//! # 单趟 / 两趟
//!
//! STORED 要求写入前已知 size 与 CRC，但**不必**把内容留在内存里。这里的策略与
//! Kotlin 版逐条一致：
//!
//! - 页 ≤ [`SINGLE_PASS_LIMIT_BYTES`]：读一遍，边读边算 CRC 与长度，同时攒进缓冲，
//!   读完直接写出 —— 只开 **1** 次流；
//! - 页 > 上限：第一遍只算 CRC 与长度（边读过丢），第二遍重新开流边读边写 ——
//!   **2** 次流。
//!
//! `CbzStreamingTest` 用「按 itemId 计开流次数」的夹具钉着这两条（≤ 8 MiB 必须 1 次、
//! > 8 MiB 必须 2 次），所以这个策略是**被断言的行为**，不是实现细节。

use crate::crc32::Crc32;
use crate::error::{CoreError, Result};
use crate::zip::{EntryTime, StoredEntry, ZipWriter, validate_entry_name};
use std::collections::HashSet;
use std::io::{Read, Write};

/// 元数据条目的固定名（ComicInfo 标准约定，大小写敏感）。
pub const COMIC_INFO_ENTRY: &str = "ComicInfo.xml";

/// 单趟有界缓冲的严格上限（8 MiB）。
///
/// ≤ 此值单趟算 CRC 并直写；超过则回退两趟流式读取，守住 256 MB 堆护栏。
/// 数值与 Kotlin 侧 `CbzWriter.SINGLE_PASS_LIMIT_BYTES` 必须一致。
pub const SINGLE_PASS_LIMIT_BYTES: u64 = 8 * 1024 * 1024;

/// 读缓冲大小。64 KiB 是流式 IO 的常见折中。
const IO_BUFFER_BYTES: usize = 64 * 1024;

/// 计划里的一个图片条目。
///
/// `item_id` 用于向调用方要字节，`file_name` 是**归档内**文件名 —— 命名规则（补零位数、
/// 扩展名）由 Kotlin 侧 `renumberPages` 决定，这里只照抄。
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct CbzPage {
    pub item_id: String,
    pub file_name: String,
}

impl CbzPage {
    pub fn new(item_id: impl Into<String>, file_name: impl Into<String>) -> Self {
        Self {
            item_id: item_id.into(),
            file_name: file_name.into(),
        }
    }
}

/// 打开某一页字节的方式。
///
/// 返回 `None` 表示**取不到**（文件被移走、授权失效、读取失败）—— 这是正常业务分支，
/// 不是异常。与 Kotlin 侧 `PageByteSource.openFor` 同语义。
///
/// 实现必须能对同一 `item_id` **重复打开**（STORED 天然可能要读两遍）且无副作用。
pub type PageOpener<'a> = &'a mut dyn FnMut(&str) -> Option<Box<dyn Read + 'a>>;

/// 把一卷写成 CBZ 字节（流式版，生产路径）。
///
/// # 参数
///
/// - `open`：按 item id 开流。**本函数负责关闭**它开出来的每个流（`Box` 掉落即关）。
/// - `on_page_written`：每写完一页回调 `(已完成页数, 总页数)`。**放在条目真正写完之后**，
///   提前报会让进度条跑到实际写入前面；回调返回错误时立即停止后续页面。
/// - `single_pass_limit`：单趟缓冲上限，生产传 [`SINGLE_PASS_LIMIT_BYTES`]。
///
/// # 错误
///
/// 某一页在**写入阶段**打不开 ⇒ [`CoreError::PageUnavailable`]。此时输出流里已有不完整
/// 字节，调用方应当丢弃产物（Kotlin 侧 `CbzOutputSink.discardFor` 就是干这个的）。
/// 页面回调自身返回的错误也会原样向上传播。
pub fn write_cbz<W, F>(
    out: W,
    comic_info_xml: &str,
    pages: &[CbzPage],
    open: PageOpener<'_>,
    time: EntryTime,
    single_pass_limit: u64,
    mut on_page_written: F,
) -> Result<W>
where
    W: Write,
    F: FnMut(usize, usize) -> Result<()>,
{
    if time.millis <= 0 {
        return Err(CoreError::NonPositiveTime(time.millis));
    }
    let mut names = HashSet::new();
    names.insert(COMIC_INFO_ENTRY);
    for page in pages {
        validate_entry_name(&page.file_name)?;
        if !names.insert(page.file_name.as_str()) {
            return Err(CoreError::DuplicateEntryName(page.file_name.clone()));
        }
    }

    let mut zip = ZipWriter::new(out);

    // 元数据恒为第 0 条：阅读器常在不解压整包的情况下只读第一条取元数据。
    // 这条顺序是**兼容性契约**，不是风格偏好。
    let xml_bytes = comic_info_xml.as_bytes();
    zip.begin_entry(COMIC_INFO_ENTRY, StoredEntry::of(xml_bytes), time)?;
    zip.write_data(xml_bytes)?;
    zip.end_entry()?;

    let mut io_buffer = vec![0u8; IO_BUFFER_BYTES];
    let mut page_buffer: Vec<u8> = Vec::new();

    for (index, page) in pages.iter().enumerate() {
        page_buffer.clear();
        let mut crc = Crc32::new();
        let mut size = 0u64;
        let mut buffered = true;

        {
            let mut stream = open(&page.item_id).ok_or_else(|| CoreError::PageUnavailable {
                item_id: page.item_id.clone(),
            })?;
            loop {
                let n = stream.read(&mut io_buffer)?;
                if n == 0 {
                    break;
                }
                crc.update(&io_buffer[..n]);
                size += n as u64;
                if buffered {
                    if size > single_pass_limit {
                        // 超过上限：丢掉已攒的缓冲，第二遍重新流式读。
                        buffered = false;
                        page_buffer.clear();
                    } else {
                        page_buffer.extend_from_slice(&io_buffer[..n]);
                    }
                }
            }
        }

        zip.begin_entry(
            &page.file_name,
            StoredEntry {
                size,
                crc: crc.finish(),
            },
            time,
        )?;
        if buffered {
            zip.write_data(&page_buffer)?;
        } else {
            let mut stream = open(&page.item_id).ok_or_else(|| CoreError::PageUnavailable {
                item_id: page.item_id.clone(),
            })?;
            loop {
                let n = stream.read(&mut io_buffer)?;
                if n == 0 {
                    break;
                }
                zip.write_data(&io_buffer[..n])?;
            }
        }
        zip.end_entry()?;
        on_page_written(index + 1, pages.len())?;
    }

    zip.finish()
}

/// 把一卷写成 CBZ 字节（内存版）。
///
/// 只用于「内容已经在手里」的场景与测试；真机走 [`write_cbz`]，否则 100 MB 的页会 OOM。
pub fn write_cbz_in_memory<W: Write>(
    out: W,
    comic_info_xml: &str,
    pages: &[(String, Vec<u8>)],
    time: EntryTime,
) -> Result<W> {
    let plan: Vec<CbzPage> = pages
        .iter()
        .map(|(name, _)| CbzPage::new(name.clone(), name.clone()))
        .collect();
    let mut opener = |item_id: &str| -> Option<Box<dyn Read + '_>> {
        pages
            .iter()
            .find(|(name, _)| name == item_id)
            .map(|(_, bytes)| Box::new(std::io::Cursor::new(bytes.clone())) as Box<dyn Read + '_>)
    };
    write_cbz(
        out,
        comic_info_xml,
        &plan,
        &mut opener,
        time,
        SINGLE_PASS_LIMIT_BYTES,
        |_, _| Ok(()),
    )
}
