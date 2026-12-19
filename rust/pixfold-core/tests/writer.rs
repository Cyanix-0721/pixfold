//! 写入器的行为测试 —— 逐条对应 Kotlin 侧 `CbzWriterTest` / `CbzStreamingTest` 的断言。
//!
//! # 为什么要重复 Kotlin 已有的断言
//!
//! 迁移完成后 Kotlin 测试仍然跑（它们通过 JNI 走 Rust），所以「Kotlin 测试绿」本身
//! 就是 Rust 行为正确的证据。但那些测试**跨了一层 JNI**：一旦出错，很难判断是 Rust
//! 逻辑错了还是桥接层错了。这里把纯 Rust 的行为单独钉一遍，出问题时能直接定位到一侧。
//!
//! 断言的内容与 Kotlin 侧**同源**，不是另立一套标准 —— 每一条都注明了对应哪个 Kotlin 测试。

use pixfold_core::{CbzPage, CoreError, EntryTime, write_cbz};
use std::io::{Cursor, Read};

const TIME: EntryTime = EntryTime {
    millis: 1_700_000_000_000,
    utc_offset_seconds: 28_800,
};

/// 用内存切片当页来源，并统计每个 item 被开了几次流。
struct Fixture {
    payloads: Vec<(String, Vec<u8>)>,
    opened: Vec<(String, usize)>,
}

impl Fixture {
    fn new(payloads: Vec<(&str, Vec<u8>)>) -> Self {
        Self {
            payloads: payloads
                .into_iter()
                .map(|(n, b)| (n.to_string(), b))
                .collect(),
            opened: Vec::new(),
        }
    }

    fn plan(&self) -> Vec<CbzPage> {
        self.payloads
            .iter()
            .map(|(name, _)| CbzPage::new(name.clone(), name.clone()))
            .collect()
    }

    fn open_count(&self, item: &str) -> usize {
        self.opened
            .iter()
            .filter(|(n, _)| n == item)
            .map(|(_, c)| *c)
            .sum()
    }

    fn record(&mut self, item: &str) {
        match self.opened.iter_mut().find(|(n, _)| n == item) {
            Some((_, c)) => *c += 1,
            None => self.opened.push((item.to_string(), 1)),
        }
    }
}

/// 回读：返回 (条目名, 字节) 的有序列表。
///
/// 这里**自己解**而不是引 crate —— 与 crate 零依赖的约定一致，也顺便让测试成为
/// 「写出来的东西能被独立解析」的第二个证据。
fn read_back(bytes: &[u8]) -> Vec<(String, Vec<u8>)> {
    let mut out = Vec::new();
    let mut pos = 0usize;
    while pos + 4 <= bytes.len() {
        let sig = u32::from_le_bytes(bytes[pos..pos + 4].try_into().unwrap());
        if sig != 0x0403_4b50 {
            break;
        }
        let flags = u16::from_le_bytes(bytes[pos + 6..pos + 8].try_into().unwrap());
        let crc = u32::from_le_bytes(bytes[pos + 14..pos + 18].try_into().unwrap());
        let size = u32::from_le_bytes(bytes[pos + 18..pos + 22].try_into().unwrap()) as usize;
        let name_len = u16::from_le_bytes(bytes[pos + 26..pos + 28].try_into().unwrap()) as usize;
        let extra_len = u16::from_le_bytes(bytes[pos + 28..pos + 30].try_into().unwrap()) as usize;
        let name_start = pos + 30;
        let name = String::from_utf8_lossy(&bytes[name_start..name_start + name_len]).into_owned();
        let data_start = name_start + name_len + extra_len;
        let data = bytes[data_start..data_start + size].to_vec();
        assert_eq!(flags & 0x0800, 0x0800, "{name} 必须置 UTF-8 标志位");
        assert_eq!(
            crc,
            pixfold_core::crc32::crc32(&data),
            "{name} 的 CRC 与数据不符"
        );
        out.push((name, data));
        pos = data_start + size;
    }
    out
}

// ---- 条目顺序（对应 Kotlin `comic info is structurally the first entry` 等）----

#[test]
fn comic_info_is_the_first_entry_and_pages_follow_in_plan_order() {
    let mut fx = Fixture::new(vec![
        ("001.jpg", b"A".to_vec()),
        ("002.jpg", b"BB".to_vec()),
    ]);
    let plan = fx.plan();
    let mut out = Vec::new();
    let payloads = fx.payloads.clone();
    write_cbz(
        &mut out,
        "<ComicInfo />",
        &plan,
        &mut |id: &str| {
            fx.record(id);
            payloads
                .iter()
                .find(|(n, _)| n == id)
                .map(|(_, b)| Box::new(Cursor::new(b.clone())) as Box<dyn Read>)
        },
        TIME,
        pixfold_core::writer::SINGLE_PASS_LIMIT_BYTES,
        |_, _| Ok(()),
    )
    .unwrap();

    let entries = read_back(&out);
    assert_eq!(
        entries.iter().map(|(n, _)| n.as_str()).collect::<Vec<_>>(),
        vec!["ComicInfo.xml", "001.jpg", "002.jpg"]
    );
    assert_eq!(entries[1].1, b"A");
    assert_eq!(entries[2].1, b"BB");
}

#[test]
fn entry_order_follows_the_caller_list_rather_than_any_sorting() {
    // 页序可能是人工调整过的（甚至逆序）。写入层不得再排一次序。
    let names = ["007.jpg", "001.jpg", "003.jpg"];
    let payloads: Vec<(String, Vec<u8>)> = names
        .iter()
        .map(|n| ((*n).to_string(), n.as_bytes().to_vec()))
        .collect();
    let plan: Vec<CbzPage> = names.iter().map(|n| CbzPage::new(*n, *n)).collect();
    let mut out = Vec::new();
    write_cbz(
        &mut out,
        "<ComicInfo />",
        &plan,
        &mut |id: &str| {
            payloads
                .iter()
                .find(|(n, _)| n == id)
                .map(|(_, b)| Box::new(Cursor::new(b.clone())) as Box<dyn Read>)
        },
        TIME,
        pixfold_core::writer::SINGLE_PASS_LIMIT_BYTES,
        |_, _| Ok(()),
    )
    .unwrap();
    assert_eq!(
        read_back(&out)
            .iter()
            .map(|(n, _)| n.as_str())
            .collect::<Vec<_>>(),
        vec!["ComicInfo.xml", "007.jpg", "001.jpg", "003.jpg"]
    );
}

// ---- 单趟 / 两趟（对应 Kotlin `streaming source uses single pass…` 与 `…falls back…`）----

#[test]
fn pages_within_the_limit_are_opened_exactly_once() {
    // ≤ 8 MiB 的页必须单趟：读一遍算 CRC 并攒进缓冲，然后直接写出。
    let page = vec![7u8; 256 * 1024 + 137];
    let mut fx = Fixture::new(vec![("p1", page.clone())]);
    let plan = fx.plan();
    let payloads = fx.payloads.clone();
    let mut out = Vec::new();
    write_cbz(
        &mut out,
        "<ComicInfo />",
        &plan,
        &mut |id: &str| {
            fx.record(id);
            payloads
                .iter()
                .find(|(n, _)| n == id)
                .map(|(_, b)| Box::new(Cursor::new(b.clone())) as Box<dyn Read>)
        },
        TIME,
        pixfold_core::writer::SINGLE_PASS_LIMIT_BYTES,
        |_, _| Ok(()),
    )
    .unwrap();
    assert_eq!(fx.open_count("p1"), 1, "≤ 8 MiB 的页应只开 1 次流");
    assert_eq!(read_back(&out)[1].1, page);
}

#[test]
fn pages_above_the_limit_fall_back_to_two_passes() {
    // > 8 MiB 的页必须两趟：第一遍只算 CRC 与长度，第二遍边读边写。
    let page = vec![3u8; 8 * 1024 * 1024 + 4096];
    let mut fx = Fixture::new(vec![("p1", page.clone())]);
    let plan = fx.plan();
    let payloads = fx.payloads.clone();
    let mut out = Vec::new();
    write_cbz(
        &mut out,
        "<ComicInfo />",
        &plan,
        &mut |id: &str| {
            fx.record(id);
            payloads
                .iter()
                .find(|(n, _)| n == id)
                .map(|(_, b)| Box::new(Cursor::new(b.clone())) as Box<dyn Read>)
        },
        TIME,
        pixfold_core::writer::SINGLE_PASS_LIMIT_BYTES,
        |_, _| Ok(()),
    )
    .unwrap();
    assert_eq!(fx.open_count("p1"), 2, "> 8 MiB 的页必须回退 2 趟读取");
    assert_eq!(read_back(&out)[1].1.len(), page.len());
}

#[test]
fn a_two_pass_page_change_with_the_same_length_is_rejected() {
    let page_len = 8 * 1024 * 1024 + 1;
    let plan = vec![CbzPage::new("p1", "001.jpg")];
    let mut opens = 0usize;
    let err = write_cbz(
        &mut Vec::new(),
        "<ComicInfo />",
        &plan,
        &mut |_: &str| {
            opens += 1;
            let fill = if opens == 1 { 1u8 } else { 2u8 };
            Some(Box::new(Cursor::new(vec![fill; page_len])) as Box<dyn Read>)
        },
        TIME,
        pixfold_core::writer::SINGLE_PASS_LIMIT_BYTES,
        |_, _| Ok(()),
    )
    .unwrap_err();
    assert!(
        err.to_string().contains("CRC"),
        "应发现第二遍内容变化，实际：{err}"
    );
}

// ---- 失败路径 ----

#[test]
fn a_page_that_cannot_be_opened_is_reported_with_its_item_id() {
    let plan = vec![CbzPage::new("p1", "001.jpg"), CbzPage::new("p2", "002.jpg")];
    let mut out = Vec::new();
    let err = write_cbz(
        &mut out,
        "<ComicInfo />",
        &plan,
        &mut |id: &str| {
            if id == "p2" {
                None
            } else {
                Some(Box::new(Cursor::new(b"x".to_vec())) as Box<dyn Read>)
            }
        },
        TIME,
        pixfold_core::writer::SINGLE_PASS_LIMIT_BYTES,
        |_, _| Ok(()),
    )
    .unwrap_err();
    assert_eq!(err.to_string(), "页在写入阶段读不到了：p2");
}

#[test]
fn a_non_positive_timestamp_is_rejected() {
    let plan: Vec<CbzPage> = Vec::new();
    let err = write_cbz(
        &mut Vec::new(),
        "<ComicInfo />",
        &plan,
        &mut |_: &str| None,
        EntryTime {
            millis: 0,
            utc_offset_seconds: 0,
        },
        pixfold_core::writer::SINGLE_PASS_LIMIT_BYTES,
        |_, _| Ok(()),
    )
    .unwrap_err();
    assert!(
        err.to_string().contains("timeMillis"),
        "报错应点明问题所在：{err}"
    );
}

#[test]
fn a_directory_shaped_page_name_is_rejected() {
    let plan = vec![CbzPage::new("p1", "pages/")];
    let err = write_cbz(
        &mut Vec::new(),
        "<ComicInfo />",
        &plan,
        &mut |_: &str| Some(Box::new(Cursor::new(b"x".to_vec())) as Box<dyn Read>),
        TIME,
        pixfold_core::writer::SINGLE_PASS_LIMIT_BYTES,
        |_, _| Ok(()),
    )
    .unwrap_err();
    assert!(
        err.to_string().contains("目录项"),
        "报错应点明目录项：{err}"
    );
}

#[test]
fn unsafe_page_names_are_rejected_before_writing_anything() {
    for name in ["/absolute.jpg", "../escape.jpg", "pages/../../escape.jpg"] {
        let plan = vec![CbzPage::new("p1", "001.jpg"), CbzPage::new("p2", name)];
        let mut out = Vec::new();
        let mut opened = 0usize;
        let err = write_cbz(
            &mut out,
            "<ComicInfo />",
            &plan,
            &mut |_: &str| {
                opened += 1;
                Some(Box::new(Cursor::new(b"A".to_vec())) as Box<dyn Read>)
            },
            TIME,
            pixfold_core::writer::SINGLE_PASS_LIMIT_BYTES,
            |_, _| Ok(()),
        )
        .unwrap_err();
        assert!(
            matches!(&err, CoreError::UnsafeEntryPath(path) if path == name),
            "应报不安全路径 '{name}'，实际：{err}"
        );
        assert!(
            out.is_empty(),
            "非法路径 '{name}' 不得先写 ComicInfo 或前面的页"
        );
        assert_eq!(opened, 0, "非法路径 '{name}' 不得先打开页流");
    }
}

#[test]
fn a_page_name_longer_than_16_bits_is_rejected_before_writing_anything() {
    let plan = vec![CbzPage::new("p1", "a".repeat(usize::from(u16::MAX) + 1))];
    let mut out = Vec::new();
    let mut opened = false;
    let err = write_cbz(
        &mut out,
        "<ComicInfo />",
        &plan,
        &mut |_: &str| {
            opened = true;
            Some(Box::new(Cursor::new(Vec::new())) as Box<dyn Read>)
        },
        TIME,
        pixfold_core::writer::SINGLE_PASS_LIMIT_BYTES,
        |_, _| Ok(()),
    )
    .unwrap_err();
    assert!(err.to_string().contains("65535"), "应报条目名超长：{err}");
    assert!(out.is_empty(), "拒绝超长名称时不得先写 ComicInfo");
    assert!(!opened, "拒绝超长名称时不得先打开页流");
}

// ---- 进度回调（对应 Kotlin `page progress is reported once per page`）----

#[test]
fn page_progress_is_reported_once_per_page_after_it_is_written() {
    let mut fx = Fixture::new(vec![
        ("p1", vec![1; 16]),
        ("p2", vec![2; 16]),
        ("p3", vec![3; 16]),
    ]);
    let plan = fx.plan();
    let payloads = fx.payloads.clone();
    let mut seen = Vec::new();
    let mut out = Vec::new();
    write_cbz(
        &mut out,
        "<ComicInfo />",
        &plan,
        &mut |id: &str| {
            fx.record(id);
            payloads
                .iter()
                .find(|(n, _)| n == id)
                .map(|(_, b)| Box::new(Cursor::new(b.clone())) as Box<dyn Read>)
        },
        TIME,
        pixfold_core::writer::SINGLE_PASS_LIMIT_BYTES,
        |done, total| {
            seen.push((done, total));
            Ok(())
        },
    )
    .unwrap();
    assert_eq!(seen, vec![(1, 3), (2, 3), (3, 3)]);
}

#[test]
fn a_page_callback_error_stops_before_the_next_page() {
    let plan = vec![CbzPage::new("p1", "001.jpg"), CbzPage::new("p2", "002.jpg")];
    let mut opens = 0usize;
    let err = write_cbz(
        &mut Vec::new(),
        "<ComicInfo />",
        &plan,
        &mut |_: &str| {
            opens += 1;
            Some(Box::new(Cursor::new(vec![opens as u8])) as Box<dyn Read>)
        },
        TIME,
        pixfold_core::writer::SINGLE_PASS_LIMIT_BYTES,
        |done, _| {
            if done == 1 {
                Err(CoreError::Io("进度回调失败".to_string()))
            } else {
                Ok(())
            }
        },
    )
    .unwrap_err();
    assert!(err.to_string().contains("进度回调失败"));
    assert_eq!(opens, 1, "回调失败后不能再打开下一页");
}

// ---- 边界（对应 Kotlin `a zero length page is a legal stored entry`）----

#[test]
fn a_volume_without_pages_yields_an_archive_holding_only_comic_info() {
    let mut out = Vec::new();
    write_cbz(
        &mut out,
        "<ComicInfo />",
        &[],
        &mut |_: &str| None,
        TIME,
        pixfold_core::writer::SINGLE_PASS_LIMIT_BYTES,
        |_, _| Ok(()),
    )
    .unwrap();
    let entries = read_back(&out);
    assert_eq!(entries.len(), 1);
    assert_eq!(entries[0].0, "ComicInfo.xml");
}

#[test]
fn a_zero_length_page_is_a_legal_stored_entry() {
    // STORED 要求预先给 size/crc；空内容的 crc 是 0、size 是 0 ——
    // 若实现写成「size 必须为正」，这里会挡掉一个合法输入。
    let plan = vec![CbzPage::new("p1", "001.jpg")];
    let mut out = Vec::new();
    write_cbz(
        &mut out,
        "<ComicInfo />",
        &plan,
        &mut |_: &str| Some(Box::new(Cursor::new(Vec::new())) as Box<dyn Read>),
        TIME,
        pixfold_core::writer::SINGLE_PASS_LIMIT_BYTES,
        |_, _| Ok(()),
    )
    .unwrap();
    let entries = read_back(&out);
    assert_eq!(entries.len(), 2);
    assert!(entries[1].1.is_empty());
}

#[test]
fn duplicate_page_names_and_comic_info_collisions_are_rejected_before_writing() {
    let cases = [
        (
            vec![CbzPage::new("p1", "001.jpg"), CbzPage::new("p2", "001.jpg")],
            "001.jpg",
        ),
        (vec![CbzPage::new("p1", "ComicInfo.xml")], "ComicInfo.xml"),
    ];
    for (plan, duplicate) in cases {
        let mut out = Vec::new();
        let mut opened = 0usize;
        let err = write_cbz(
            &mut out,
            "<ComicInfo />",
            &plan,
            &mut |_: &str| {
                opened += 1;
                Some(Box::new(Cursor::new(b"A".to_vec())) as Box<dyn Read>)
            },
            TIME,
            pixfold_core::writer::SINGLE_PASS_LIMIT_BYTES,
            |_, _| Ok(()),
        )
        .unwrap_err();
        assert!(
            matches!(&err, CoreError::DuplicateEntryName(name) if name == duplicate),
            "应报重名条目 {duplicate}，实际：{err}"
        );
        assert!(out.is_empty(), "重名 {duplicate} 必须在写第一字节前拒绝");
        assert_eq!(opened, 0, "重名 {duplicate} 必须在打开页流前拒绝");
    }
}

// ---- 确定性（对应 Kotlin `the same input and timestamp produce byte identical archives`）----

#[test]
fn the_same_input_and_timestamp_produce_identical_bytes() {
    let build = || {
        let plan = vec![CbzPage::new("p1", "001.jpg")];
        let mut out = Vec::new();
        write_cbz(
            &mut out,
            "<ComicInfo />",
            &plan,
            &mut |_: &str| Some(Box::new(Cursor::new(b"data".to_vec())) as Box<dyn Read>),
            TIME,
            pixfold_core::writer::SINGLE_PASS_LIMIT_BYTES,
            |_, _| Ok(()),
        )
        .unwrap();
        out
    };
    assert_eq!(build(), build());
}

#[test]
fn a_different_timestamp_changes_the_bytes() {
    // 反向守卫：若时间戳被忽略，上一条会通过而这条会失败。
    let build = |millis: i64| {
        let plan = vec![CbzPage::new("p1", "001.jpg")];
        let mut out = Vec::new();
        write_cbz(
            &mut out,
            "<ComicInfo />",
            &plan,
            &mut |_: &str| Some(Box::new(Cursor::new(b"data".to_vec())) as Box<dyn Read>),
            EntryTime {
                millis,
                utc_offset_seconds: 28_800,
            },
            pixfold_core::writer::SINGLE_PASS_LIMIT_BYTES,
            |_, _| Ok(()),
        )
        .unwrap();
        out
    };
    assert_ne!(build(1_700_000_000_000), build(1_700_000_002_000));
}
// ---- Zip64（大归档）----

#[test]
fn more_than_65535_entries_writes_a_zip64_eocd() {
    // ZIP32 的条目数字段是 16 位：超过 0xFFFF 必须走 Zip64 EOCD，否则这个数字会截断。
    let n = 65536usize;
    let pages: Vec<CbzPage> = (0..n)
        .map(|i| CbzPage::new(format!("p{i}"), format!("{i:05}.jpg")))
        .collect();
    let mut out: Vec<u8> = Vec::new();
    write_cbz(
        &mut out,
        "<ComicInfo />",
        &pages,
        &mut |_: &str| {
            Some(Box::new(std::io::Cursor::new(Vec::<u8>::new())) as Box<dyn std::io::Read>)
        },
        TIME,
        pixfold_core::writer::SINGLE_PASS_LIMIT_BYTES,
        |_, _| Ok(()),
    )
    .unwrap();

    let sig = 0x0606_4b50u32.to_le_bytes();
    let has_zip64_eocd = out.windows(4).any(|w| w == sig);
    assert!(has_zip64_eocd, "65536 条目的归档必须写 Zip64 EOCD record");
    let loc = 0x0706_4b50u32.to_le_bytes();
    assert!(
        out.windows(4).any(|w| w == loc),
        "还必须有 Zip64 EOCD locator"
    );

    // 也把产物落到磁盘，方便用 JDK `ZipFile` 做交叉验证（手动跑过：读得出 65536 条）。
    let p = std::path::Path::new(env!("CARGO_MANIFEST_DIR"))
        .join("..")
        .join("target")
        .join("zip64-65536.zip");
    std::fs::write(&p, &out).unwrap();
    eprintln!("zip64 产物：{}", p.display());
}

#[test]
fn exactly_65535_entries_write_a_zip64_eocd() {
    // JDK 在 count >= 0xFFFF 时就写 Zip64 EOCD；恰好 65535 条不能误写成纯 ZIP32。
    let pages: Vec<CbzPage> = (0..65534)
        .map(|i| CbzPage::new(format!("p{i}"), format!("{i:05}.jpg")))
        .collect();
    let mut out: Vec<u8> = Vec::new();
    write_cbz(
        &mut out,
        "<ComicInfo />",
        &pages,
        &mut |_: &str| Some(Box::new(Cursor::new(Vec::<u8>::new())) as Box<dyn Read>),
        TIME,
        pixfold_core::writer::SINGLE_PASS_LIMIT_BYTES,
        |_, _| Ok(()),
    )
    .unwrap();

    let eocd = out.len() - 22;
    assert_eq!(
        u32::from_le_bytes(out[eocd..eocd + 4].try_into().unwrap()),
        0x0605_4b50
    );
    assert_eq!(
        u16::from_le_bytes(out[eocd + 10..eocd + 12].try_into().unwrap()),
        0xFFFF
    );

    let locator = eocd - 20;
    assert_eq!(
        u32::from_le_bytes(out[locator..locator + 4].try_into().unwrap()),
        0x0706_4b50
    );
    let zip64_eocd_offset =
        u64::from_le_bytes(out[locator + 8..locator + 16].try_into().unwrap()) as usize;
    assert_eq!(
        u32::from_le_bytes(
            out[zip64_eocd_offset..zip64_eocd_offset + 4]
                .try_into()
                .unwrap()
        ),
        0x0606_4b50
    );
    assert_eq!(
        u64::from_le_bytes(
            out[zip64_eocd_offset + 32..zip64_eocd_offset + 40]
                .try_into()
                .unwrap()
        ),
        65535
    );
}
