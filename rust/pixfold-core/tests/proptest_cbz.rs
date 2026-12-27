//! 属性测试与对抗畸形输入测试（确定性种子 PRNG，零新增网络依赖）。
//!
//! 覆盖三类不变量：
//! 1. 随机 CBZ 写入与回读（变化条目数、空/大载荷、单趟与两趟分界、Unicode/CJK 文件名、
//!    1980 前 / 1980–2099 / 2100+ 时间戳与时区偏移、CRC32 分块不变性、Zip64 边界）；
//! 2. 随机 CBZ 元数据转写（保留全部非 ComicInfo 非目录条目逐字节一致、ComicInfo 恒为
//!    第 0 条、STORED + DEFLATED + 有/无签名数据描述符 + spill 落盘、任意条目边界取消）；
//! 3. 对抗/畸形 ZIP 变异输入（截断头与尾、坏 EOCD/Zip64 EOCD、大小/CRC 失配、路径穿越、
//!    非法 UTF-8、加密/未知压缩方式、随机字节翻转与垃圾流 —— 必须返回 `Err`，绝不 panic）。

use pixfold_core::crc32::{Crc32, crc32};
use pixfold_core::{
    COMIC_INFO_ENTRY, CbzPage, CoreError, EntryTime, MemorySpill, RewriteOptions, rewrite_cbz,
    write_cbz, write_cbz_in_memory,
};
use std::collections::HashSet;
use std::io::{Cursor, Read, Write};
use std::panic::{AssertUnwindSafe, catch_unwind};

// ============================================================================
// 确定性种子 PRNG（SplitMix64，零外部依赖，失败时打印 seed 可 100% 复现）
// ============================================================================

#[derive(Clone, Debug)]
struct Rng {
    state: u64,
}

impl Rng {
    fn new(seed: u64) -> Self {
        Self { state: seed }
    }

    fn next_u64(&mut self) -> u64 {
        self.state = self.state.wrapping_add(0x9E37_79B9_7F4A_7C15);
        let mut z = self.state;
        z = (z ^ (z >> 30)).wrapping_mul(0xBF58_476D_1CE4_E5B9);
        z = (z ^ (z >> 27)).wrapping_mul(0x94D0_49BB_1331_11EB);
        z ^ (z >> 31)
    }

    fn next_u32(&mut self) -> u32 {
        (self.next_u64() >> 32) as u32
    }

    fn next_usize(&mut self, bound: usize) -> usize {
        assert!(bound > 0);
        (self.next_u64() as usize) % bound
    }

    fn range_usize(&mut self, lo: usize, hi_inclusive: usize) -> usize {
        lo + self.next_usize(hi_inclusive - lo + 1)
    }

    fn gen_bool(&mut self) -> bool {
        (self.next_u64() & 1) == 1
    }

    fn gen_bytes(&mut self, len: usize) -> Vec<u8> {
        let mut out = Vec::with_capacity(len);
        while out.len() + 8 <= len {
            out.extend_from_slice(&self.next_u64().to_le_bytes());
        }
        if out.len() < len {
            let tail = self.next_u64().to_le_bytes();
            let need = len - out.len();
            out.extend_from_slice(&tail[..need]);
        }
        out
    }

    fn choose<'a, T>(&mut self, slice: &'a [T]) -> &'a T {
        &slice[self.next_usize(slice.len())]
    }

    fn shuffle<T>(&mut self, slice: &mut [T]) {
        for i in (1..slice.len()).rev() {
            let j = self.next_usize(i + 1);
            slice.swap(i, j);
        }
    }
}

// ============================================================================
// 独立完整 ZIP / Zip64 解析与校验器（同时校验本地头、中央目录、EOCD 与 Zip64）
// ============================================================================

#[derive(Debug, Clone, PartialEq, Eq)]
struct ParsedEntry {
    name: String,
    data: Vec<u8>,
    crc: u32,
    dos_datetime: u32,
    local_extra: Vec<u8>,
    central_extra: Vec<u8>,
}

#[derive(Debug)]
struct ParsedArchive {
    entries: Vec<ParsedEntry>,
    has_zip64_eocd: bool,
}

fn u16_le(b: &[u8], off: usize) -> u16 {
    u16::from_le_bytes(b[off..off + 2].try_into().unwrap())
}

fn u32_le(b: &[u8], off: usize) -> u32 {
    u32::from_le_bytes(b[off..off + 4].try_into().unwrap())
}

fn u64_le(b: &[u8], off: usize) -> u64 {
    u64::from_le_bytes(b[off..off + 8].try_into().unwrap())
}

/// 严格解析并验证本 crate 产出的全 STORED ZIP（支持 ZIP32 与 Zip64）。
fn parse_and_verify_stored_zip(bytes: &[u8], ctx: &str) -> ParsedArchive {
    let mut pos = 0usize;
    let mut locals: Vec<(u64, String, Vec<u8>, u32, u32, Vec<u8>)> = Vec::new();

    while pos + 4 <= bytes.len() && u32_le(bytes, pos) == 0x0403_4b50 {
        let local_offset = pos as u64;
        assert!(pos + 30 <= bytes.len(), "{ctx}: 截断的本地头");
        let flags = u16_le(bytes, pos + 6);
        let method = u16_le(bytes, pos + 8);
        let dos_datetime = u32_le(bytes, pos + 10);
        let crc = u32_le(bytes, pos + 14);
        let csize = u32_le(bytes, pos + 18) as usize;
        let usize_ = u32_le(bytes, pos + 22) as usize;
        let name_len = u16_le(bytes, pos + 26) as usize;
        let extra_len = u16_le(bytes, pos + 28) as usize;

        assert_eq!(flags, 0x0800, "{ctx}: 本地头 flags 必须恒为 0x0800");
        assert_eq!(method, 0, "{ctx}: 本地头压缩方式必须是 STORED(0)");
        assert_eq!(csize, usize_, "{ctx}: STORED 的 csize 与 usize 必须相等");

        let name_start = pos + 30;
        let extra_start = name_start + name_len;
        let data_start = extra_start + extra_len;
        let data_end = data_start + usize_;
        assert!(data_end <= bytes.len(), "{ctx}: 本地条目越界");

        let name = std::str::from_utf8(&bytes[name_start..extra_start])
            .unwrap_or_else(|e| panic!("{ctx}: 本地条目名非 UTF-8: {e}"))
            .to_string();
        let extra = bytes[extra_start..data_start].to_vec();
        let data = bytes[data_start..data_end].to_vec();
        assert_eq!(crc32(&data), crc, "{ctx}: 本地条目 {name} CRC 不匹配");

        locals.push((local_offset, name, data, crc, dos_datetime, extra));
        pos = data_end;
    }

    let cd_start = pos as u64;
    let mut entries = Vec::with_capacity(locals.len());

    for (idx, (local_offset, local_name, data, local_crc, local_time, local_extra)) in
        locals.into_iter().enumerate()
    {
        assert!(pos + 46 <= bytes.len(), "{ctx}: 中央目录项 {idx} 截断");
        assert_eq!(
            u32_le(bytes, pos),
            0x0201_4b50,
            "{ctx}: 中央目录项 {idx} 签名错误"
        );
        let flags = u16_le(bytes, pos + 8);
        let method = u16_le(bytes, pos + 10);
        let dos_datetime = u32_le(bytes, pos + 12);
        let crc = u32_le(bytes, pos + 16);
        let csize = u32_le(bytes, pos + 20) as usize;
        let usize_ = u32_le(bytes, pos + 24) as usize;
        let name_len = u16_le(bytes, pos + 28) as usize;
        let extra_len = u16_le(bytes, pos + 30) as usize;
        let comment_len = u16_le(bytes, pos + 32) as usize;
        let cd_local_offset = u32_le(bytes, pos + 42) as u64;

        assert_eq!(flags, 0x0800, "{ctx}: 中央目录 flags 必须为 0x0800");
        assert_eq!(method, 0, "{ctx}: 中央目录压缩方式必须为 STORED(0)");
        assert_eq!(dos_datetime, local_time, "{ctx}: DOS 时间与本地头不一致");
        assert_eq!(crc, local_crc, "{ctx}: 中央目录 CRC 与本地头不一致");
        assert_eq!(csize, data.len(), "{ctx}: 中央目录 csize 不一致");
        assert_eq!(usize_, data.len(), "{ctx}: 中央目录 usize 不一致");
        assert_eq!(comment_len, 0, "{ctx}: 产出中央目录 comment 应为 0");
        assert_eq!(cd_local_offset, local_offset, "{ctx}: 本地头偏移不一致");

        let name_start = pos + 46;
        let extra_start = name_start + name_len;
        let entry_end = extra_start + extra_len + comment_len;
        assert!(entry_end <= bytes.len(), "{ctx}: 中央目录变长字段越界");

        let cd_name = std::str::from_utf8(&bytes[name_start..extra_start])
            .unwrap_or_else(|e| panic!("{ctx}: 中央目录名非 UTF-8: {e}"));
        assert_eq!(cd_name, local_name, "{ctx}: 中央目录名与本地头不一致");

        let central_extra = bytes[extra_start..extra_start + extra_len].to_vec();
        entries.push(ParsedEntry {
            name: local_name,
            data,
            crc,
            dos_datetime,
            local_extra,
            central_extra,
        });
        pos = entry_end;
    }

    let cd_size = (pos as u64) - cd_start;
    let mut has_zip64_eocd = false;

    if pos + 4 <= bytes.len() && u32_le(bytes, pos) == 0x0606_4b50 {
        has_zip64_eocd = true;
        let zip64_eocd_offset = pos as u64;
        assert!(pos + 56 + 20 <= bytes.len(), "{ctx}: Zip64 EOCD/locator 截断");
        assert_eq!(u64_le(bytes, pos + 4), 44);
        assert_eq!(u64_le(bytes, pos + 24), entries.len() as u64);
        assert_eq!(u64_le(bytes, pos + 32), entries.len() as u64);
        assert_eq!(u64_le(bytes, pos + 40), cd_size);
        assert_eq!(u64_le(bytes, pos + 48), cd_start);
        pos += 56;

        assert_eq!(u32_le(bytes, pos), 0x0706_4b50, "{ctx}: 缺少 Zip64 locator");
        assert_eq!(u32_le(bytes, pos + 4), 0);
        assert_eq!(u64_le(bytes, pos + 8), zip64_eocd_offset);
        assert_eq!(u32_le(bytes, pos + 16), 1);
        pos += 20;
    }

    assert_eq!(pos + 22, bytes.len(), "{ctx}: EOCD 长度或尾随字节异常");
    assert_eq!(u32_le(bytes, pos), 0x0605_4b50, "{ctx}: 缺少 EOCD 签名");
    let expected_count16 = if entries.len() >= usize::from(u16::MAX) {
        u16::MAX
    } else {
        entries.len() as u16
    };
    assert_eq!(u16_le(bytes, pos + 8), expected_count16);
    assert_eq!(u16_le(bytes, pos + 10), expected_count16);
    assert_eq!(u32_le(bytes, pos + 12) as u64, cd_size);
    assert_eq!(u32_le(bytes, pos + 16) as u64, cd_start);
    assert_eq!(u16_le(bytes, pos + 20), 0);

    ParsedArchive {
        entries,
        has_zip64_eocd,
    }
}

// ============================================================================
// 随机数据生成器：安全文件名、Unicode/CJK、时间戳、XML、混合 ZIP 输入
// ============================================================================

const SAFE_SEGMENTS: &[&str] = &[
    "001",
    "page",
    "第01巻",
    "表紙",
    "漫画_テスト",
    "한글페이지",
    "αβγ",
    "ch (1)",
    "vol [02]",
    "🎨art",
    "sub-dir",
    "A_B.C",
];

const EXTS: &[&str] = &["jpg", "png", "webp", "avif", "JPG", "txt"];

fn gen_safe_filename(rng: &mut Rng, used: &mut HashSet<String>) -> String {
    loop {
        let depth = rng.range_usize(1, 3);
        let mut parts = Vec::with_capacity(depth);
        for _ in 0..depth {
            let base = *rng.choose(SAFE_SEGMENTS);
            let suffix = rng.next_usize(1000);
            parts.push(format!("{base}_{suffix}"));
        }
        let ext = *rng.choose(EXTS);
        let candidate = format!("{}.{ext}", parts.join("/"));
        if !candidate.eq_ignore_ascii_case(COMIC_INFO_ENTRY) && used.insert(candidate.clone()) {
            return candidate;
        }
    }
}

fn gen_entry_time(rng: &mut Rng) -> EntryTime {
    let millis = match rng.next_usize(5) {
        // 1970–1979（触发 EXTT 时间戳扩展与 DOS 1980 钳制）
        0 => (rng.next_u64() % 315_532_799_000) as i64 + 1,
        // 1980–2099（正常范围，无时间戳扩展）
        1 | 2 => 315_532_800_000 + (rng.next_u64() % 3_786_825_599_000) as i64,
        // 2100–2150（触发 NTFS 时间戳扩展）
        3 => 4_102_444_800_000 + (rng.next_u64() % 1_577_836_800_000) as i64,
        // 紧邻 1980-01-01 / 2099-12-31 / 2108-01-01 的边界时刻
        _ => *rng.choose(&[
            1_000,
            315_532_798_000,
            315_532_800_000,
            1_700_000_000_000,
            4_102_444_798_000,
            4_102_444_800_000,
            4_354_819_198_000,
            4_354_819_200_000,
        ]),
    };
    let utc_offset_seconds = *rng.choose(&[-43_200, -18_000, 0, 19_800, 28_800, 32_400, 50_400]);
    EntryTime {
        millis,
        utc_offset_seconds,
    }
}

fn gen_comic_info_xml(rng: &mut Rng, case_id: usize) -> String {
    let title = *rng.choose(&["进击的巨人", "進撃の巨人", "One Piece & Friends", "한글 제목", ""]);
    let writer = *rng.choose(&["谏山创", "尾田栄一郎", "Author <A>", ""]);
    let lang = *rng.choose(&["zh", "ja", ""]);
    format!(
        "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n\
         <ComicInfo>\n  <Title>{title}</Title>\n  <Number>{case_id}</Number>\n  \
         <Writer>{writer}</Writer>\n  <LanguageISO>{lang}</LanguageISO>\n</ComicInfo>\n"
    )
}

fn gen_payload(rng: &mut Rng) -> Vec<u8> {
    let len = match rng.next_usize(10) {
        0 => 0,
        1 => 1,
        2..=5 => rng.range_usize(2, 512),
        6..=7 => rng.range_usize(513, 8 * 1024),
        // 跨越 64 KiB IO_BUFFER_BYTES 边界
        8 => *rng.choose(&[65_535, 65_536, 65_537, 131_072 + 13]),
        _ => rng.range_usize(16 * 1024, 96 * 1024),
    };
    rng.gen_bytes(len)
}

/// 构造包含 STORED / DEFLATED / 数据描述符 / 目录项 / 注释 / 可选 Zip64 尾部的合法输入 ZIP。
#[derive(Clone)]
enum InputEntryKind {
    Stored,
    DeflatedKnownSize,
    DeflatedDescriptor { signed: bool, zip64_desc: bool },
}

fn build_mixed_zip(
    entries: &[(String, Vec<u8>, InputEntryKind)],
    eocd_comment: &[u8],
    use_zip64_tail: bool,
) -> Vec<u8> {
    let mut out = Vec::new();
    let mut central: Vec<(Vec<u8>, u32, u32, u32, u32, u16, u16)> = Vec::new();

    for (name, payload, kind) in entries {
        let local_offset = out.len() as u32;
        let name_bytes = name.as_bytes();
        let data_crc = crc32(payload);
        let uncompressed_size = payload.len() as u32;

        match kind {
            InputEntryKind::Stored => {
                let flags = 0x0800u16;
                let method = 0u16;
                out.extend_from_slice(&0x0403_4b50u32.to_le_bytes());
                out.extend_from_slice(&10u16.to_le_bytes());
                out.extend_from_slice(&flags.to_le_bytes());
                out.extend_from_slice(&method.to_le_bytes());
                out.extend_from_slice(&0u32.to_le_bytes());
                out.extend_from_slice(&data_crc.to_le_bytes());
                out.extend_from_slice(&uncompressed_size.to_le_bytes());
                out.extend_from_slice(&uncompressed_size.to_le_bytes());
                out.extend_from_slice(&(name_bytes.len() as u16).to_le_bytes());
                out.extend_from_slice(&0u16.to_le_bytes());
                out.extend_from_slice(name_bytes);
                out.extend_from_slice(payload);
                central.push((
                    name_bytes.to_vec(),
                    data_crc,
                    uncompressed_size,
                    uncompressed_size,
                    local_offset,
                    flags,
                    method,
                ));
            }
            InputEntryKind::DeflatedKnownSize => {
                let mut enc =
                    flate2::write::DeflateEncoder::new(Vec::new(), flate2::Compression::fast());
                enc.write_all(payload).unwrap();
                let compressed = enc.finish().unwrap();
                let csize = compressed.len() as u32;
                let flags = 0x0800u16;
                let method = 8u16;

                out.extend_from_slice(&0x0403_4b50u32.to_le_bytes());
                out.extend_from_slice(&20u16.to_le_bytes());
                out.extend_from_slice(&flags.to_le_bytes());
                out.extend_from_slice(&method.to_le_bytes());
                out.extend_from_slice(&0u32.to_le_bytes());
                out.extend_from_slice(&data_crc.to_le_bytes());
                out.extend_from_slice(&csize.to_le_bytes());
                out.extend_from_slice(&uncompressed_size.to_le_bytes());
                out.extend_from_slice(&(name_bytes.len() as u16).to_le_bytes());
                out.extend_from_slice(&0u16.to_le_bytes());
                out.extend_from_slice(name_bytes);
                out.extend_from_slice(&compressed);
                central.push((
                    name_bytes.to_vec(),
                    data_crc,
                    csize,
                    uncompressed_size,
                    local_offset,
                    flags,
                    method,
                ));
            }
            InputEntryKind::DeflatedDescriptor { signed, zip64_desc } => {
                let mut enc =
                    flate2::write::DeflateEncoder::new(Vec::new(), flate2::Compression::fast());
                enc.write_all(payload).unwrap();
                let compressed = enc.finish().unwrap();
                let csize = compressed.len() as u32;
                let flags = 0x0808u16;
                let method = 8u16;

                // 无签名描述符若 CRC 恰为 0x08074b50 会与签名二义（与 JDK ZipInputStream 一致），
                // 生成器在 unsigned 模式下自动改用 signed 以保证输入本身无格式二义性。
                let emit_signed = *signed || data_crc == 0x0807_4b50;

                out.extend_from_slice(&0x0403_4b50u32.to_le_bytes());
                out.extend_from_slice(&(if *zip64_desc { 45u16 } else { 20u16 }).to_le_bytes());
                out.extend_from_slice(&flags.to_le_bytes());
                out.extend_from_slice(&method.to_le_bytes());
                out.extend_from_slice(&0u32.to_le_bytes());
                out.extend_from_slice(&0u32.to_le_bytes());
                out.extend_from_slice(&0u32.to_le_bytes());
                out.extend_from_slice(&0u32.to_le_bytes());
                out.extend_from_slice(&(name_bytes.len() as u16).to_le_bytes());
                out.extend_from_slice(&0u16.to_le_bytes());
                out.extend_from_slice(name_bytes);
                out.extend_from_slice(&compressed);

                if emit_signed {
                    out.extend_from_slice(&0x0807_4b50u32.to_le_bytes());
                }
                out.extend_from_slice(&data_crc.to_le_bytes());
                if *zip64_desc {
                    out.extend_from_slice(&u64::from(csize).to_le_bytes());
                    out.extend_from_slice(&u64::from(uncompressed_size).to_le_bytes());
                } else {
                    out.extend_from_slice(&csize.to_le_bytes());
                    out.extend_from_slice(&uncompressed_size.to_le_bytes());
                }

                central.push((
                    name_bytes.to_vec(),
                    data_crc,
                    csize,
                    uncompressed_size,
                    local_offset,
                    flags,
                    method,
                ));
            }
        }
    }

    let cd_offset = out.len() as u64;
    let cd_start = out.len();
    for (name, crc, csize, usize_, local_offset, flags, method) in &central {
        out.extend_from_slice(&0x0201_4b50u32.to_le_bytes());
        out.extend_from_slice(&20u16.to_le_bytes());
        out.extend_from_slice(&20u16.to_le_bytes());
        out.extend_from_slice(&flags.to_le_bytes());
        out.extend_from_slice(&method.to_le_bytes());
        out.extend_from_slice(&0u32.to_le_bytes());
        out.extend_from_slice(&crc.to_le_bytes());
        out.extend_from_slice(&csize.to_le_bytes());
        out.extend_from_slice(&usize_.to_le_bytes());
        out.extend_from_slice(&(name.len() as u16).to_le_bytes());
        out.extend_from_slice(&0u16.to_le_bytes());
        out.extend_from_slice(&0u16.to_le_bytes());
        out.extend_from_slice(&0u16.to_le_bytes());
        out.extend_from_slice(&0u16.to_le_bytes());
        out.extend_from_slice(&0u32.to_le_bytes());
        out.extend_from_slice(&local_offset.to_le_bytes());
        out.extend_from_slice(name);
    }
    let cd_size = (out.len() - cd_start) as u64;

    if use_zip64_tail {
        let zip64_eocd_offset = out.len() as u64;
        out.extend_from_slice(&0x0606_4b50u32.to_le_bytes());
        out.extend_from_slice(&44u64.to_le_bytes());
        out.extend_from_slice(&45u16.to_le_bytes());
        out.extend_from_slice(&45u16.to_le_bytes());
        out.extend_from_slice(&0u32.to_le_bytes());
        out.extend_from_slice(&0u32.to_le_bytes());
        out.extend_from_slice(&(central.len() as u64).to_le_bytes());
        out.extend_from_slice(&(central.len() as u64).to_le_bytes());
        out.extend_from_slice(&cd_size.to_le_bytes());
        out.extend_from_slice(&cd_offset.to_le_bytes());

        out.extend_from_slice(&0x0706_4b50u32.to_le_bytes());
        out.extend_from_slice(&0u32.to_le_bytes());
        out.extend_from_slice(&zip64_eocd_offset.to_le_bytes());
        out.extend_from_slice(&1u32.to_le_bytes());

        out.extend_from_slice(&0x0605_4b50u32.to_le_bytes());
        out.extend_from_slice(&0u16.to_le_bytes());
        out.extend_from_slice(&0u16.to_le_bytes());
        out.extend_from_slice(&u16::MAX.to_le_bytes());
        out.extend_from_slice(&u16::MAX.to_le_bytes());
        out.extend_from_slice(&u32::MAX.to_le_bytes());
        out.extend_from_slice(&u32::MAX.to_le_bytes());
        out.extend_from_slice(&(eocd_comment.len() as u16).to_le_bytes());
        out.extend_from_slice(eocd_comment);
    } else {
        out.extend_from_slice(&0x0605_4b50u32.to_le_bytes());
        out.extend_from_slice(&0u16.to_le_bytes());
        out.extend_from_slice(&0u16.to_le_bytes());
        out.extend_from_slice(&(central.len() as u16).to_le_bytes());
        out.extend_from_slice(&(central.len() as u16).to_le_bytes());
        out.extend_from_slice(&(cd_size as u32).to_le_bytes());
        out.extend_from_slice(&(cd_offset as u32).to_le_bytes());
        out.extend_from_slice(&(eocd_comment.len() as u16).to_le_bytes());
        out.extend_from_slice(eocd_comment);
    }
    out
}

// ============================================================================
// 1. 随机 CBZ 写入与回读属性测试
// ============================================================================

#[test]
fn prop_write_cbz_round_trip_varied_entries_unicode_timestamps_and_limits() {
    const SEED: u64 = 0x5049_5846_4F4C_4401;
    let mut rng = Rng::new(SEED);

    for case in 0..100 {
        let ctx = format!("seed=0x{SEED:016x} case={case}");
        let entry_count = if case == 0 {
            0
        } else {
            rng.range_usize(1, 24)
        };
        let mut used = HashSet::new();
        let mut pages_data: Vec<(String, Vec<u8>)> = Vec::with_capacity(entry_count);
        for _ in 0..entry_count {
            let name = gen_safe_filename(&mut rng, &mut used);
            let data = gen_payload(&mut rng);
            pages_data.push((name, data));
        }

        let xml = gen_comic_info_xml(&mut rng, case);
        let time = gen_entry_time(&mut rng);
        let single_pass_limit: u64 = *rng.choose(&[0, 1, 17, 512, 4096, 65_536, 8 * 1024 * 1024]);

        let plan: Vec<CbzPage> = pages_data
            .iter()
            .enumerate()
            .map(|(i, (name, _))| CbzPage::new(format!("item-{i}"), name.clone()))
            .collect();

        let mut open_counts = vec![0usize; entry_count];
        let mut progress = Vec::new();
        let mut out = Vec::new();

        write_cbz(
            &mut out,
            &xml,
            &plan,
            &mut |item_id: &str| {
                let idx: usize = item_id.strip_prefix("item-")?.parse().ok()?;
                open_counts[idx] += 1;
                Some(Box::new(Cursor::new(pages_data[idx].1.clone())) as Box<dyn Read>)
            },
            time,
            single_pass_limit,
            |done, total| {
                progress.push((done, total));
                Ok(())
            },
        )
        .unwrap_or_else(|e| panic!("{ctx}: write_cbz 失败: {e}"));

        // 校验单趟 / 两趟开流次数契约
        for (idx, (_, data)) in pages_data.iter().enumerate() {
            let expected_opens = if (data.len() as u64) <= single_pass_limit {
                1
            } else {
                2
            };
            assert_eq!(
                open_counts[idx], expected_opens,
                "{ctx}: 第 {idx} 页（{} 字节, limit={single_pass_limit}）开流次数不符",
                data.len()
            );
        }

        // 校验进度回调精确按 1..=N 报告
        let expected_progress: Vec<(usize, usize)> =
            (1..=entry_count).map(|i| (i, entry_count)).collect();
        assert_eq!(progress, expected_progress, "{ctx}: 进度回调不符");

        // 严格解析整个 ZIP（本地头 + 中央目录 + EOCD）
        let parsed = parse_and_verify_stored_zip(&out, &ctx);
        assert!(!parsed.has_zip64_eocd, "{ctx}: 小归档不应触发 Zip64 EOCD");
        assert_eq!(parsed.entries.len(), entry_count + 1, "{ctx}: 条目数不符");
        assert_eq!(parsed.entries[0].name, COMIC_INFO_ENTRY);
        assert_eq!(parsed.entries[0].data, xml.as_bytes());
        assert_eq!(parsed.entries[0].dos_datetime, time.dos_datetime());

        // 校验页序、Unicode 文件名与载荷逐字节一致
        for (idx, (expected_name, expected_data)) in pages_data.iter().enumerate() {
            let got = &parsed.entries[idx + 1];
            assert_eq!(&got.name, expected_name, "{ctx}: 第 {idx} 页名称不一致");
            assert_eq!(&got.data, expected_data, "{ctx}: 第 {idx} 页内容不一致");
            assert_eq!(got.dos_datetime, time.dos_datetime());
            assert_eq!(got.local_extra, got.central_extra);
        }

        // 校验与 write_cbz_in_memory 的逐字节等价性与确定性
        let mem_out = write_cbz_in_memory(Vec::new(), &xml, &pages_data, time)
            .unwrap_or_else(|e| panic!("{ctx}: write_cbz_in_memory 失败: {e}"));
        assert_eq!(
            out, mem_out,
            "{ctx}: write_cbz 与 write_cbz_in_memory 必须逐字节一致"
        );
    }
}

#[test]
fn prop_crc32_chunking_invariance_and_single_bit_sensitivity() {
    const SEED: u64 = 0xC3C3_2026_1225_0002;
    let mut rng = Rng::new(SEED);

    for case in 0..200 {
        let len = if case == 0 {
            0
        } else {
            rng.range_usize(1, 4096)
        };
        let payload = rng.gen_bytes(len);
        let whole = crc32(&payload);

        let mut inc = Crc32::new();
        let mut pos = 0usize;
        while pos < payload.len() {
            let chunk = rng.next_usize((payload.len() - pos) + 1);
            inc.update(&payload[pos..pos + chunk]);
            pos += chunk;
        }
        inc.update(&[]);
        assert_eq!(
            inc.finish(),
            whole,
            "seed=0x{SEED:016x} case={case}: 分块 CRC32 与整块结果不一致"
        );

        if !payload.is_empty() {
            let mut mutated = payload.clone();
            let byte_idx = rng.next_usize(mutated.len());
            let bit = 1u8 << rng.next_usize(8);
            mutated[byte_idx] ^= bit;
            assert_ne!(
                crc32(&mutated),
                whole,
                "seed=0x{SEED:016x} case={case}: 翻转单比特后 CRC32 必须变化"
            );
        }
    }
}

#[test]
fn prop_zip64_entry_count_boundary_65534_vs_65535_round_trips_through_rewrite() {
    let time = EntryTime {
        millis: 1_700_000_000_000,
        utc_offset_seconds: 28_800,
    };

    for &(page_count, expect_zip64) in &[(65_533usize, false), (65_534usize, true)] {
        let pages: Vec<CbzPage> = (0..page_count)
            .map(|i| CbzPage::new(format!("{i}"), format!("{i:05}.jpg")))
            .collect();
        let written = write_cbz(
            Vec::new(),
            "<ComicInfo><Title>before</Title></ComicInfo>",
            &pages,
            &mut |_: &str| Some(Box::new(Cursor::new(Vec::<u8>::new())) as Box<dyn Read>),
            time,
            pixfold_core::writer::SINGLE_PASS_LIMIT_BYTES,
            |_, _| Ok(()),
        )
        .unwrap();

        let ctx = format!("page_count={page_count}");
        let parsed = parse_and_verify_stored_zip(&written, &ctx);
        assert_eq!(parsed.has_zip64_eocd, expect_zip64, "{ctx}");
        assert_eq!(parsed.entries.len(), page_count + 1, "{ctx}");

        // 经 rewrite_cbz 转写后仍保持相同 Zip64 边界语义且全部条目完整保留
        let new_xml = "<ComicInfo><Title>after</Title></ComicInfo>";
        let (rewritten, stats) = rewrite_cbz(
            Cursor::new(written),
            Vec::new(),
            &RewriteOptions::new(new_xml, time),
            None,
            |_, _| Ok(()),
            || Ok(false),
        )
        .unwrap();
        assert_eq!(stats.written_entries, page_count + 1);
        let reparsed = parse_and_verify_stored_zip(&rewritten, &format!("{ctx} rewritten"));
        assert_eq!(reparsed.has_zip64_eocd, expect_zip64);
        assert_eq!(reparsed.entries.len(), page_count + 1);
        assert_eq!(reparsed.entries[0].name, COMIC_INFO_ENTRY);
        assert_eq!(reparsed.entries[0].data, new_xml.as_bytes());
        assert_eq!(reparsed.entries[1].name, "00000.jpg");
        assert_eq!(
            reparsed.entries[page_count].name,
            format!("{:05}.jpg", page_count - 1)
        );
    }
}

// ============================================================================
// 2. 随机 CBZ 元数据转写与任意边界取消属性测试
// ============================================================================

#[test]
fn prop_rewrite_cbz_preserves_every_non_comic_info_entry_byte_for_byte() {
    const SEED: u64 = 0x5245_5752_4954_4503;
    let mut rng = Rng::new(SEED);

    let old_comic_variants = [
        "ComicInfo.xml",
        "comicinfo.xml",
        "COMICINFO.XML",
        "nested/ComicInfo.xml",
        "第01巻/sub/cOmIcInFo.XmL",
    ];

    for case in 0..100 {
        let ctx = format!("seed=0x{SEED:016x} case={case}");
        let mut used = HashSet::new();
        let page_count = if case == 0 {
            0
        } else {
            rng.range_usize(1, 20)
        };

        let mut raw_entries: Vec<(String, Vec<u8>, InputEntryKind)> = Vec::new();
        let mut expected_kept: Vec<(String, Vec<u8>)> = Vec::new();

        for _ in 0..page_count {
            let name = gen_safe_filename(&mut rng, &mut used);
            let data = gen_payload(&mut rng);
            let kind = match rng.next_usize(4) {
                0 => InputEntryKind::Stored,
                1 => InputEntryKind::DeflatedKnownSize,
                2 => InputEntryKind::DeflatedDescriptor {
                    signed: true,
                    zip64_desc: false,
                },
                _ => InputEntryKind::DeflatedDescriptor {
                    signed: rng.gen_bool(),
                    zip64_desc: rng.gen_bool(),
                },
            };
            expected_kept.push((name.clone(), data.clone()));
            raw_entries.push((name, data, kind));
        }

        // 随机插入 0..=3 个旧 ComicInfo 变体与 0..=2 个目录项
        let old_ci_count = rng.next_usize(4);
        for i in 0..old_ci_count {
            let variant = old_comic_variants[(case + i) % old_comic_variants.len()].to_string();
            let old_xml = format!("<ComicInfo><Title>old-{i}</Title></ComicInfo>").into_bytes();
            let kind = match rng.next_usize(3) {
                0 => InputEntryKind::Stored,
                1 => InputEntryKind::DeflatedKnownSize,
                _ => InputEntryKind::DeflatedDescriptor {
                    signed: true,
                    zip64_desc: false,
                },
            };
            let insert_at = rng.next_usize(raw_entries.len() + 1);
            raw_entries.insert(insert_at, (variant, old_xml, kind));
        }

        let dir_count = rng.next_usize(3);
        for d in 0..dir_count {
            let dir_name = format!("第{:02}巻/dir_{d}/", d + 1);
            let insert_at = rng.next_usize(raw_entries.len() + 1);
            raw_entries.insert(insert_at, (dir_name, Vec::new(), InputEntryKind::Stored));
        }

        let comment_len = if rng.gen_bool() {
            rng.next_usize(64)
        } else {
            0
        };
        let comment = rng.gen_bytes(comment_len);
        let use_zip64_tail = rng.next_usize(4) == 0;
        let input_zip = build_mixed_zip(&raw_entries, &comment, use_zip64_tail);

        let new_xml = gen_comic_info_xml(&mut rng, case);
        let time = gen_entry_time(&mut rng);
        let mut options = RewriteOptions::new(new_xml.clone(), time);
        options.inline_limit = *rng.choose(&[0, 1, 16, 1024, 65_536, 8 * 1024 * 1024]);

        let spill = MemorySpill;
        let mut progress = Vec::new();
        let (out, stats) = rewrite_cbz(
            Cursor::new(input_zip),
            Vec::new(),
            &options,
            Some(&spill),
            |done, total| {
                progress.push((done, total));
                Ok(())
            },
            || Ok(false),
        )
        .unwrap_or_else(|e| panic!("{ctx}: rewrite_cbz 失败: {e}"));

        let expected_total = 1 + expected_kept.len();
        assert_eq!(stats.written_entries, expected_total, "{ctx}: 写出条目数不符");
        let expected_progress: Vec<(usize, usize)> = (1..=expected_total).map(|i| (i, 0)).collect();
        assert_eq!(progress, expected_progress, "{ctx}: 进度回调不符");

        let parsed = parse_and_verify_stored_zip(&out, &ctx);
        assert_eq!(parsed.entries.len(), expected_total);
        assert_eq!(parsed.entries[0].name, COMIC_INFO_ENTRY);
        assert_eq!(parsed.entries[0].data, new_xml.as_bytes());
        assert_eq!(parsed.entries[0].dos_datetime, time.dos_datetime());

        for (idx, (exp_name, exp_data)) in expected_kept.iter().enumerate() {
            let got = &parsed.entries[idx + 1];
            assert_eq!(&got.name, exp_name, "{ctx}: 第 {idx} 保留条目名不一致");
            assert_eq!(&got.data, exp_data, "{ctx}: 第 {idx} 保留条目字节不一致");
            assert_eq!(got.dos_datetime, time.dos_datetime());
        }

        // 幂等性：以相同 XML 与时间戳二次转写应逐字节一致
        let (out2, stats2) = rewrite_cbz(
            Cursor::new(&out),
            Vec::new(),
            &options,
            None,
            |_, _| Ok(()),
            || Ok(false),
        )
        .unwrap_or_else(|e| panic!("{ctx}: 二次转写失败: {e}"));
        assert_eq!(stats2, stats);
        assert_eq!(out2, out, "{ctx}: 二次转写必须幂等且逐字节一致");
    }
}

#[test]
fn prop_rewrite_cbz_cancellation_at_every_entry_boundary() {
    const SEED: u64 = 0xCA0C_E11A_7100_0004;
    let mut rng = Rng::new(SEED);
    let time = EntryTime {
        millis: 1_700_000_000_000,
        utc_offset_seconds: 28_800,
    };

    for case in 0..40 {
        let mut used = HashSet::new();
        let entry_count = rng.range_usize(1, 10);
        let mut entries = Vec::new();
        for i in 0..entry_count {
            if i == entry_count / 2 && rng.gen_bool() {
                entries.push((
                    "ComicInfo.xml".to_string(),
                    b"<old/>".to_vec(),
                    InputEntryKind::Stored,
                ));
            } else if i % 4 == 3 && rng.gen_bool() {
                entries.push((
                    format!("dir_{i}/"),
                    Vec::new(),
                    InputEntryKind::Stored,
                ));
            } else {
                let name = gen_safe_filename(&mut rng, &mut used);
                let data_len = rng.range_usize(0, 512);
                let data = rng.gen_bytes(data_len);
                let kind = if rng.gen_bool() {
                    InputEntryKind::Stored
                } else {
                    InputEntryKind::DeflatedDescriptor {
                        signed: true,
                        zip64_desc: false,
                    }
                };
                entries.push((name, data, kind));
            }
        }
        let input = build_mixed_zip(&entries, &[], false);
        let options = RewriteOptions::new("<ComicInfo />", time);
        let spill = MemorySpill;

        // should_stop 在第 0 次（写 ComicInfo 之前）以及循环中第 1..=entries.len() 次被调用
        for stop_at_poll in 0..=entries.len() {
            let mut polls = 0usize;
            let mut out = Vec::new();
            let mut written_callbacks = 0usize;
            let err = rewrite_cbz(
                Cursor::new(&input),
                &mut out,
                &options,
                Some(&spill),
                |_, _| {
                    written_callbacks += 1;
                    Ok(())
                },
                || {
                    let should = polls == stop_at_poll;
                    polls += 1;
                    Ok(should)
                },
            )
            .unwrap_err();

            assert_eq!(
                err,
                CoreError::Cancelled,
                "seed=0x{SEED:016x} case={case} stop_at={stop_at_poll}: 必须返回 Cancelled"
            );
            if stop_at_poll == 0 {
                assert!(out.is_empty(), "第 0 次取消不得写出任何字节");
                assert_eq!(written_callbacks, 0);
            } else {
                assert!(
                    written_callbacks <= stop_at_poll,
                    "取消后回调次数不得超过边界次数"
                );
            }
        }

        // 验证 should_stop 返回错误与 on_entry_written 返回错误均立即中断
        let mut out_err = Vec::new();
        let stop_err = rewrite_cbz(
            Cursor::new(&input),
            &mut out_err,
            &options,
            Some(&spill),
            |_, _| Ok(()),
            || Err(CoreError::Io("stop-check-failed".to_string())),
        )
        .unwrap_err();
        assert!(stop_err.to_string().contains("stop-check-failed"));
        assert!(out_err.is_empty());

        let fail_on = rng.range_usize(1, 1 + entries.len());
        let mut calls = 0usize;
        let cb_res = rewrite_cbz(
            Cursor::new(&input),
            Vec::new(),
            &options,
            Some(&spill),
            |done, _| {
                calls += 1;
                if done == fail_on {
                    Err(CoreError::Io("progress-failed".to_string()))
                } else {
                    Ok(())
                }
            },
            || Ok(false),
        );
        if calls >= fail_on {
            assert!(cb_res.unwrap_err().to_string().contains("progress-failed"));
            assert_eq!(calls, fail_on);
        }
    }
}

// ============================================================================
// 3. 对抗 / 畸形 ZIP 变异输入测试（必须返回 Err，绝不 panic）
// ============================================================================

fn run_rewrite_no_panic(input: &[u8]) -> pixfold_core::Result<Vec<u8>> {
    let time = EntryTime {
        millis: 1_700_000_000_000,
        utc_offset_seconds: 0,
    };
    let options = RewriteOptions {
        comic_info_xml: "<ComicInfo />".to_string(),
        time,
        inline_limit: 256,
    };
    let spill = MemorySpill;
    let res = catch_unwind(AssertUnwindSafe(|| {
        rewrite_cbz(
            Cursor::new(input),
            Vec::new(),
            &options,
            Some(&spill),
            |_, _| Ok(()),
            || Ok(false),
        )
        .map(|(out, _)| out)
    }));
    match res {
        Ok(inner) => inner,
        Err(_) => panic!("rewrite_cbz 在输入（{} 字节）上发生了 panic！", input.len()),
    }
}

#[test]
fn prop_adversarial_every_prefix_truncation_of_valid_archives_returns_err() {
    let archives: Vec<(&str, Vec<u8>)> = vec![
        ("empty-zip", build_mixed_zip(&[], &[], false)),
        (
            "single-stored",
            build_mixed_zip(
                &[("001.jpg".to_string(), b"hello world".to_vec(), InputEntryKind::Stored)],
                b"comment",
                false,
            ),
        ),
        (
            "deflated-signed-desc",
            build_mixed_zip(
                &[
                    (
                        "ComicInfo.xml".to_string(),
                        b"<ComicInfo><Title>old</Title></ComicInfo>".to_vec(),
                        InputEntryKind::DeflatedDescriptor {
                            signed: true,
                            zip64_desc: false,
                        },
                    ),
                    (
                        "001.jpg".to_string(),
                        b"page-one-bytes-1234567890".to_vec(),
                        InputEntryKind::DeflatedKnownSize,
                    ),
                    (
                        "002.jpg".to_string(),
                        b"page-two-bytes-abcdef".to_vec(),
                        InputEntryKind::DeflatedDescriptor {
                            signed: false,
                            zip64_desc: true,
                        },
                    ),
                ],
                b"zip-tail",
                true,
            ),
        ),
    ];

    for (label, archive) in &archives {
        // 完整包必须成功
        assert!(
            run_rewrite_no_panic(archive).is_ok(),
            "{label}: 完整基准包应能正常转写"
        );
        // 任意真前缀截断（0 .. len - 1）都必须返回 Err 且绝不 panic
        for cut in 0..archive.len() {
            let res = run_rewrite_no_panic(&archive[..cut]);
            assert!(
                res.is_err(),
                "{label}: 截断到 {cut}/{} 字节时必须返回 Err",
                archive.len()
            );
        }
        // 尾部追加任意垃圾字节也必须返回 Err
        for extra in [1usize, 4, 22, 64] {
            let mut padded = archive.clone();
            padded.extend(vec![0xABu8; extra]);
            assert!(
                run_rewrite_no_panic(&padded).is_err(),
                "{label}: 尾部多出 {extra} 字节必须返回 Err"
            );
        }
    }
}

#[test]
fn prop_adversarial_targeted_corruptions_always_return_err_without_panic() {
    const SEED: u64 = 0xBAD0_2190_DEAD_0005;
    let mut rng = Rng::new(SEED);

    let base_entries = vec![
        (
            "001.jpg".to_string(),
            rng.gen_bytes(128),
            InputEntryKind::Stored,
        ),
        (
            "002.jpg".to_string(),
            rng.gen_bytes(300),
            InputEntryKind::DeflatedKnownSize,
        ),
        (
            "003.jpg".to_string(),
            rng.gen_bytes(200),
            InputEntryKind::DeflatedDescriptor {
                signed: true,
                zip64_desc: false,
            },
        ),
    ];
    let base_zip = build_mixed_zip(&base_entries, b"", false);
    let base_zip64 = build_mixed_zip(&base_entries, b"", true);

    // 1. 本地头字段破坏（签名、加密标志、未知压缩方式、CRC、csize/usize、name_len、extra_len、STORED+bit3）
    let mut cases: Vec<(&str, Vec<u8>)> = Vec::new();
    {
        let mut bad_sig = base_zip.clone();
        bad_sig[0..4].copy_from_slice(&0x0807_4b50u32.to_le_bytes());
        cases.push(("spanned-magic", bad_sig));

        for &enc_flag in &[0x0001u16, 0x0040u16, 0x2000u16] {
            let mut enc = base_zip.clone();
            let f = u16_le(&enc, 6) | enc_flag;
            enc[6..8].copy_from_slice(&f.to_le_bytes());
            cases.push(("encrypted-flag", enc));
        }

        let mut stored_desc = base_zip.clone();
        let f = u16_le(&stored_desc, 6) | 0x0008;
        stored_desc[6..8].copy_from_slice(&f.to_le_bytes());
        cases.push(("stored-with-descriptor", stored_desc));

        for &method in &[1u16, 2, 9, 14, 99, 65535] {
            let mut bad_m = base_zip.clone();
            bad_m[8..10].copy_from_slice(&method.to_le_bytes());
            cases.push(("unsupported-method", bad_m));
        }

        let mut bad_crc = base_zip.clone();
        bad_crc[14] ^= 0xFF;
        cases.push(("bad-local-crc", bad_crc));

        let mut huge_size = base_zip.clone();
        huge_size[18..22].copy_from_slice(&0xFFFF_FFFEu32.to_le_bytes());
        huge_size[22..26].copy_from_slice(&0xFFFF_FFFEu32.to_le_bytes());
        cases.push(("huge-local-size", huge_size));

        let mut sentinel_no_extra = base_zip.clone();
        sentinel_no_extra[18..22].copy_from_slice(&u32::MAX.to_le_bytes());
        sentinel_no_extra[22..26].copy_from_slice(&u32::MAX.to_le_bytes());
        cases.push(("zip64-sentinel-without-extra", sentinel_no_extra));

        let mut mismatch_size = base_zip.clone();
        mismatch_size[22..26].copy_from_slice(&127u32.to_le_bytes());
        cases.push(("local-size-mismatch", mismatch_size));

        let mut bad_name_len = base_zip.clone();
        bad_name_len[26..28].copy_from_slice(&u16::MAX.to_le_bytes());
        cases.push(("huge-name-len", bad_name_len));

        let mut bad_extra_len = base_zip.clone();
        bad_extra_len[28..30].copy_from_slice(&u16::MAX.to_le_bytes());
        cases.push(("huge-extra-len", bad_extra_len));

        let mut invalid_utf8_name = base_zip.clone();
        invalid_utf8_name[30] = 0xFF;
        invalid_utf8_name[31] = 0xFE;
        cases.push(("invalid-utf8-name", invalid_utf8_name));
    }

    // 2. EOCD 字段破坏（disk、cd_start_disk、entries_on_disk、total_entries、cd_size、cd_offset、comment_len）
    {
        let eocd = base_zip.len() - 22;
        for &(label, rel, val) in &[
            ("eocd-nonzero-disk", 4usize, 1u16),
            ("eocd-nonzero-cd-disk", 6, 1),
            ("eocd-entries-on-disk-mismatch", 8, 2),
            ("eocd-total-entries-mismatch", 10, 4),
            ("eocd-comment-len-overflow", 20, 10),
        ] {
            let mut m = base_zip.clone();
            m[eocd + rel..eocd + rel + 2].copy_from_slice(&val.to_le_bytes());
            cases.push((label, m));
        }
        for &(label, rel) in &[("eocd-bad-cd-size", 12usize), ("eocd-bad-cd-offset", 16)] {
            let mut m = base_zip.clone();
            m[eocd + rel] ^= 0x01;
            cases.push((label, m));
        }
    }

    // 3. Zip64 EOCD / locator 破坏
    {
        let z64 = base_zip64.len() - 22 - 20 - 56;
        let mut short_rec = base_zip64.clone();
        short_rec[z64 + 4..z64 + 12].copy_from_slice(&43u64.to_le_bytes());
        cases.push(("zip64-eocd-record-size-too-small", short_rec));

        let mut huge_rec = base_zip64.clone();
        huge_rec[z64 + 4..z64 + 12].copy_from_slice(&u64::MAX.to_le_bytes());
        cases.push(("zip64-eocd-record-size-u64-max", huge_rec));

        let mut bad_loc_off = base_zip64.clone();
        let loc = base_zip64.len() - 22 - 20;
        bad_loc_off[loc + 8] ^= 0x01;
        cases.push(("zip64-locator-bad-offset", bad_loc_off));

        let mut bad_loc_disks = base_zip64.clone();
        bad_loc_disks[loc + 16..loc + 20].copy_from_slice(&2u32.to_le_bytes());
        cases.push(("zip64-locator-multi-disk", bad_loc_disks));

        let mut bad_z64_count = base_zip64.clone();
        bad_z64_count[z64 + 32..z64 + 40].copy_from_slice(&99u64.to_le_bytes());
        cases.push(("zip64-eocd-bad-count", bad_z64_count));
    }

    for (label, mutated) in cases {
        let res = run_rewrite_no_panic(&mutated);
        assert!(res.is_err(), "定向破坏用例 `{label}` 必须返回 Err");
    }
}

#[test]
fn prop_adversarial_random_fuzz_and_byte_flips_never_panic() {
    const SEED: u64 = 0xF022_1225_2026_0006;
    let mut rng = Rng::new(SEED);

    let seeds_corpus: Vec<Vec<u8>> = vec![
        build_mixed_zip(&[], &[], false),
        build_mixed_zip(
            &[
                ("001.jpg".to_string(), rng.gen_bytes(64), InputEntryKind::Stored),
                (
                    "002.jpg".to_string(),
                    rng.gen_bytes(192),
                    InputEntryKind::DeflatedDescriptor {
                        signed: true,
                        zip64_desc: false,
                    },
                ),
            ],
            b"",
            false,
        ),
        build_mixed_zip(
            &[(
                "ComicInfo.xml".to_string(),
                b"<ComicInfo />".to_vec(),
                InputEntryKind::DeflatedKnownSize,
            )],
            b"note",
            true,
        ),
    ];

    // A. 对合法 ZIP 施加随机字节翻转、字节删除、随机拼接（300 次）
    for case in 0..300 {
        let mut blob = rng.choose(&seeds_corpus).clone();
        let ops = rng.range_usize(1, 4);
        for _ in 0..ops {
            match rng.next_usize(4) {
                0 if !blob.is_empty() => {
                    let idx = rng.next_usize(blob.len());
                    blob[idx] ^= 1u8 << rng.next_usize(8);
                }
                1 if !blob.is_empty() => {
                    let idx = rng.next_usize(blob.len());
                    blob[idx] = rng.next_u32() as u8;
                }
                2 if blob.len() > 1 => {
                    let idx = rng.next_usize(blob.len());
                    blob.remove(idx);
                }
                _ => {
                    let extra_len = rng.range_usize(1, 16);
                    let extra = rng.gen_bytes(extra_len);
                    let idx = rng.next_usize(blob.len() + 1);
                    blob.splice(idx..idx, extra);
                }
            }
        }

        let res = run_rewrite_no_panic(&blob);
        // 如果随机改到了不影响结构合法性的非关键字段（例如 DOS 时间戳或注释文本），
        // 产出本身必须是完全合法的可解析 ZIP，且 ComicInfo 恒为第 0 条。
        if let Ok(out) = res {
            let ctx = format!("fuzz-mutation seed=0x{SEED:016x} case={case}");
            let parsed = parse_and_verify_stored_zip(&out, &ctx);
            assert_eq!(parsed.entries[0].name, COMIC_INFO_ENTRY, "{ctx}");
        }
    }

    // B. 纯随机与魔数前缀伪造垃圾流（200 次）—— 必须全部 Err 且绝不 panic
    let prefixes: &[&[u8]] = &[
        b"",
        b"PK",
        b"PK\x03\x04",
        b"PK\x05\x06",
        b"PK\x01\x02",
        b"PK\x06\x06",
        b"PK\x07\x08",
    ];
    for case in 0..200 {
        let prefix = *rng.choose(prefixes);
        let tail_len = rng.next_usize(256);
        let mut blob = prefix.to_vec();
        blob.extend_from_slice(&rng.gen_bytes(tail_len));
        // 避免极小概率恰好凑出合法 22 字节全零空 EOCD
        if blob.len() == 22 && blob.starts_with(b"PK\x05\x06") && blob[4..].iter().all(|&b| b == 0)
        {
            blob[21] = 1;
        }
        let res = run_rewrite_no_panic(&blob);
        assert!(
            res.is_err(),
            "random-garbage seed=0x{SEED:016x} case={case} len={} 不应被当成合法 ZIP",
            blob.len()
        );
    }
}

#[test]
fn prop_adversarial_path_traversal_and_unsafe_names_rejected_in_writer_and_rewriter() {
    const SEED: u64 = 0x5041_7448_7241_0007;
    let mut rng = Rng::new(SEED);
    let time = EntryTime {
        millis: 1_700_000_000_000,
        utc_offset_seconds: 28_800,
    };

    let mut unsafe_names: Vec<String> = vec![
        "".to_string(),
        "/etc/passwd".to_string(),
        "\\windows\\system32\\cmd.exe".to_string(),
        "C:\\evil.jpg".to_string(),
        "C:/evil.jpg".to_string(),
        "dir/file:stream.jpg".to_string(),
        ".".to_string(),
        "..".to_string(),
        "../escape.jpg".to_string(),
        "..\\escape.jpg".to_string(),
        "a/../b.jpg".to_string(),
        "a/./b.jpg".to_string(),
        "a/..".to_string(),
        "a/.".to_string(),
        "a//b.jpg".to_string(),
        "a\\\\b.jpg".to_string(),
        "a\\".to_string(),
        "../ComicInfo.xml".to_string(),
        "/ComicInfo.xml".to_string(),
        "dir/../../ComicInfo.xml".to_string(),
    ];

    // 再生成一批带随机 CJK 前缀的穿越路径
    for _ in 0..40 {
        let seg = *rng.choose(SAFE_SEGMENTS);
        let pattern = match rng.next_usize(6) {
            0 => format!("/{seg}/001.jpg"),
            1 => format!("\\{seg}\\001.jpg"),
            2 => format!("{seg}/../001.jpg"),
            3 => format!("{seg}\\..\\001.jpg"),
            4 => format!("{seg}//001.jpg"),
            _ => format!("{seg}:001.jpg"),
        };
        unsafe_names.push(pattern);
    }

    for bad_name in &unsafe_names {
        // 1. write_cbz 必须在写第一字节前、打开任何页流前拒绝
        let mut plan = vec![
            CbzPage::new("p1", "001.jpg"),
            CbzPage::new("bad", bad_name.clone()),
            CbzPage::new("p2", "002.jpg"),
        ];
        rng.shuffle(&mut plan);
        let mut out = Vec::new();
        let mut opened = 0usize;
        let err = write_cbz(
            &mut out,
            "<ComicInfo />",
            &plan,
            &mut |_: &str| {
                opened += 1;
                Some(Box::new(Cursor::new(b"x".to_vec())) as Box<dyn Read>)
            },
            time,
            pixfold_core::writer::SINGLE_PASS_LIMIT_BYTES,
            |_, _| Ok(()),
        )
        .unwrap_err();
        assert!(
            matches!(
                err,
                CoreError::EmptyEntryName | CoreError::UnsafeEntryPath(_)
            ),
            "write_cbz 应对 `{bad_name}` 报路径非法，实际：{err}"
        );
        assert!(out.is_empty(), "write_cbz 拒绝 `{bad_name}` 前不得写出字节");
        assert_eq!(opened, 0, "write_cbz 拒绝 `{bad_name}` 前不得打开页流");

        // 2. rewrite_cbz 在遇到含非法路径条目的输入 ZIP 时必须返回 Err 且绝不 panic
        let malicious_zip = build_mixed_zip(
            &[
                ("001.jpg".to_string(), b"ok".to_vec(), InputEntryKind::Stored),
                (bad_name.clone(), b"evil".to_vec(), InputEntryKind::Stored),
            ],
            &[],
            false,
        );
        let rw_err = run_rewrite_no_panic(&malicious_zip).unwrap_err();
        assert!(
            matches!(
                rw_err,
                CoreError::EmptyEntryName | CoreError::UnsafeEntryPath(_)
            ),
            "rewrite_cbz 应对 `{bad_name}` 报路径非法，实际：{rw_err}"
        );
    }
}

#[test]
fn regression_zero_byte_deflated_entry_with_zip64_and_narrow_descriptors() {
    let time = EntryTime {
        millis: 1_700_000_000_000,
        utc_offset_seconds: 28_800,
    };
    let spill = MemorySpill;

    // 覆盖 0 字节 DEFLATED 条目在「有/无签名 × 32 位窄描述符/64 位 Zip64 描述符 × 后接条目/后接中央目录」全部组合
    for signed in [false, true] {
        for zip64_desc in [false, true] {
            let entries_mid = vec![
                (
                    "000-empty.jpg".to_string(),
                    Vec::new(),
                    InputEntryKind::DeflatedDescriptor { signed, zip64_desc },
                ),
                (
                    "001-next.jpg".to_string(),
                    b"after-empty-entry".to_vec(),
                    InputEntryKind::Stored,
                ),
            ];
            let entries_last = vec![
                (
                    "001-first.jpg".to_string(),
                    b"before-empty-entry".to_vec(),
                    InputEntryKind::Stored,
                ),
                (
                    "002-empty-last.jpg".to_string(),
                    Vec::new(),
                    InputEntryKind::DeflatedDescriptor { signed, zip64_desc },
                ),
            ];

            for (label, input_entries, expected_names) in [
                (
                    "empty-before-local",
                    entries_mid,
                    vec!["ComicInfo.xml", "000-empty.jpg", "001-next.jpg"],
                ),
                (
                    "empty-before-central",
                    entries_last,
                    vec!["ComicInfo.xml", "001-first.jpg", "002-empty-last.jpg"],
                ),
            ] {
                let raw = build_mixed_zip(&input_entries, &[], zip64_desc);
                let (out, stats) = rewrite_cbz(
                    Cursor::new(raw),
                    Vec::new(),
                    &RewriteOptions::new("<ComicInfo><Title>ok</Title></ComicInfo>", time),
                    Some(&spill),
                    |_, _| Ok(()),
                    || Ok(false),
                )
                .unwrap_or_else(|e| {
                    panic!("{label} signed={signed} zip64_desc={zip64_desc} 失败: {e}")
                });
                assert_eq!(stats.written_entries, expected_names.len());
                let parsed = parse_and_verify_stored_zip(
                    &out,
                    &format!("{label} signed={signed} zip64_desc={zip64_desc}"),
                );
                let got_names: Vec<&str> = parsed.entries.iter().map(|e| e.name.as_str()).collect();
                assert_eq!(got_names, expected_names);
            }
        }
    }
}
