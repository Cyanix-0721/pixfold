//! 转写器的行为测试 —— 逐条对应 Kotlin 侧 `CbzMetaRewriterTest` 的断言。
//!
//! 断言同源，不另立标准。每条注明对应的 Kotlin 测试。

use pixfold_core::{EntryTime, MemorySpill, RewriteOptions, rewrite_cbz};
use std::io::Cursor;
use std::sync::Arc;
use std::sync::atomic::{AtomicBool, AtomicUsize, Ordering};

const TIME: EntryTime = EntryTime {
    millis: 1_700_000_000_000,
    utc_offset_seconds: 28_800,
};

/// 造一个 ZIP（全 STORED），供转写测试当输入。
///
/// 自己拼字节而不是引 crate：与 crate 零依赖约定一致，也让「输入是独立产生的」成立。
fn zipped(entries: &[(&str, &[u8])]) -> Vec<u8> {
    let mut out = Vec::new();
    let mut central: Vec<(Vec<u8>, u32, u32, u64)> = Vec::new();
    for (name, data) in entries {
        let offset = out.len() as u64;
        let crc = pixfold_core::crc32::crc32(data);
        let name_bytes = name.as_bytes();
        out.extend_from_slice(&0x0403_4b50u32.to_le_bytes());
        out.extend_from_slice(&10u16.to_le_bytes());
        out.extend_from_slice(&0x0800u16.to_le_bytes());
        out.extend_from_slice(&0u16.to_le_bytes());
        out.extend_from_slice(&0u32.to_le_bytes());
        out.extend_from_slice(&crc.to_le_bytes());
        out.extend_from_slice(&(data.len() as u32).to_le_bytes());
        out.extend_from_slice(&(data.len() as u32).to_le_bytes());
        out.extend_from_slice(&(name_bytes.len() as u16).to_le_bytes());
        out.extend_from_slice(&0u16.to_le_bytes());
        out.extend_from_slice(name_bytes);
        out.extend_from_slice(data);
        central.push((name_bytes.to_vec(), crc, data.len() as u32, offset));
    }
    let cd_offset = out.len() as u64;
    let mut cd_size = 0u64;
    for (name, crc, size, offset) in &central {
        let start = out.len();
        out.extend_from_slice(&0x0201_4b50u32.to_le_bytes());
        out.extend_from_slice(&10u16.to_le_bytes());
        out.extend_from_slice(&10u16.to_le_bytes());
        out.extend_from_slice(&0x0800u16.to_le_bytes());
        out.extend_from_slice(&0u16.to_le_bytes());
        out.extend_from_slice(&0u32.to_le_bytes());
        out.extend_from_slice(&crc.to_le_bytes());
        out.extend_from_slice(&size.to_le_bytes());
        out.extend_from_slice(&size.to_le_bytes());
        out.extend_from_slice(&(name.len() as u16).to_le_bytes());
        out.extend_from_slice(&0u16.to_le_bytes());
        out.extend_from_slice(&0u16.to_le_bytes());
        out.extend_from_slice(&0u16.to_le_bytes());
        out.extend_from_slice(&0u16.to_le_bytes());
        out.extend_from_slice(&0u32.to_le_bytes());
        out.extend_from_slice(&(*offset as u32).to_le_bytes());
        out.extend_from_slice(name);
        cd_size += (out.len() - start) as u64;
    }
    out.extend_from_slice(&0x0605_4b50u32.to_le_bytes());
    out.extend_from_slice(&0u16.to_le_bytes());
    out.extend_from_slice(&0u16.to_le_bytes());
    out.extend_from_slice(&(central.len() as u16).to_le_bytes());
    out.extend_from_slice(&(central.len() as u16).to_le_bytes());
    out.extend_from_slice(&(cd_size as u32).to_le_bytes());
    out.extend_from_slice(&(cd_offset as u32).to_le_bytes());
    out.extend_from_slice(&0u16.to_le_bytes());
    out
}

fn raw_local_header(
    name: &str,
    flags: u16,
    method: u16,
    crc: u32,
    compressed_size: u32,
    uncompressed_size: u32,
    payload: &[u8],
) -> Vec<u8> {
    raw_local_header_bytes(
        name.as_bytes(),
        flags,
        method,
        crc,
        compressed_size,
        uncompressed_size,
        payload,
    )
}

fn raw_local_header_bytes(
    name: &[u8],
    flags: u16,
    method: u16,
    crc: u32,
    compressed_size: u32,
    uncompressed_size: u32,
    payload: &[u8],
) -> Vec<u8> {
    let mut out = Vec::new();
    out.extend_from_slice(&0x0403_4b50u32.to_le_bytes());
    out.extend_from_slice(&20u16.to_le_bytes());
    out.extend_from_slice(&flags.to_le_bytes());
    out.extend_from_slice(&method.to_le_bytes());
    out.extend_from_slice(&0u32.to_le_bytes());
    out.extend_from_slice(&crc.to_le_bytes());
    out.extend_from_slice(&compressed_size.to_le_bytes());
    out.extend_from_slice(&uncompressed_size.to_le_bytes());
    out.extend_from_slice(&(name.len() as u16).to_le_bytes());
    out.extend_from_slice(&0u16.to_le_bytes());
    out.extend_from_slice(name);
    out.extend_from_slice(payload);
    out
}

#[allow(clippy::too_many_arguments)]
fn raw_local_header_with_extra(
    name: &str,
    version: u16,
    flags: u16,
    method: u16,
    crc: u32,
    compressed_size: u32,
    uncompressed_size: u32,
    extra: &[u8],
    payload: &[u8],
) -> Vec<u8> {
    let name = name.as_bytes();
    let mut out = Vec::new();
    out.extend_from_slice(&0x0403_4b50u32.to_le_bytes());
    out.extend_from_slice(&version.to_le_bytes());
    out.extend_from_slice(&flags.to_le_bytes());
    out.extend_from_slice(&method.to_le_bytes());
    out.extend_from_slice(&0u32.to_le_bytes());
    out.extend_from_slice(&crc.to_le_bytes());
    out.extend_from_slice(&compressed_size.to_le_bytes());
    out.extend_from_slice(&uncompressed_size.to_le_bytes());
    out.extend_from_slice(&(name.len() as u16).to_le_bytes());
    out.extend_from_slice(&(extra.len() as u16).to_le_bytes());
    out.extend_from_slice(name);
    out.extend_from_slice(extra);
    out.extend_from_slice(payload);
    out
}

fn raw_zip(mut parts: Vec<u8>) -> Vec<u8> {
    parts.extend_from_slice(&0x0605_4b50u32.to_le_bytes());
    parts.extend_from_slice(&[0u8; 18]);
    parts
}

fn raw_central_entry(name: &[u8], extra: &[u8], comment: &[u8]) -> Vec<u8> {
    raw_central_entry_with_fields(name, 0, 0, 0, 0, 0, extra, comment)
}

#[allow(clippy::too_many_arguments)]
fn raw_central_entry_with_fields(
    name: &[u8],
    crc: u32,
    compressed_size: u32,
    uncompressed_size: u32,
    local_offset: u32,
    disk_start: u16,
    extra: &[u8],
    comment: &[u8],
) -> Vec<u8> {
    let mut out = Vec::new();
    out.extend_from_slice(&0x0201_4b50u32.to_le_bytes());
    out.extend_from_slice(&20u16.to_le_bytes());
    out.extend_from_slice(&20u16.to_le_bytes());
    out.extend_from_slice(&0u16.to_le_bytes());
    out.extend_from_slice(&0u16.to_le_bytes());
    out.extend_from_slice(&0u32.to_le_bytes());
    out.extend_from_slice(&crc.to_le_bytes());
    out.extend_from_slice(&compressed_size.to_le_bytes());
    out.extend_from_slice(&uncompressed_size.to_le_bytes());
    out.extend_from_slice(&(name.len() as u16).to_le_bytes());
    out.extend_from_slice(&(extra.len() as u16).to_le_bytes());
    out.extend_from_slice(&(comment.len() as u16).to_le_bytes());
    out.extend_from_slice(&disk_start.to_le_bytes());
    out.extend_from_slice(&0u16.to_le_bytes());
    out.extend_from_slice(&0u32.to_le_bytes());
    out.extend_from_slice(&local_offset.to_le_bytes());
    out.extend_from_slice(name);
    out.extend_from_slice(extra);
    out.extend_from_slice(comment);
    out
}

fn raw_eocd(count: u16, cd_size: u32, cd_offset: u32, comment: &[u8]) -> Vec<u8> {
    let mut out = Vec::new();
    out.extend_from_slice(&0x0605_4b50u32.to_le_bytes());
    out.extend_from_slice(&0u16.to_le_bytes());
    out.extend_from_slice(&0u16.to_le_bytes());
    out.extend_from_slice(&count.to_le_bytes());
    out.extend_from_slice(&count.to_le_bytes());
    out.extend_from_slice(&cd_size.to_le_bytes());
    out.extend_from_slice(&cd_offset.to_le_bytes());
    out.extend_from_slice(&(comment.len() as u16).to_le_bytes());
    out.extend_from_slice(comment);
    out
}

fn raw_zip_with_central(mut local: Vec<u8>, names: &[&str], comment: &[u8]) -> Vec<u8> {
    let cd_offset = local.len() as u32;
    let central_entries = local_central_entries(&local, names);
    let mut central = Vec::new();
    for entry in &central_entries {
        central.extend_from_slice(entry);
    }
    local.extend_from_slice(&central);
    local.extend_from_slice(&raw_eocd(
        names.len() as u16,
        central.len() as u32,
        cd_offset,
        comment,
    ));
    local
}

fn raw_zip_with_central_entries(
    mut local: Vec<u8>,
    central_entries: &[Vec<u8>],
    comment: &[u8],
) -> Vec<u8> {
    let cd_offset = local.len() as u32;
    let mut central = Vec::new();
    for entry in central_entries {
        central.extend_from_slice(entry);
    }
    local.extend_from_slice(&central);
    local.extend_from_slice(&raw_eocd(
        central_entries.len() as u16,
        central.len() as u32,
        cd_offset,
        comment,
    ));
    local
}

fn raw_zip64_tail_entries(central_entries: &[Vec<u8>], cd_offset: u64) -> Vec<u8> {
    let mut tail = Vec::new();
    let mut central_size = 0u64;
    for entry in central_entries {
        central_size += entry.len() as u64;
        tail.extend_from_slice(entry);
    }
    let zip64_offset = cd_offset + central_size;
    tail.extend_from_slice(&0x0606_4b50u32.to_le_bytes());
    tail.extend_from_slice(&44u64.to_le_bytes());
    tail.extend_from_slice(&45u16.to_le_bytes());
    tail.extend_from_slice(&45u16.to_le_bytes());
    tail.extend_from_slice(&0u32.to_le_bytes());
    tail.extend_from_slice(&0u32.to_le_bytes());
    tail.extend_from_slice(&(central_entries.len() as u64).to_le_bytes());
    tail.extend_from_slice(&(central_entries.len() as u64).to_le_bytes());
    tail.extend_from_slice(&central_size.to_le_bytes());
    tail.extend_from_slice(&cd_offset.to_le_bytes());
    tail.extend_from_slice(&0x0706_4b50u32.to_le_bytes());
    tail.extend_from_slice(&0u32.to_le_bytes());
    tail.extend_from_slice(&zip64_offset.to_le_bytes());
    tail.extend_from_slice(&1u32.to_le_bytes());
    tail.extend_from_slice(&0x0605_4b50u32.to_le_bytes());
    tail.extend_from_slice(&0u16.to_le_bytes());
    tail.extend_from_slice(&0u16.to_le_bytes());
    tail.extend_from_slice(&0xFFFFu16.to_le_bytes());
    tail.extend_from_slice(&0xFFFFu16.to_le_bytes());
    tail.extend_from_slice(&0xFFFF_FFFFu32.to_le_bytes());
    tail.extend_from_slice(&0xFFFF_FFFFu32.to_le_bytes());
    tail.extend_from_slice(&0u16.to_le_bytes());
    tail
}

fn raw_zip_with_zip64_tail(mut local: Vec<u8>, names: &[&str]) -> Vec<u8> {
    let cd_offset = local.len() as u64;
    let central_entries = local_central_entries(&local, names);
    let mut central = Vec::new();
    for entry in &central_entries {
        central.extend_from_slice(entry);
    }
    local.extend_from_slice(&central);
    let zip64_offset = local.len() as u64;
    local.extend_from_slice(&0x0606_4b50u32.to_le_bytes());
    local.extend_from_slice(&44u64.to_le_bytes());
    local.extend_from_slice(&45u16.to_le_bytes());
    local.extend_from_slice(&45u16.to_le_bytes());
    local.extend_from_slice(&0u32.to_le_bytes());
    local.extend_from_slice(&0u32.to_le_bytes());
    local.extend_from_slice(&(names.len() as u64).to_le_bytes());
    local.extend_from_slice(&(names.len() as u64).to_le_bytes());
    local.extend_from_slice(&(central.len() as u64).to_le_bytes());
    local.extend_from_slice(&cd_offset.to_le_bytes());
    local.extend_from_slice(&0x0706_4b50u32.to_le_bytes());
    local.extend_from_slice(&0u32.to_le_bytes());
    local.extend_from_slice(&zip64_offset.to_le_bytes());
    local.extend_from_slice(&1u32.to_le_bytes());
    local.extend_from_slice(&0x0605_4b50u32.to_le_bytes());
    local.extend_from_slice(&0u16.to_le_bytes());
    local.extend_from_slice(&0u16.to_le_bytes());
    local.extend_from_slice(&0xFFFFu16.to_le_bytes());
    local.extend_from_slice(&0xFFFFu16.to_le_bytes());
    local.extend_from_slice(&0xFFFF_FFFFu32.to_le_bytes());
    local.extend_from_slice(&0xFFFF_FFFFu32.to_le_bytes());
    local.extend_from_slice(&0u16.to_le_bytes());
    local
}

fn local_central_entries(local: &[u8], names: &[&str]) -> Vec<Vec<u8>> {
    let mut entries = Vec::new();
    let mut pos = 0usize;
    for name in names {
        assert!(pos + 30 <= local.len(), "测试构造的本地文件头不足 30 字节");
        assert_eq!(
            u32::from_le_bytes(local[pos..pos + 4].try_into().unwrap()),
            0x0403_4b50,
            "测试构造的本地头签名异常"
        );
        let flags = u16::from_le_bytes(local[pos + 6..pos + 8].try_into().unwrap());
        assert_eq!(flags & 0x0008, 0, "该 helper 只用于无数据描述符的测试包");
        let crc = u32::from_le_bytes(local[pos + 14..pos + 18].try_into().unwrap());
        let compressed_size = u32::from_le_bytes(local[pos + 18..pos + 22].try_into().unwrap());
        let uncompressed_size = u32::from_le_bytes(local[pos + 22..pos + 26].try_into().unwrap());
        assert_ne!(compressed_size, u32::MAX);
        assert_ne!(uncompressed_size, u32::MAX);
        let name_len = u16::from_le_bytes(local[pos + 26..pos + 28].try_into().unwrap()) as usize;
        let extra_len = u16::from_le_bytes(local[pos + 28..pos + 30].try_into().unwrap()) as usize;
        let name_start = pos + 30;
        let name_end = name_start + name_len;
        assert!(name_end <= local.len());
        assert_eq!(&local[name_start..name_end], name.as_bytes());
        entries.push(raw_central_entry_with_fields(
            &local[name_start..name_end],
            crc,
            compressed_size,
            uncompressed_size,
            pos as u32,
            0,
            &[],
            &[],
        ));
        pos = name_end + extra_len + compressed_size as usize;
    }
    entries
}

fn central_entry_for_deflated(
    name: &str,
    payload: &[u8],
    compressed_size: usize,
    local_offset: usize,
) -> Vec<u8> {
    raw_central_entry_with_fields(
        name.as_bytes(),
        pixfold_core::crc32::crc32(payload),
        compressed_size as u32,
        payload.len() as u32,
        local_offset as u32,
        0,
        &[],
        &[],
    )
}

fn deflated_entry(name: &str, payload: &[u8], signed_descriptor: bool) -> Vec<u8> {
    use std::io::Write as _;

    let mut enc = flate2::write::DeflateEncoder::new(Vec::new(), flate2::Compression::default());
    enc.write_all(payload).unwrap();
    let compressed = enc.finish().unwrap();
    let mut out = raw_local_header(name, 0x0008, 8, 0, 0, 0, &compressed);
    if signed_descriptor {
        out.extend_from_slice(&0x0807_4b50u32.to_le_bytes());
    }
    out.extend_from_slice(&pixfold_core::crc32::crc32(payload).to_le_bytes());
    out.extend_from_slice(&(compressed.len() as u32).to_le_bytes());
    out.extend_from_slice(&(payload.len() as u32).to_le_bytes());
    out
}

fn deflated_len(payload: &[u8]) -> usize {
    use std::io::Write as _;

    let mut enc = flate2::write::DeflateEncoder::new(Vec::new(), flate2::Compression::default());
    enc.write_all(payload).unwrap();
    enc.finish().unwrap().len()
}

fn deflated_entry_with_descriptor(
    name: &str,
    payload: &[u8],
    version: u16,
    include_zip64_extra: bool,
    signed_descriptor: bool,
    zip64_descriptor: bool,
) -> Vec<u8> {
    use std::io::Write as _;

    let mut enc = flate2::write::DeflateEncoder::new(Vec::new(), flate2::Compression::default());
    enc.write_all(payload).unwrap();
    let compressed = enc.finish().unwrap();
    let mut extra = Vec::new();
    if include_zip64_extra {
        extra.extend_from_slice(&1u16.to_le_bytes());
        extra.extend_from_slice(&16u16.to_le_bytes());
        extra.extend_from_slice(&(payload.len() as u64).to_le_bytes());
        extra.extend_from_slice(&(compressed.len() as u64).to_le_bytes());
    }
    let mut out =
        raw_local_header_with_extra(name, version, 0x0008, 8, 0, 0, 0, &extra, &compressed);
    if signed_descriptor {
        out.extend_from_slice(&0x0807_4b50u32.to_le_bytes());
    }
    out.extend_from_slice(&pixfold_core::crc32::crc32(payload).to_le_bytes());
    if zip64_descriptor {
        out.extend_from_slice(&(compressed.len() as u64).to_le_bytes());
        out.extend_from_slice(&(payload.len() as u64).to_le_bytes());
    } else {
        out.extend_from_slice(&(compressed.len() as u32).to_le_bytes());
        out.extend_from_slice(&(payload.len() as u32).to_le_bytes());
    }
    out
}

/// 用**中央目录**读条目名 —— 与真实阅读器的读法一致。
fn names(bytes: &[u8]) -> Vec<String> {
    let mut out = Vec::new();
    let mut pos = 0usize;
    while pos + 46 <= bytes.len() {
        let sig = u32::from_le_bytes(bytes[pos..pos + 4].try_into().unwrap());
        if sig != 0x0201_4b50 {
            pos += 1;
            continue;
        }
        let name_len = u16::from_le_bytes(bytes[pos + 28..pos + 30].try_into().unwrap()) as usize;
        let extra_len = u16::from_le_bytes(bytes[pos + 30..pos + 32].try_into().unwrap()) as usize;
        let comment_len =
            u16::from_le_bytes(bytes[pos + 32..pos + 34].try_into().unwrap()) as usize;
        let start = pos + 46;
        out.push(String::from_utf8_lossy(&bytes[start..start + name_len]).into_owned());
        pos = start + name_len + extra_len + comment_len;
    }
    out
}

fn rewrite(input: &[u8], xml: &str, spill: Option<&dyn pixfold_core::SpillStore>) -> Vec<u8> {
    let mut out = Vec::new();
    rewrite_cbz(
        Cursor::new(input.to_vec()),
        &mut out,
        &RewriteOptions::new(xml, TIME),
        spill,
        |_, _| Ok(()),
        || Ok(false),
    )
    .unwrap();
    out
}

// T1（对应 `an empty archive still yields exactly one ComicInfo`）
#[test]
fn an_empty_archive_still_yields_exactly_one_comic_info() {
    let out = rewrite(&zipped(&[]), "<ComicInfo />", None);
    assert_eq!(names(&out), vec!["ComicInfo.xml"]);
}

// T2（对应 `an old ComicInfo in the middle lands first and the rest keep order`）
#[test]
fn an_old_comic_info_in_the_middle_lands_first_and_the_rest_keep_order() {
    let src = zipped(&[
        ("001.jpg", b"A"),
        ("002.jpg", b"B"),
        ("ComicInfo.xml", b"<old/>"),
        ("003.jpg", b"C"),
    ]);
    assert_eq!(
        names(&rewrite(&src, "<ComicInfo />", None)),
        vec!["ComicInfo.xml", "001.jpg", "002.jpg", "003.jpg"]
    );
}

// T3（对应 `two ComicInfo variants collapse into one`）
#[test]
fn two_comic_info_variants_collapse_into_one() {
    let src = zipped(&[
        ("ComicInfo.xml", b"<a/>"),
        ("001.jpg", b"A"),
        ("comicinfo.xml", b"<b/>"),
    ]);
    let out = names(&rewrite(&src, "<ComicInfo />", None));
    assert_eq!(
        out.iter()
            .filter(|n| n.eq_ignore_ascii_case("ComicInfo.xml"))
            .count(),
        1
    );
    assert_eq!(out, vec!["ComicInfo.xml", "001.jpg"]);
}

// T5（对应 `every output entry is stored`）
#[test]
fn every_output_entry_is_stored() {
    let src = zipped(&[("001.jpg", b"A"), ("002.jpg", b"BB")]);
    let out = rewrite(&src, "<ComicInfo />", None);
    let mut pos = 0usize;
    while pos + 30 <= out.len() {
        let sig = u32::from_le_bytes(out[pos..pos + 4].try_into().unwrap());
        if sig != 0x0403_4b50 {
            break;
        }
        let method = u16::from_le_bytes(out[pos + 8..pos + 10].try_into().unwrap());
        let size = u32::from_le_bytes(out[pos + 18..pos + 22].try_into().unwrap()) as usize;
        let name_len = u16::from_le_bytes(out[pos + 26..pos + 28].try_into().unwrap()) as usize;
        let extra_len = u16::from_le_bytes(out[pos + 28..pos + 30].try_into().unwrap()) as usize;
        let name = String::from_utf8_lossy(&out[pos + 30..pos + 30 + name_len]).into_owned();
        assert_eq!(method, 0, "条目必须是 STORED：{name}");
        pos += 30 + name_len + extra_len + size;
    }
}

// T8（对应 `deflated input without a spill dir is rejected`）
#[test]
fn a_size_unknown_entry_without_a_spill_store_is_rejected() {
    // 造一个带数据描述符（bit 3）的条目：头里的 size 是 0，真实大小在数据之后。
    let mut src = Vec::new();
    src.extend_from_slice(&0x0403_4b50u32.to_le_bytes());
    src.extend_from_slice(&20u16.to_le_bytes());
    src.extend_from_slice(&0x0008u16.to_le_bytes());
    src.extend_from_slice(&8u16.to_le_bytes());
    src.extend_from_slice(&0u32.to_le_bytes());
    src.extend_from_slice(&0u32.to_le_bytes());
    src.extend_from_slice(&0u32.to_le_bytes());
    src.extend_from_slice(&0u32.to_le_bytes());
    src.extend_from_slice(&3u16.to_le_bytes());
    src.extend_from_slice(&0u16.to_le_bytes());
    src.extend_from_slice(b"a.b");
    src.extend_from_slice(b"xyz");
    let err = rewrite_cbz(
        Cursor::new(src),
        &mut Vec::new(),
        &RewriteOptions::new("<ComicInfo />", TIME),
        None,
        |_, _| Ok(()),
        || Ok(false),
    )
    .unwrap_err();
    assert!(
        err.to_string().contains("大小未知"),
        "应报大小未知，实际：{err}"
    );
}

// T8b（对应 `a file that is not a zip is rejected instead of being silently emptied`）
#[test]
fn a_file_that_is_not_a_zip_is_rejected_before_writing_anything() {
    // 真机缺陷（2026-10-27）：非 ZIP 输入被当成「空包」转写，产出只剩 ComicInfo 的包
    // 并报成功，用户原来的内容静默消失。
    let mut out = Vec::new();
    let err = rewrite_cbz(
        Cursor::new(b"not a zip at all".to_vec()),
        &mut out,
        &RewriteOptions::new("<ComicInfo />", TIME),
        None,
        |_, _| Ok(()),
        || Ok(false),
    )
    .unwrap_err();
    assert!(
        err.to_string().contains("不是 ZIP"),
        "应报不是 ZIP，实际：{err}"
    );
    assert!(out.is_empty(), "拒绝时必须一个字节都不写");
}

// T8c（对应 `an empty file is rejected as not a zip`）
#[test]
fn an_empty_file_is_rejected_as_not_a_zip() {
    let mut out = Vec::new();
    let err = rewrite_cbz(
        Cursor::new(Vec::new()),
        &mut out,
        &RewriteOptions::new("<ComicInfo />", TIME),
        None,
        |_, _| Ok(()),
        || Ok(false),
    )
    .unwrap_err();
    assert!(err.to_string().contains("不是 ZIP"));
    assert!(out.is_empty());
}

#[test]
fn an_empty_zip_end_record_shorter_than_22_bytes_is_rejected() {
    for len in [4usize, 21] {
        let mut input = vec![0x50, 0x4B, 0x05, 0x06];
        input.resize(len, 0);
        let mut out = Vec::new();
        let err = rewrite_cbz(
            Cursor::new(input),
            &mut out,
            &RewriteOptions::new("<ComicInfo />", TIME),
            None,
            |_, _| Ok(()),
            || Ok(false),
        )
        .unwrap_err();
        assert!(
            matches!(err, pixfold_core::CoreError::NotAZip { .. }),
            "长度 {len} 的 EOCD 不是合法空 ZIP，实际：{err}"
        );
        assert!(out.is_empty(), "拒绝截断 EOCD 时不能先写 ComicInfo");
    }
}

#[test]
fn a_valid_22_byte_empty_zip_is_accepted() {
    let mut input = vec![0x50, 0x4B, 0x05, 0x06];
    input.extend_from_slice(&[0u8; 18]);
    assert_eq!(
        names(&rewrite(&input, "<ComicInfo />", None)),
        vec!["ComicInfo.xml"]
    );
}

#[test]
fn truncated_end_records_after_entries_are_rejected() {
    let payload = b"A";
    let mut entry = raw_local_header(
        "001.jpg",
        0,
        0,
        pixfold_core::crc32::crc32(payload),
        1,
        1,
        payload,
    );
    entry.extend_from_slice(&0x0605_4b50u32.to_le_bytes());
    let err = rewrite_cbz(
        Cursor::new(entry),
        &mut Vec::new(),
        &RewriteOptions::new("<ComicInfo />", TIME),
        None,
        |_, _| Ok(()),
        || Ok(false),
    )
    .unwrap_err();
    assert!(
        err.to_string().contains("EOCD") || err.to_string().contains("结束"),
        "条目后的 4 字节 EOCD 必须拒绝，实际：{err}"
    );

    let mut entry = raw_local_header(
        "001.jpg",
        0,
        0,
        pixfold_core::crc32::crc32(payload),
        1,
        1,
        payload,
    );
    entry.extend_from_slice(&0x0201_4b50u32.to_le_bytes());
    let err = rewrite_cbz(
        Cursor::new(entry),
        &mut Vec::new(),
        &RewriteOptions::new("<ComicInfo />", TIME),
        None,
        |_, _| Ok(()),
        || Ok(false),
    )
    .unwrap_err();
    assert!(
        err.to_string().contains("中央目录") || err.to_string().contains("结束"),
        "条目后的 4 字节中央目录头必须拒绝，实际：{err}"
    );
}

#[test]
fn a_complete_entry_followed_by_eof_is_rejected() {
    let payload = b"A";
    let input = raw_local_header(
        "001.jpg",
        0,
        0,
        pixfold_core::crc32::crc32(payload),
        1,
        1,
        payload,
    );
    let err = rewrite_cbz(
        Cursor::new(input),
        &mut Vec::new(),
        &RewriteOptions::new("<ComicInfo />", TIME),
        None,
        |_, _| Ok(()),
        || Ok(false),
    )
    .unwrap_err();
    assert!(
        err.to_string().contains("中央目录") || err.to_string().contains("EOCD"),
        "完整条目后直接 EOF 必须拒绝，实际：{err}"
    );
}

#[test]
fn a_central_directory_header_without_its_variable_fields_is_rejected() {
    let payload = b"A";
    let mut input = raw_local_header(
        "001.jpg",
        0,
        0,
        pixfold_core::crc32::crc32(payload),
        1,
        1,
        payload,
    );
    let mut central = raw_central_entry(b"001.jpg", &[], &[]);
    central.truncate(46);
    input.extend_from_slice(&central);
    let err = rewrite_cbz(
        Cursor::new(input),
        &mut Vec::new(),
        &RewriteOptions::new("<ComicInfo />", TIME),
        None,
        |_, _| Ok(()),
        || Ok(false),
    )
    .unwrap_err();
    assert!(
        err.to_string().contains("中央目录"),
        "中央目录固定头后的名字截断必须拒绝，实际：{err}"
    );
}

#[test]
fn a_central_directory_comment_declared_but_missing_is_rejected() {
    let payload = b"A";
    let mut input = raw_local_header(
        "001.jpg",
        0,
        0,
        pixfold_core::crc32::crc32(payload),
        1,
        1,
        payload,
    );
    let mut central = raw_central_entry(b"001.jpg", &[], &[]);
    central[32..34].copy_from_slice(&4u16.to_le_bytes());
    input.extend_from_slice(&central);
    let err = rewrite_cbz(
        Cursor::new(input),
        &mut Vec::new(),
        &RewriteOptions::new("<ComicInfo />", TIME),
        None,
        |_, _| Ok(()),
        || Ok(false),
    )
    .unwrap_err();
    assert!(
        err.to_string().contains("中央目录"),
        "中央目录声明了 comment 但实际缺失时必须拒绝，实际：{err}"
    );
}

#[test]
fn an_eocd_comment_shorter_than_declared_is_rejected() {
    let mut empty = raw_eocd(0, 0, 0, b"");
    let empty_len = empty.len() - 2;
    empty[empty_len..].copy_from_slice(&4u16.to_le_bytes());
    empty.extend_from_slice(b"ok");

    let payload = b"A";
    let local = raw_local_header(
        "001.jpg",
        0,
        0,
        pixfold_core::crc32::crc32(payload),
        1,
        1,
        payload,
    );
    let central = raw_central_entry_with_fields(
        b"001.jpg",
        pixfold_core::crc32::crc32(payload),
        1,
        1,
        0,
        0,
        &[],
        &[],
    );
    let mut non_empty = raw_zip_with_central_entries(local, &[central], b"ok");
    non_empty.truncate(non_empty.len() - 2);

    for (label, input) in [("空包", empty), ("非空包", non_empty)] {
        let err = rewrite_cbz(
            Cursor::new(input),
            &mut Vec::new(),
            &RewriteOptions::new("<ComicInfo />", TIME),
            None,
            |_, _| Ok(()),
            || Ok(false),
        )
        .unwrap_err();
        assert!(
            err.to_string().contains("EOCD") || err.to_string().contains("注释"),
            "{label} EOCD comment 截断必须拒绝，实际：{err}"
        );
    }
}

#[test]
fn central_directory_counts_must_match_local_and_eocd_entries() {
    let payload = b"A";
    let local = raw_local_header(
        "001.jpg",
        0,
        0,
        pixfold_core::crc32::crc32(payload),
        1,
        1,
        payload,
    );

    let mut eocd_mismatch = raw_zip_with_central(local.clone(), &["001.jpg"], &[]);
    let eocd_start = eocd_mismatch.len() - 22;
    eocd_mismatch[eocd_start + 10..eocd_start + 12].copy_from_slice(&2u16.to_le_bytes());
    let err = rewrite_cbz(
        Cursor::new(eocd_mismatch),
        &mut Vec::new(),
        &RewriteOptions::new("<ComicInfo />", TIME),
        None,
        |_, _| Ok(()),
        || Ok(false),
    )
    .unwrap_err();
    assert!(
        err.to_string().contains("条目数"),
        "EOCD 条目数与中央目录不一致必须拒绝，实际：{err}"
    );

    let mut two_local = local.clone();
    two_local.extend_from_slice(&raw_local_header(
        "002.jpg",
        0,
        0,
        pixfold_core::crc32::crc32(b"B"),
        1,
        1,
        b"B",
    ));
    let central = raw_central_entry_with_fields(
        b"001.jpg",
        pixfold_core::crc32::crc32(b"A"),
        1,
        1,
        0,
        0,
        &[],
        &[],
    );
    let cd_offset = two_local.len() as u32;
    two_local.extend_from_slice(&central);
    two_local.extend_from_slice(&raw_eocd(1, central.len() as u32, cd_offset, &[]));
    let err = rewrite_cbz(
        Cursor::new(two_local),
        &mut Vec::new(),
        &RewriteOptions::new("<ComicInfo />", TIME),
        None,
        |_, _| Ok(()),
        || Ok(false),
    )
    .unwrap_err();
    assert!(
        err.to_string().contains("条目数"),
        "本地条目数与中央目录不一致必须拒绝，实际：{err}"
    );
}

#[test]
fn central_directory_metadata_must_match_the_local_header() {
    let payload = b"A";
    let crc = pixfold_core::crc32::crc32(payload);
    let local = raw_local_header("001.jpg", 0, 0, crc, 1, 1, payload);
    let good = raw_central_entry_with_fields(b"001.jpg", crc, 1, 1, 0, 0, &[], &[]);
    let valid = raw_zip_with_central_entries(local.clone(), &[good.clone()], &[]);
    assert_eq!(
        names(&rewrite(&valid, "<ComicInfo />", None)),
        vec!["ComicInfo.xml", "001.jpg"]
    );

    let cases = [
        (
            "条目名不一致",
            raw_central_entry_with_fields(b"002.jpg", crc, 1, 1, 0, 0, &[], &[]),
        ),
        (
            "CRC 不一致",
            raw_central_entry_with_fields(b"001.jpg", crc ^ 1, 1, 1, 0, 0, &[], &[]),
        ),
        (
            "压缩大小不一致",
            raw_central_entry_with_fields(b"001.jpg", crc, 2, 1, 0, 0, &[], &[]),
        ),
        (
            "未压缩大小不一致",
            raw_central_entry_with_fields(b"001.jpg", crc, 1, 2, 0, 0, &[], &[]),
        ),
        (
            "本地头偏移不一致",
            raw_central_entry_with_fields(b"001.jpg", crc, 1, 1, 1, 0, &[], &[]),
        ),
        (
            "分卷号非零",
            raw_central_entry_with_fields(b"001.jpg", crc, 1, 1, 0, 1, &[], &[]),
        ),
    ];
    for (label, record) in cases {
        let input = raw_zip_with_central_entries(local.clone(), &[record], &[]);
        let err = rewrite_cbz(
            Cursor::new(input),
            &mut Vec::new(),
            &RewriteOptions::new("<ComicInfo />", TIME),
            None,
            |_, _| Ok(()),
            || Ok(false),
        )
        .unwrap_err();
        assert!(
            err.to_string().contains("中央目录"),
            "{label} 必须拒绝，实际：{err}"
        );
    }
}

#[test]
fn central_directory_with_more_entries_than_local_headers_is_rejected() {
    let payload = b"A";
    let crc = pixfold_core::crc32::crc32(payload);
    let local = raw_local_header("001.jpg", 0, 0, crc, 1, 1, payload);
    let record = raw_central_entry_with_fields(b"001.jpg", crc, 1, 1, 0, 0, &[], &[]);
    let input = raw_zip_with_central_entries(local, &[record.clone(), record], &[]);
    let err = rewrite_cbz(
        Cursor::new(input),
        &mut Vec::new(),
        &RewriteOptions::new("<ComicInfo />", TIME),
        None,
        |_, _| Ok(()),
        || Ok(false),
    )
    .unwrap_err();
    assert!(
        err.to_string().contains("中央目录"),
        "中央目录条目数大于本地头时必须拒绝，实际：{err}"
    );
}

#[test]
fn eocd_disk_and_central_directory_bounds_are_validated() {
    let payload = b"A";
    let crc = pixfold_core::crc32::crc32(payload);
    let local = raw_local_header("001.jpg", 0, 0, crc, 1, 1, payload);
    let record = raw_central_entry_with_fields(b"001.jpg", crc, 1, 1, 0, 0, &[], &[]);
    let base = raw_zip_with_central_entries(local, &[record], &[]);
    let eocd = base.len() - 22;
    let cd_offset = base[eocd + 16..eocd + 20]
        .try_into()
        .map(u32::from_le_bytes)
        .unwrap();
    let cd_size = base[eocd + 12..eocd + 16]
        .try_into()
        .map(u32::from_le_bytes)
        .unwrap();

    let cases: [(&str, Box<dyn Fn(&mut [u8])>); 5] = [
        (
            "当前分卷号非零",
            Box::new(move |bytes: &mut [u8]| {
                bytes[eocd + 4..eocd + 6].copy_from_slice(&1u16.to_le_bytes());
            }),
        ),
        (
            "中央目录起始分卷跨卷",
            Box::new(move |bytes: &mut [u8]| {
                bytes[eocd + 6..eocd + 8].copy_from_slice(&1u16.to_le_bytes());
            }),
        ),
        (
            "本卷条目数与总条目数不一致",
            Box::new(move |bytes: &mut [u8]| {
                bytes[eocd + 8..eocd + 10].copy_from_slice(&2u16.to_le_bytes());
            }),
        ),
        (
            "中央目录大小不一致",
            Box::new(move |bytes: &mut [u8]| {
                bytes[eocd + 12..eocd + 16].copy_from_slice(&(cd_size + 1).to_le_bytes());
            }),
        ),
        (
            "中央目录偏移不一致",
            Box::new(move |bytes: &mut [u8]| {
                bytes[eocd + 16..eocd + 20].copy_from_slice(&(cd_offset + 1).to_le_bytes());
            }),
        ),
    ];
    for (label, mutate) in cases {
        let mut input = base.clone();
        mutate(&mut input);
        let err = rewrite_cbz(
            Cursor::new(input),
            &mut Vec::new(),
            &RewriteOptions::new("<ComicInfo />", TIME),
            None,
            |_, _| Ok(()),
            || Ok(false),
        )
        .unwrap_err();
        assert!(
            err.to_string().contains("EOCD") || err.to_string().contains("中央目录"),
            "{label} 必须拒绝，实际：{err}"
        );
    }
}

#[test]
fn zip64_locator_and_end_record_fields_are_validated() {
    let payload = b"A";
    let crc = pixfold_core::crc32::crc32(payload);
    let local = raw_local_header("001.jpg", 0, 0, crc, 1, 1, payload);
    let record = raw_central_entry_with_fields(b"001.jpg", crc, 1, 1, 0, 0, &[], &[]);
    let cd_offset = local.len() as u64;
    let base = {
        let mut bytes = local;
        bytes.extend_from_slice(&raw_zip64_tail_entries(
            std::slice::from_ref(&record),
            cd_offset,
        ));
        bytes
    };
    let zip64_offset = base.len() - (56 + 20 + 22);
    let locator_offset = zip64_offset + 56;
    let eocd = locator_offset + 20;
    let cd_size = record.len() as u64;

    let cases: Vec<(&str, Box<dyn Fn(&mut [u8])>)> = vec![
        (
            "Zip64 EOCD 当前分卷号非零",
            Box::new(move |b: &mut [u8]| {
                b[zip64_offset + 16..zip64_offset + 20].copy_from_slice(&1u32.to_le_bytes());
            }),
        ),
        (
            "Zip64 EOCD 中央目录起始分卷跨卷",
            Box::new(move |b: &mut [u8]| {
                b[zip64_offset + 20..zip64_offset + 24].copy_from_slice(&1u32.to_le_bytes());
            }),
        ),
        (
            "Zip64 EOCD 本卷条目数与总条目数不一致",
            Box::new(move |b: &mut [u8]| {
                b[zip64_offset + 24..zip64_offset + 32].copy_from_slice(&2u64.to_le_bytes());
            }),
        ),
        (
            "Zip64 EOCD 中央目录大小不一致",
            Box::new(move |b: &mut [u8]| {
                b[zip64_offset + 40..zip64_offset + 48]
                    .copy_from_slice(&(cd_size + 1).to_le_bytes());
            }),
        ),
        (
            "Zip64 EOCD 中央目录偏移不一致",
            Box::new(move |b: &mut [u8]| {
                b[zip64_offset + 48..zip64_offset + 56]
                    .copy_from_slice(&(cd_offset + 1).to_le_bytes());
            }),
        ),
        (
            "locator 所在分卷非零",
            Box::new(move |b: &mut [u8]| {
                b[locator_offset + 4..locator_offset + 8].copy_from_slice(&1u32.to_le_bytes());
            }),
        ),
        (
            "locator 记录的 Zip64 EOCD 偏移不一致",
            Box::new(move |b: &mut [u8]| {
                b[locator_offset + 8..locator_offset + 16]
                    .copy_from_slice(&(zip64_offset as u64 + 1).to_le_bytes());
            }),
        ),
        (
            "locator 总卷数不为 1",
            Box::new(move |b: &mut [u8]| {
                b[locator_offset + 16..locator_offset + 20].copy_from_slice(&2u32.to_le_bytes());
            }),
        ),
        (
            "EOCD 条目数与 Zip64 EOCD 不一致",
            Box::new(move |b: &mut [u8]| {
                b[eocd + 10..eocd + 12].copy_from_slice(&2u16.to_le_bytes());
            }),
        ),
        (
            "EOCD 中央目录大小与 Zip64 EOCD 不一致",
            Box::new(move |b: &mut [u8]| {
                b[eocd + 12..eocd + 16].copy_from_slice(&0u32.to_le_bytes());
            }),
        ),
        (
            "EOCD 中央目录偏移与 Zip64 EOCD 不一致",
            Box::new(move |b: &mut [u8]| {
                b[eocd + 16..eocd + 20].copy_from_slice(&0u32.to_le_bytes());
            }),
        ),
    ];
    for (label, mutate) in cases {
        let mut input = base.clone();
        mutate(&mut input);
        let err = rewrite_cbz(
            Cursor::new(input),
            &mut Vec::new(),
            &RewriteOptions::new("<ComicInfo />", TIME),
            None,
            |_, _| Ok(()),
            || Ok(false),
        )
        .unwrap_err();
        assert!(
            err.to_string().contains("Zip64")
                || err.to_string().contains("EOCD")
                || err.to_string().contains("中央目录")
                || err.to_string().contains("多卷"),
            "{label} 必须拒绝，实际：{err}"
        );
    }
}

#[test]
fn a_complete_archive_comment_is_accepted() {
    let local = raw_local_header(
        "001.jpg",
        0,
        0,
        pixfold_core::crc32::crc32(b"A"),
        1,
        1,
        b"A",
    );
    let input = raw_zip_with_central(local, &["001.jpg"], b"comment");
    assert_eq!(
        names(&rewrite(&input, "<ComicInfo />", None)),
        vec!["ComicInfo.xml", "001.jpg"]
    );
}

#[test]
fn bytes_after_eocd_are_rejected() {
    let local = raw_local_header(
        "001.jpg",
        0,
        0,
        pixfold_core::crc32::crc32(b"A"),
        1,
        1,
        b"A",
    );
    let complete = raw_zip_with_central(local.clone(), &["001.jpg"], &[]);
    let other = zipped(&[("002.jpg", b"B")]);
    let comment = raw_zip_with_central(local.clone(), &["001.jpg"], b"comment");
    let zip64 = raw_zip_with_zip64_tail(local, &["001.jpg"]);

    let mut concatenated = complete.clone();
    concatenated.extend_from_slice(&other);
    let mut comment_trailing = comment;
    comment_trailing.extend_from_slice(b"x");
    let mut zip64_trailing = zip64;
    zip64_trailing.extend_from_slice(b"x");
    let mut empty_trailing = raw_eocd(0, 0, 0, b"");
    empty_trailing.extend_from_slice(b"x");
    let mut trailing = complete;
    trailing.extend_from_slice(b"GARBAGE!");

    for (label, input) in [
        ("尾随垃圾", trailing),
        ("两个完整包拼接", concatenated),
        ("带 comment 的 EOCD 后尾随", comment_trailing),
        ("Zip64 EOCD 后尾随", zip64_trailing),
        ("空包 EOCD 后尾随", empty_trailing),
    ] {
        let err = rewrite_cbz(
            Cursor::new(input),
            &mut Vec::new(),
            &RewriteOptions::new("<ComicInfo />", TIME),
            None,
            |_, _| Ok(()),
            || Ok(false),
        )
        .unwrap_err();
        assert!(
            err.to_string().contains("EOCD"),
            "{label} 必须拒绝，实际：{err}"
        );
    }
}

#[test]
fn zip64_end_records_with_matching_counts_are_accepted() {
    let local = raw_local_header(
        "001.jpg",
        0,
        0,
        pixfold_core::crc32::crc32(b"A"),
        1,
        1,
        b"A",
    );
    let input = raw_zip_with_zip64_tail(local, &["001.jpg"]);
    assert_eq!(
        names(&rewrite(&input, "<ComicInfo />", None)),
        vec!["ComicInfo.xml", "001.jpg"]
    );
}

#[test]
fn unsafe_entry_paths_are_rejected() {
    for name in [
        "/absolute.jpg",
        "../escape.jpg",
        "pages/../escape.jpg",
        "../ComicInfo.xml",
    ] {
        let src = raw_zip(raw_local_header(
            name,
            0,
            0,
            pixfold_core::crc32::crc32(b"A"),
            1,
            1,
            b"A",
        ));
        let err = rewrite_cbz(
            Cursor::new(src),
            &mut Vec::new(),
            &RewriteOptions::new("<ComicInfo />", TIME),
            None,
            |_, _| Ok(()),
            || Ok(false),
        )
        .unwrap_err();
        assert!(
            err.to_string().contains("Invalid zip entry path"),
            "路径 {name} 必须按 Android ZipPathValidator 拒绝，实际：{err}"
        );
    }
}

#[test]
fn windows_style_and_non_canonical_unsafe_paths_are_rejected() {
    for name in [
        "..\\escape.jpg",
        "C:\\escape.jpg",
        "C:escape.jpg",
        "pages\\..\\escape.jpg",
        "a/./b.jpg",
        "a//b.jpg",
        "./a.jpg",
        "a/.",
        "a\\",
        "\\\\server\\share\\escape.jpg",
    ] {
        let src = zipped(&[(name, b"A")]);
        let err = rewrite_cbz(
            Cursor::new(src),
            &mut Vec::new(),
            &RewriteOptions::new("<ComicInfo />", TIME),
            None,
            |_, _| Ok(()),
            || Ok(false),
        )
        .unwrap_err();
        assert!(
            err.to_string().contains("Invalid zip entry path"),
            "路径 {name} 必须拒绝，实际：{err}"
        );
    }
}

#[test]
fn dot_dot_lookalike_names_are_preserved() {
    let src = zipped(&[
        ("foo..bar.jpg", b"A"),
        ("pages/..hidden.jpg", b"B"),
        ("pages/.../001.jpg", b"C"),
    ]);
    assert_eq!(
        names(&rewrite(&src, "<ComicInfo />", None)),
        vec![
            "ComicInfo.xml",
            "foo..bar.jpg",
            "pages/..hidden.jpg",
            "pages/.../001.jpg"
        ]
    );
}

// T8d（对应 `a file with a zip-like but broken header is rejected too`）
#[test]
fn a_zip_like_but_broken_header_is_rejected_too() {
    let mut fake = vec![0x50, 0x4B, 0x09, 0x09];
    fake.extend_from_slice(&[0u8; 32]);
    let err = rewrite_cbz(
        Cursor::new(fake),
        &mut Vec::new(),
        &RewriteOptions::new("<ComicInfo />", TIME),
        None,
        |_, _| Ok(()),
        || Ok(false),
    )
    .unwrap_err();
    assert!(err.to_string().contains("不是 ZIP"));
}

// T9（对应 `page entry names are preserved verbatim, never renumbered`）
#[test]
fn page_entry_names_are_preserved_verbatim() {
    let src = zipped(&[("007.jpg", b"A"), ("cover.png", b"C")]);
    assert_eq!(
        names(&rewrite(&src, "<ComicInfo />", None)),
        vec!["ComicInfo.xml", "007.jpg", "cover.png"]
    );
}

// T10（对应 `directory entries are dropped from the rewritten archive`）
#[test]
fn directory_entries_are_dropped() {
    let src = zipped(&[("pages/", b""), ("pages/001.jpg", b"A")]);
    assert_eq!(
        names(&rewrite(&src, "<ComicInfo />", None)),
        vec!["ComicInfo.xml", "pages/001.jpg"]
    );
}

// T11（对应 `progress advances once per written entry`）
#[test]
fn progress_advances_once_per_written_entry() {
    let src = zipped(&[("001.jpg", b"A"), ("002.jpg", b"B")]);
    let mut seen = Vec::new();
    let mut out = Vec::new();
    rewrite_cbz(
        Cursor::new(src),
        &mut out,
        &RewriteOptions::new("<ComicInfo />", TIME),
        None,
        |done, _total| {
            seen.push(done);
            Ok(())
        },
        || Ok(false),
    )
    .unwrap();
    assert_eq!(seen, vec![1, 2, 3]);
}

// T13（对应 `large stored entry with known size and crc streams directly without spill`）
#[test]
fn a_large_stored_entry_streams_directly_without_a_spill_store() {
    // spill = None：若没走 STORED 直通，超过 8 MiB 会直接报错。
    let payload: Vec<u8> = (0..(pixfold_core::rewrite::INLINE_LIMIT_BYTES as usize + 4096))
        .map(|i| (i % 251) as u8)
        .collect();
    let src = zipped(&[("001.jpg", &payload), ("ComicInfo.xml", b"<old/>")]);
    let out = rewrite(&src, "<ComicInfo />", None);
    assert_eq!(names(&out), vec!["ComicInfo.xml", "001.jpg"]);
}

// T14（对应 `large deflated entry still spills to disk and rewrites as stored`）
#[test]
fn a_large_entry_beyond_the_inline_limit_spills_and_round_trips() {
    struct CountingSlot {
        data: Vec<u8>,
        read_pos: usize,
        writable: bool,
        reads: Arc<AtomicUsize>,
        discards: Arc<AtomicUsize>,
    }

    impl pixfold_core::spill::SpillSlot for CountingSlot {
        fn write(&mut self, bytes: &[u8]) -> pixfold_core::Result<()> {
            assert!(self.writable, "槽位在 finish_write 之后又被写入");
            self.data.extend_from_slice(bytes);
            Ok(())
        }

        fn finish_write(&mut self) -> pixfold_core::Result<()> {
            self.writable = false;
            self.read_pos = 0;
            Ok(())
        }

        fn read(&mut self, buf: &mut [u8]) -> pixfold_core::Result<usize> {
            self.reads.fetch_add(1, Ordering::SeqCst);
            let mut n = 0;
            while n < buf.len() {
                let Some(byte) = self.data.get(self.read_pos) else {
                    break;
                };
                buf[n] = *byte;
                self.read_pos += 1;
                n += 1;
            }
            Ok(n)
        }

        fn discard(&mut self) {
            self.discards.fetch_add(1, Ordering::SeqCst);
            self.data.clear();
        }
    }

    struct CountingStore {
        creates: Arc<AtomicUsize>,
        reads: Arc<AtomicUsize>,
        discards: Arc<AtomicUsize>,
    }

    impl pixfold_core::SpillStore for CountingStore {
        fn create(&self) -> Option<Box<dyn pixfold_core::spill::SpillSlot + '_>> {
            self.creates.fetch_add(1, Ordering::SeqCst);
            Some(Box::new(CountingSlot {
                data: Vec::new(),
                read_pos: 0,
                writable: true,
                reads: Arc::clone(&self.reads),
                discards: Arc::clone(&self.discards),
            }))
        }
    }

    // 真的做一份 DEFLATED 的条目（带数据描述符 ⇒ 头里 size 未知），压缩后仍 > 8 MiB。
    // 之前这里塞的是原样字节（只为模拟「大小未知」）—— 加了 inflate 之后那样就不合法了。
    use std::io::Write as _;
    let payload: Vec<u8> = (0..(pixfold_core::rewrite::INLINE_LIMIT_BYTES as usize + 4096))
        .map(|i| ((i / 256) % 13) as u8)
        .collect();
    let mut enc = flate2::write::DeflateEncoder::new(Vec::new(), flate2::Compression::default());
    enc.write_all(&payload).unwrap();
    let compressed = enc.finish().unwrap();

    let mut src = Vec::new();
    src.extend_from_slice(&0x0403_4b50u32.to_le_bytes());
    src.extend_from_slice(&20u16.to_le_bytes());
    src.extend_from_slice(&0x0008u16.to_le_bytes());
    src.extend_from_slice(&8u16.to_le_bytes());
    src.extend_from_slice(&0u32.to_le_bytes());
    src.extend_from_slice(&0u32.to_le_bytes());
    src.extend_from_slice(&0u32.to_le_bytes());
    src.extend_from_slice(&0u32.to_le_bytes());
    src.extend_from_slice(&7u16.to_le_bytes());
    src.extend_from_slice(&0u16.to_le_bytes());
    src.extend_from_slice(b"001.jpg");
    src.extend_from_slice(&compressed);
    // 数据描述符
    src.extend_from_slice(&0x0807_4b50u32.to_le_bytes());
    src.extend_from_slice(&pixfold_core::crc32::crc32(&payload).to_le_bytes());
    src.extend_from_slice(&(compressed.len() as u32).to_le_bytes());
    src.extend_from_slice(&(payload.len() as u32).to_le_bytes());
    let central = central_entry_for_deflated("001.jpg", &payload, compressed.len(), 0);
    let src = raw_zip_with_central_entries(src, &[central], &[]);

    let creates = Arc::new(AtomicUsize::new(0));
    let reads = Arc::new(AtomicUsize::new(0));
    let discards = Arc::new(AtomicUsize::new(0));
    let spill = CountingStore {
        creates: Arc::clone(&creates),
        reads: Arc::clone(&reads),
        discards: Arc::clone(&discards),
    };
    let out = rewrite(&src, "<ComicInfo />", Some(&spill));
    assert_eq!(names(&out), vec!["ComicInfo.xml", "001.jpg"]);
    assert_eq!(
        creates.load(Ordering::SeqCst),
        1,
        "大条目必须创建 spill 槽位"
    );
    assert!(
        reads.load(Ordering::SeqCst) > 0,
        "写完大条目后必须从 spill 槽位回读"
    );
    assert_eq!(discards.load(Ordering::SeqCst), 1, "槽位最终必须被丢弃");
}

#[test]
fn an_unsigned_data_descriptor_does_not_leave_its_last_field_in_the_stream() {
    let mut src = deflated_entry("001.jpg", b"payload", false);
    let first_local_len = src.len();
    src.extend_from_slice(&raw_local_header(
        "002.jpg",
        0,
        0,
        pixfold_core::crc32::crc32(b"B"),
        1,
        1,
        b"B",
    ));
    let central = [
        central_entry_for_deflated("001.jpg", b"payload", deflated_len(b"payload"), 0),
        raw_central_entry_with_fields(
            b"002.jpg",
            pixfold_core::crc32::crc32(b"B"),
            1,
            1,
            first_local_len as u32,
            0,
            &[],
            &[],
        ),
    ];
    let src = raw_zip_with_central_entries(src, &central, &[]);
    assert_eq!(
        names(&rewrite(&src, "<ComicInfo />", Some(&MemorySpill))),
        vec!["ComicInfo.xml", "001.jpg", "002.jpg"]
    );
}

#[test]
fn forced_zip64_small_entries_with_8_byte_descriptors_are_rewritten() {
    use std::io::Write as _;

    let payload = b"hello";
    let mut enc = flate2::write::DeflateEncoder::new(Vec::new(), flate2::Compression::default());
    enc.write_all(payload).unwrap();
    let compressed = enc.finish().unwrap();
    let mut extra = Vec::new();
    extra.extend_from_slice(&1u16.to_le_bytes());
    extra.extend_from_slice(&16u16.to_le_bytes());
    extra.extend_from_slice(&(payload.len() as u64).to_le_bytes());
    extra.extend_from_slice(&(compressed.len() as u64).to_le_bytes());

    for signed in [true, false] {
        let mut input = raw_local_header_with_extra(
            "001.jpg",
            45,
            0x0008,
            8,
            0,
            0xFFFF_FFFF,
            0xFFFF_FFFF,
            &extra,
            &compressed,
        );
        if signed {
            input.extend_from_slice(&0x0807_4b50u32.to_le_bytes());
        }
        input.extend_from_slice(&pixfold_core::crc32::crc32(payload).to_le_bytes());
        input.extend_from_slice(&(compressed.len() as u64).to_le_bytes());
        input.extend_from_slice(&(payload.len() as u64).to_le_bytes());
        let central = central_entry_for_deflated("001.jpg", payload, compressed.len(), 0);
        let input = raw_zip_with_central_entries(input, &[central], &[]);

        let out = rewrite(&input, "<ComicInfo />", Some(&MemorySpill));
        assert_eq!(names(&out), vec!["ComicInfo.xml", "001.jpg"]);
        assert!(
            out.windows(payload.len()).any(|window| window == payload),
            "signed={signed} 的输出必须保留解压后的页内容"
        );
    }
}

#[test]
fn a_dropped_forced_zip64_comic_info_is_skipped() {
    let payload = b"<old/>";
    for signed in [false, true] {
        let local =
            deflated_entry_with_descriptor("ComicInfo.xml", payload, 45, true, signed, true);
        let central =
            central_entry_for_deflated("ComicInfo.xml", payload, deflated_len(payload), 0);
        let input = raw_zip_with_central_entries(local, &[central], &[]);
        let out = rewrite(&input, "<ComicInfo />", Some(&MemorySpill));
        assert_eq!(names(&out), vec!["ComicInfo.xml"], "signed={signed}");
        assert!(
            !out.windows(payload.len()).any(|window| window == payload),
            "signed={signed} 旧 ComicInfo 内容不应残留"
        );
    }
}

#[test]
fn a_forced_zip64_entry_beyond_the_inline_limit_spills_and_round_trips() {
    let payload = vec![0u8; 8 * 1024 * 1024 + 1];
    for signed in [true, false] {
        let local = deflated_entry_with_descriptor("001.jpg", &payload, 45, true, signed, true);
        let central = central_entry_for_deflated("001.jpg", &payload, deflated_len(&payload), 0);
        let input = raw_zip_with_central_entries(local, &[central], &[]);
        let out = rewrite(&input, "<ComicInfo />", Some(&MemorySpill));
        assert_eq!(
            names(&out),
            vec!["ComicInfo.xml", "001.jpg"],
            "signed={signed}"
        );
        assert!(
            out.len() > payload.len(),
            "signed={signed} 输出必须包含完整 8 MiB 以上页面"
        );
    }
}

#[test]
fn a_truncated_forced_zip64_descriptor_is_rejected() {
    let payload = b"payload";
    for signed in [false, true] {
        let mut local = deflated_entry_with_descriptor("001.jpg", payload, 45, true, signed, true);
        local.truncate(local.len() - 2);
        let central = central_entry_for_deflated("001.jpg", payload, deflated_len(payload), 0);
        let input = raw_zip_with_central_entries(local, &[central], &[]);
        let err = rewrite_cbz(
            Cursor::new(input),
            &mut Vec::new(),
            &RewriteOptions::new("<ComicInfo />", TIME),
            Some(&MemorySpill),
            |_, _| Ok(()),
            || Ok(false),
        )
        .unwrap_err();
        assert!(
            err.to_string().contains("描述符") || err.to_string().contains("结束"),
            "signed={signed} 截断的强制 Zip64 描述符必须拒绝，实际：{err}"
        );
    }
}

#[test]
fn data_descriptors_of_both_widths_are_selected_by_content_not_header() {
    let payload = b"descriptor payload";
    let cases = [
        ("version 45 / no extra / 32-bit", 45, false, false),
        ("version 45 / zip64 extra / 32-bit", 45, true, false),
        ("version 45 / no extra / 64-bit", 45, false, true),
        ("version 20 / no extra / 32-bit", 20, false, false),
    ];
    for signed in [false, true] {
        for (label, version, include_extra, zip64_descriptor) in cases {
            let local = deflated_entry_with_descriptor(
                "001.jpg",
                payload,
                version,
                include_extra,
                signed,
                zip64_descriptor,
            );
            let central = central_entry_for_deflated("001.jpg", payload, deflated_len(payload), 0);
            let input = raw_zip_with_central_entries(local, &[central], &[]);
            let out = rewrite(&input, "<ComicInfo />", Some(&MemorySpill));
            assert_eq!(
                names(&out),
                vec!["ComicInfo.xml", "001.jpg"],
                "signed={signed} {label}"
            );
            assert!(
                out.windows(payload.len()).any(|window| window == payload),
                "signed={signed} {label} 必须保留解压后的内容"
            );
        }
    }
}

#[test]
fn data_descriptors_with_mismatched_fields_are_rejected_in_both_widths() {
    for signed in [false, true] {
        for zip64_descriptor in [false, true] {
            let original = deflated_entry_with_descriptor(
                "001.jpg",
                b"payload",
                45,
                false,
                signed,
                zip64_descriptor,
            );
            let descriptor_len = match (signed, zip64_descriptor) {
                (false, false) => 12,
                (true, false) => 16,
                (false, true) => 20,
                (true, true) => 24,
            };
            let crc_offset = original.len() - descriptor_len + if signed { 4 } else { 0 };
            for corrupt_crc in [false, true] {
                let mut corrupted = original.clone();
                let offset = if corrupt_crc {
                    crc_offset
                } else {
                    corrupted.len() - 1
                };
                corrupted[offset] ^= 0x01;
                let err = rewrite_cbz(
                    Cursor::new(corrupted),
                    &mut Vec::new(),
                    &RewriteOptions::new("<ComicInfo />", TIME),
                    Some(&MemorySpill),
                    |_, _| Ok(()),
                    || Ok(false),
                )
                .unwrap_err();
                assert!(
                    err.to_string().contains("数据描述符"),
                    "signed={signed} zip64={zip64_descriptor} corrupt_crc={corrupt_crc} 应报描述符不一致，实际：{err}"
                );
            }
        }
    }
}

#[test]
fn data_descriptor_width_probing_does_not_consume_the_next_entry() {
    for signed in [false, true] {
        for (label, version, include_extra, zip64_descriptor) in [
            ("v45-no-extra-32", 45, false, false),
            ("v45-extra-32", 45, true, false),
            ("v45-no-extra-64", 45, false, true),
        ] {
            let first_payload = b"first payload";
            let second_payload = b"second payload";
            let mut local = deflated_entry_with_descriptor(
                "001.jpg",
                first_payload,
                version,
                include_extra,
                signed,
                zip64_descriptor,
            );
            let first_local_len = local.len();
            local.extend_from_slice(&raw_local_header(
                "002.jpg",
                0,
                0,
                pixfold_core::crc32::crc32(second_payload),
                second_payload.len() as u32,
                second_payload.len() as u32,
                second_payload,
            ));
            let central = [
                central_entry_for_deflated(
                    "001.jpg",
                    first_payload,
                    deflated_len(first_payload),
                    0,
                ),
                raw_central_entry_with_fields(
                    b"002.jpg",
                    pixfold_core::crc32::crc32(second_payload),
                    second_payload.len() as u32,
                    second_payload.len() as u32,
                    first_local_len as u32,
                    0,
                    &[],
                    &[],
                ),
            ];
            let input = raw_zip_with_central_entries(local, &central, &[]);
            let out = rewrite(&input, "<ComicInfo />", Some(&MemorySpill));
            assert_eq!(
                names(&out),
                vec!["ComicInfo.xml", "001.jpg", "002.jpg"],
                "signed={signed} {label}"
            );
            assert!(
                out.windows(first_payload.len())
                    .any(|window| window == first_payload),
                "signed={signed} {label} 必须保留第一条目内容"
            );
            assert!(
                out.windows(second_payload.len())
                    .any(|window| window == second_payload),
                "signed={signed} {label} 不能吞掉第二条目字节"
            );
        }
    }
}

#[test]
fn a_data_descriptor_that_does_not_match_the_payload_is_rejected() {
    let mut src = deflated_entry("001.jpg", b"payload", true);
    let crc_offset = src.len() - 12;
    src[crc_offset..crc_offset + 4].copy_from_slice(&0u32.to_le_bytes());
    let src = raw_zip(src);
    let err = rewrite_cbz(
        Cursor::new(src),
        &mut Vec::new(),
        &RewriteOptions::new("<ComicInfo />", TIME),
        Some(&MemorySpill),
        |_, _| Ok(()),
        || Ok(false),
    )
    .unwrap_err();
    assert!(
        err.to_string().contains("数据描述符"),
        "应报描述符不一致，实际：{err}"
    );
}

#[test]
fn a_stored_entry_with_a_data_descriptor_is_rejected() {
    let mut src = raw_local_header("001.jpg", 0x0008, 0, 0, 0, 0, b"A");
    src.extend_from_slice(&0x0807_4b50u32.to_le_bytes());
    src.extend_from_slice(&pixfold_core::crc32::crc32(b"A").to_le_bytes());
    src.extend_from_slice(&1u32.to_le_bytes());
    src.extend_from_slice(&1u32.to_le_bytes());
    src.extend_from_slice(&raw_local_header(
        "002.jpg",
        0,
        0,
        pixfold_core::crc32::crc32(b"B"),
        1,
        1,
        b"B",
    ));
    let src = raw_zip(src);
    let mut out = Vec::new();
    let err = rewrite_cbz(
        Cursor::new(src),
        &mut out,
        &RewriteOptions::new("<ComicInfo />", TIME),
        Some(&MemorySpill),
        |_, _| Ok(()),
        || Ok(false),
    )
    .unwrap_err();
    assert!(
        err.to_string().contains("数据描述符"),
        "应明确拒绝，实际：{err}"
    );
}

#[test]
fn an_entry_name_that_is_not_utf8_is_rejected() {
    let name = [b'c', b'a', b'f', 0x82, b'.', b'j', b'p', b'g'];
    let payload = b"A";
    let src = raw_zip(raw_local_header_bytes(
        &name,
        0,
        0,
        pixfold_core::crc32::crc32(payload),
        1,
        1,
        payload,
    ));
    let err = rewrite_cbz(
        Cursor::new(src),
        &mut Vec::new(),
        &RewriteOptions::new("<ComicInfo />", TIME),
        None,
        |_, _| Ok(()),
        || Ok(false),
    )
    .unwrap_err();
    assert!(
        err.to_string().contains("UTF-8"),
        "应明确拒绝非法 UTF-8，实际：{err}"
    );
}

#[test]
fn an_encrypted_entry_is_rejected_instead_of_becoming_a_fake_plain_entry() {
    let src = raw_zip(raw_local_header("001.jpg", 0x0001, 0, 0, 1, 1, b"A"));
    let err = rewrite_cbz(
        Cursor::new(src),
        &mut Vec::new(),
        &RewriteOptions::new("<ComicInfo />", TIME),
        None,
        |_, _| Ok(()),
        || Ok(false),
    )
    .unwrap_err();
    assert!(
        err.to_string().contains("加密"),
        "应明确拒绝加密条目，实际：{err}"
    );
}

#[test]
fn a_truncated_entry_name_is_rejected() {
    let mut src = raw_local_header("abcd", 0, 0, 0, 0, 0, b"");
    src.truncate(30);
    let err = rewrite_cbz(
        Cursor::new(src),
        &mut Vec::new(),
        &RewriteOptions::new("<ComicInfo />", TIME),
        None,
        |_, _| Ok(()),
        || Ok(false),
    )
    .unwrap_err();
    assert!(err.to_string().contains("结束"), "应报截断，实际：{err}");
}

#[test]
fn a_truncated_data_descriptor_is_rejected() {
    let mut src = raw_local_header("001.jpg", 0x0008, 8, 0, 0, 0, &{
        use std::io::Write as _;
        let mut enc =
            flate2::write::DeflateEncoder::new(Vec::new(), flate2::Compression::default());
        enc.write_all(b"payload").unwrap();
        enc.finish().unwrap()
    });
    src.extend_from_slice(&0x0807_4b50u32.to_le_bytes());
    let err = rewrite_cbz(
        Cursor::new(src),
        &mut Vec::new(),
        &RewriteOptions::new("<ComicInfo />", TIME),
        Some(&MemorySpill),
        |_, _| Ok(()),
        || Ok(false),
    )
    .unwrap_err();
    assert!(err.to_string().contains("结束"), "应报截断，实际：{err}");
}

#[test]
fn a_stored_entry_with_a_bad_crc_is_rejected() {
    let src = raw_zip(raw_local_header("001.jpg", 0, 0, 0, 1, 1, b"A"));
    let err = rewrite_cbz(
        Cursor::new(src),
        &mut Vec::new(),
        &RewriteOptions::new("<ComicInfo />", TIME),
        None,
        |_, _| Ok(()),
        || Ok(false),
    )
    .unwrap_err();
    assert!(
        err.to_string().contains("CRC"),
        "应报 CRC 不匹配，实际：{err}"
    );
}

#[test]
fn a_dropped_stored_entry_with_a_bad_crc_is_rejected() {
    // 旧 ComicInfo 虽会被丢弃，但坏字节不能静默放过：Kotlin 的
    // ZipInputStream.closeEntry() 会校验 CRC，Rust 也必须一致。
    let src = raw_zip(raw_local_header(
        "ComicInfo.xml",
        0,
        0,
        0xDEAD_BEEF,
        3,
        3,
        b"old",
    ));
    let err = rewrite_cbz(
        Cursor::new(src),
        &mut Vec::new(),
        &RewriteOptions::new("<ComicInfo />", TIME),
        None,
        |_, _| Ok(()),
        || Ok(false),
    )
    .unwrap_err();
    assert!(
        err.to_string().contains("CRC"),
        "被丢弃的 STORED 条目也要校验 CRC，实际：{err}"
    );
}

#[test]
fn a_dropped_deflated_entry_with_bad_header_metadata_is_rejected() {
    use std::io::Write as _;

    let payload = b"<old/>";
    let mut enc = flate2::write::DeflateEncoder::new(Vec::new(), flate2::Compression::default());
    enc.write_all(payload).unwrap();
    let compressed = enc.finish().unwrap();
    let wrong_crc = pixfold_core::crc32::crc32(payload) ^ 1;
    let src = raw_zip(raw_local_header(
        "ComicInfo.xml",
        0,
        8,
        wrong_crc,
        compressed.len() as u32,
        payload.len() as u32,
        &compressed,
    ));
    let err = rewrite_cbz(
        Cursor::new(src),
        &mut Vec::new(),
        &RewriteOptions::new("<ComicInfo />", TIME),
        None,
        |_, _| Ok(()),
        || Ok(false),
    )
    .unwrap_err();
    let message = err.to_string();
    assert!(
        message.contains("元数据") || message.contains("CRC"),
        "被丢弃的 DEFLATED 条目也要校验头部元数据，实际：{message}"
    );
}

#[test]
fn duplicate_page_names_are_rejected() {
    // Kotlin 侧 ZipOutputStream 对重名条目抛 ZipException；Rust 写入器也必须拒绝。
    let src = zipped(&[("001.jpg", b"A"), ("001.jpg", b"B")]);
    let err = rewrite_cbz(
        Cursor::new(src),
        &mut Vec::new(),
        &RewriteOptions::new("<ComicInfo />", TIME),
        None,
        |_, _| Ok(()),
        || Ok(false),
    )
    .unwrap_err();
    assert!(
        err.to_string().contains("duplicate entry: 001.jpg"),
        "应报重名条目，实际：{err}"
    );
}

#[test]
fn cancellation_is_checked_before_writing_the_first_entry() {
    let err = rewrite_cbz(
        Cursor::new(zipped(&[])),
        &mut Vec::new(),
        &RewriteOptions::new("<ComicInfo />", TIME),
        None,
        |_, _| Ok(()),
        || Ok(true),
    )
    .unwrap_err();
    assert!(matches!(err, pixfold_core::CoreError::Cancelled));
}

#[test]
fn a_stop_callback_error_prevents_any_output() {
    let mut out = Vec::new();
    let err = rewrite_cbz(
        Cursor::new(zipped(&[])),
        &mut out,
        &RewriteOptions::new("<ComicInfo />", TIME),
        None,
        |_, _| Ok(()),
        || Err(pixfold_core::CoreError::Io("停止信号失败".to_string())),
    )
    .unwrap_err();
    assert!(err.to_string().contains("停止信号失败"));
    assert!(out.is_empty(), "停止信号读取失败时不能先写 ComicInfo");
}

#[test]
fn cancellation_is_checked_after_entries_that_are_only_skipped() {
    let src = zipped(&[("pages/", b"")]);
    let calls = std::cell::Cell::new(0usize);
    let err = rewrite_cbz(
        Cursor::new(src),
        &mut Vec::new(),
        &RewriteOptions::new("<ComicInfo />", TIME),
        None,
        |_, _| Ok(()),
        || {
            let n = calls.get() + 1;
            calls.set(n);
            Ok(n >= 3)
        },
    )
    .unwrap_err();
    assert!(matches!(err, pixfold_core::CoreError::Cancelled));
}

#[test]
fn a_failed_first_spill_write_discards_the_slot() {
    struct FailingSlot {
        discarded: Arc<AtomicBool>,
    }

    impl pixfold_core::spill::SpillSlot for FailingSlot {
        fn write(&mut self, _bytes: &[u8]) -> pixfold_core::Result<()> {
            Err(pixfold_core::CoreError::Io("槽位写满".to_string()))
        }

        fn finish_write(&mut self) -> pixfold_core::Result<()> {
            Ok(())
        }

        fn read(&mut self, _buf: &mut [u8]) -> pixfold_core::Result<usize> {
            Ok(0)
        }

        fn discard(&mut self) {
            self.discarded.store(true, Ordering::SeqCst);
        }
    }

    struct FailingStore {
        discarded: Arc<AtomicBool>,
    }

    impl pixfold_core::SpillStore for FailingStore {
        fn create(&self) -> Option<Box<dyn pixfold_core::spill::SpillSlot + '_>> {
            Some(Box::new(FailingSlot {
                discarded: Arc::clone(&self.discarded),
            }))
        }
    }

    let discarded = Arc::new(AtomicBool::new(false));
    let store = FailingStore {
        discarded: Arc::clone(&discarded),
    };
    let src = raw_zip(deflated_entry("001.jpg", b"payload", true));
    let options = RewriteOptions {
        comic_info_xml: "<ComicInfo />".to_string(),
        time: TIME,
        inline_limit: 1,
    };
    let err = rewrite_cbz(
        Cursor::new(src),
        &mut Vec::new(),
        &options,
        Some(&store),
        |_, _| Ok(()),
        || Ok(false),
    )
    .unwrap_err();
    assert!(err.to_string().contains("槽位写满"));
    assert!(
        discarded.load(Ordering::SeqCst),
        "首次写入失败也必须 discard"
    );
}

// T15（2026-12-16 真机）：被丢弃的旧 ComicInfo.xml 是 DEFLATED + 数据描述符
// —— Java `ZipOutputStream` 写出的包**每个条目**都长这样（flags 0x0808, method 8, size 0）。
#[test]
fn a_dropped_comic_info_with_a_data_descriptor_is_skipped() {
    use std::io::Write as _;
    let payload = b"<old/>";
    let mut enc = flate2::write::DeflateEncoder::new(Vec::new(), flate2::Compression::default());
    enc.write_all(payload).unwrap();
    let compressed = enc.finish().unwrap();

    let mut src = Vec::new();
    src.extend_from_slice(&0x0403_4b50u32.to_le_bytes());
    src.extend_from_slice(&20u16.to_le_bytes());
    src.extend_from_slice(&0x0008u16.to_le_bytes());
    src.extend_from_slice(&8u16.to_le_bytes());
    src.extend_from_slice(&0u32.to_le_bytes());
    src.extend_from_slice(&0u32.to_le_bytes());
    src.extend_from_slice(&0u32.to_le_bytes());
    src.extend_from_slice(&0u32.to_le_bytes());
    src.extend_from_slice(&13u16.to_le_bytes());
    src.extend_from_slice(&0u16.to_le_bytes());
    src.extend_from_slice(b"ComicInfo.xml");
    src.extend_from_slice(&compressed);
    src.extend_from_slice(&0x0807_4b50u32.to_le_bytes());
    src.extend_from_slice(&pixfold_core::crc32::crc32(payload).to_le_bytes());
    src.extend_from_slice(&(compressed.len() as u32).to_le_bytes());
    src.extend_from_slice(&(payload.len() as u32).to_le_bytes());
    let central = central_entry_for_deflated("ComicInfo.xml", payload, compressed.len(), 0);
    let src = raw_zip_with_central_entries(src, &[central], &[]);

    let out = rewrite(&src, "<ComicInfo />", None);
    assert_eq!(names(&out), vec!["ComicInfo.xml"]);
}

// T12（对应 `neither the input nor the output stream is closed`）
#[test]
fn the_written_bytes_are_returned_to_the_caller() {
    // Rust 的 `Write` 没有 `close`，「不关闭调用方的流」是类型层面天然成立的。
    // 这里改为断言「写完的写入器能被拿回来继续用」—— 同一个契约的可观测形式。
    let src = zipped(&[("001.jpg", b"A")]);
    let mut out = Vec::new();
    let (returned, stats) = rewrite_cbz(
        Cursor::new(src),
        &mut out,
        &RewriteOptions::new("<ComicInfo />", TIME),
        None,
        |_, _| Ok(()),
        || Ok(false),
    )
    .unwrap();
    assert_eq!(stats.written_entries, 2);
    // 写完还能继续往同一个流里追加（与 Kotlin `a finished stream is still usable` 同义）。
    use std::io::Write;
    returned.write_all(b"TRAILER").unwrap();
    assert!(out.ends_with(b"TRAILER"));
}

#[test]
fn accepts_legacy_24_byte_zip64_central_extra_with_offset_only_sentinel_and_rejects_mismatch() {
    let payload = b"legacy-zip64-entry";
    let local = raw_local_header(
        "001.jpg",
        0,
        0,
        pixfold_core::crc32::crc32(payload),
        payload.len() as u32,
        payload.len() as u32,
        payload,
    );

    let build_archive = |extra_usize: u64, extra_csize: u64, extra_offset: u64| {
        let mut extra = Vec::with_capacity(28);
        extra.extend_from_slice(&0x0001u16.to_le_bytes());
        extra.extend_from_slice(&24u16.to_le_bytes());
        extra.extend_from_slice(&extra_usize.to_le_bytes());
        extra.extend_from_slice(&extra_csize.to_le_bytes());
        extra.extend_from_slice(&extra_offset.to_le_bytes());

        let mut cd = Vec::new();
        cd.extend_from_slice(&0x0201_4b50u32.to_le_bytes());
        cd.extend_from_slice(&45u16.to_le_bytes());
        cd.extend_from_slice(&45u16.to_le_bytes());
        cd.extend_from_slice(&0x0800u16.to_le_bytes());
        cd.extend_from_slice(&0u16.to_le_bytes());
        cd.extend_from_slice(&0u32.to_le_bytes());
        cd.extend_from_slice(&pixfold_core::crc32::crc32(payload).to_le_bytes());
        cd.extend_from_slice(&(payload.len() as u32).to_le_bytes());
        cd.extend_from_slice(&(payload.len() as u32).to_le_bytes());
        cd.extend_from_slice(&(b"001.jpg".len() as u16).to_le_bytes());
        cd.extend_from_slice(&(extra.len() as u16).to_le_bytes());
        cd.extend_from_slice(&0u16.to_le_bytes());
        cd.extend_from_slice(&0u16.to_le_bytes());
        cd.extend_from_slice(&0u16.to_le_bytes());
        cd.extend_from_slice(&0u32.to_le_bytes());
        cd.extend_from_slice(&u32::MAX.to_le_bytes());
        cd.extend_from_slice(b"001.jpg");
        cd.extend_from_slice(&extra);

        raw_zip_with_central_entries(local.clone(), &[cd], &[])
    };

    let valid = build_archive(payload.len() as u64, payload.len() as u64, 0);
    let out = rewrite(&valid, "<ComicInfo />", None);
    assert_eq!(names(&out), vec!["ComicInfo.xml", "001.jpg"]);

    let mismatched = build_archive(payload.len() as u64 + 1, payload.len() as u64, 0);
    let err = rewrite_cbz(
        Cursor::new(mismatched),
        &mut Vec::new(),
        &RewriteOptions::new("<ComicInfo />", TIME),
        None,
        |_, _| Ok(()),
        || Ok(false),
    )
    .unwrap_err();
    assert!(
        err.to_string().contains("Zip64") || err.to_string().contains("不一致"),
        "expected Zip64 mismatch rejection, got: {err}"
    );
}
