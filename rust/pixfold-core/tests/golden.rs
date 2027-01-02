//! 跨语言字节等价：Rust 的 ZIP 写入必须与 JDK `ZipOutputStream` 逐字节一致。
//!
//! # 为什么这条测试是最硬的等价性证据
//!
//! 迁移的验收判据是「现有 Kotlin 测试原样通过」，但那些测试只能证明 Rust 产出的是
//! **一个合法 CBZ**。它们证明不了「Rust 产出与历史产物同构」—— 而后者决定了
//! 将来任何增量比对、去重、缓存复用会不会出现假阳性。
//!
//! 所以这里的期望值是 **JDK 自己写的**（`tests/golden/raw.txt`，由 `Gen.java` 生成），
//! 不是「按规范手算的」。任何字段（版本号、标志位、DOS 时间、中央目录布局）写错
//! 一个 bit，这里立刻红。
//!
//! # 时区
//!
//! ZIP 的 DOS 时间字段没有时区，JDK 按**本地时区**换算。golden 是在 `Asia/Shanghai`
//! （偏移 28800 秒）下生成的，故这里固定传入同一偏移 —— 测试不依赖跑它的机器时区。

#[derive(Debug)]
struct Golden {
    name: &'static str,
    xml: &'static str,
    page_names: &'static [&'static str],
    page_hex: &'static [&'static str],
    time_millis: i64,
    expected_hex: &'static str,
}

/// golden 生成时机器所在的时区偏移（`Asia/Shanghai` = +08:00）。
const UTC_OFFSET_SECONDS: i32 = 28800;

const GOLDEN: &[Golden] = &[
    Golden {
        name: "two-pages",
        xml: "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<ComicInfo />\n",
        page_names: &["001.jpg", "002.jpg"],
        page_hex: &["41", "4242"],
        time_millis: 1700000000000,
        expected_hex: "504b03040a0000080000aa316f57b10173fc35000000350000000d000000436f6d6963496e666f2e786d6c3c3f786d6c2076657273696f6e3d22312e302220656e636f64696e673d227574662d38223f3e0a3c436f6d6963496e666f202f3e0a504b03040a0000080000aa316f578b9ed9d30100000001000000070000003030312e6a706741504b03040a0000080000aa316f57c41f441b0200000002000000070000003030322e6a70674242504b01020a000a0000080000aa316f57b10173fc35000000350000000d0000000000000000000000000000000000436f6d6963496e666f2e786d6c504b01020a000a0000080000aa316f578b9ed9d301000000010000000700000000000000000000000000600000003030312e6a7067504b01020a000a0000080000aa316f57c41f441b02000000020000000700000000000000000000000000860000003030322e6a7067504b05060000000003000300a5000000ad0000000000",
    },
    Golden {
        name: "no-pages",
        xml: "<ComicInfo><Title>x</Title></ComicInfo>",
        page_names: &[],
        page_hex: &[],
        time_millis: 1700000000000,
        expected_hex: "504b03040a0000080000aa316f57617b10c527000000270000000d000000436f6d6963496e666f2e786d6c3c436f6d6963496e666f3e3c5469746c653e783c2f5469746c653e3c2f436f6d6963496e666f3e504b01020a000a0000080000aa316f57617b10c527000000270000000d0000000000000000000000000000000000436f6d6963496e666f2e786d6c504b050600000000010001003b000000520000000000",
    },
    Golden {
        name: "zero-length-page",
        xml: "<ComicInfo />",
        page_names: &["001.jpg"],
        page_hex: &[""],
        time_millis: 1700000000000,
        expected_hex: "504b03040a0000080000aa316f57d152b1e10d0000000d0000000d000000436f6d6963496e666f2e786d6c3c436f6d6963496e666f202f3e504b03040a0000080000aa316f57000000000000000000000000070000003030312e6a7067504b01020a000a0000080000aa316f57d152b1e10d0000000d0000000d0000000000000000000000000000000000436f6d6963496e666f2e786d6c504b01020a000a0000080000aa316f570000000000000000000000000700000000000000000000000000380000003030312e6a7067504b05060000000002000200700000005d0000000000",
    },
    Golden {
        name: "shuffled-names",
        xml: "<ComicInfo />",
        page_names: &["007.jpg", "001.jpg", "003.jpg"],
        page_hex: &["67", "61", "63"],
        time_millis: 1700000000000,
        expected_hex: "504b03040a0000080000aa316f57d152b1e10d0000000d0000000d000000436f6d6963496e666f2e786d6c3c436f6d6963496e666f202f3e504b03040a0000080000aa316f57761bd4010100000001000000070000003030372e6a706767504b03040a0000080000aa316f5743beb7e80100000001000000070000003030312e6a706761504b03040a0000080000aa316f576fdfb9060100000001000000070000003030332e6a706763504b01020a000a0000080000aa316f57d152b1e10d0000000d0000000d0000000000000000000000000000000000436f6d6963496e666f2e786d6c504b01020a000a0000080000aa316f57761bd40101000000010000000700000000000000000000000000380000003030372e6a7067504b01020a000a0000080000aa316f5743beb7e8010000000100000007000000000000000000000000005e0000003030312e6a7067504b01020a000a0000080000aa316f576fdfb90601000000010000000700000000000000000000000000840000003030332e6a7067504b05060000000004000400da000000aa0000000000",
    },
    Golden {
        name: "non-ascii-name",
        xml: "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<Title>进击的巨人</Title>\n",
        page_names: &["封面.jpg"],
        page_hex: &["78"],
        time_millis: 1700000000000,
        expected_hex: "504b03040a0000080000aa316f57e080963046000000460000000d000000436f6d6963496e666f2e786d6c3c3f786d6c2076657273696f6e3d22312e302220656e636f64696e673d227574662d38223f3e0a3c5469746c653ee8bf9be587bbe79a84e5b7a8e4baba3c2f5469746c653e0a504b03040a0000080000aa316f578316dc8c01000000010000000a000000e5b081e99da22e6a706778504b01020a000a0000080000aa316f57e080963046000000460000000d0000000000000000000000000000000000436f6d6963496e666f2e786d6c504b01020a000a0000080000aa316f578316dc8c01000000010000000a0000000000000000000000000071000000e5b081e99da22e6a7067504b05060000000002000200730000009a0000000000",
    },
    Golden {
        name: "other-time",
        xml: "<ComicInfo />",
        page_names: &["001.jpg"],
        page_hex: &["41"],
        time_millis: 1600000000000,
        expected_hex: "504b03040a000008000054a32d51d152b1e10d0000000d0000000d000000436f6d6963496e666f2e786d6c3c436f6d6963496e666f202f3e504b03040a000008000054a32d518b9ed9d30100000001000000070000003030312e6a706741504b01020a000a000008000054a32d51d152b1e10d0000000d0000000d0000000000000000000000000000000000436f6d6963496e666f2e786d6c504b01020a000a000008000054a32d518b9ed9d301000000010000000700000000000000000000000000380000003030312e6a7067504b05060000000002000200700000005e0000000000",
    },
];

fn unhex(s: &str) -> Vec<u8> {
    assert!(s.len() % 2 == 0, "十六进制串长度必须是偶数：{}", s.len());
    (0..s.len())
        .step_by(2)
        .map(|i| u8::from_str_radix(&s[i..i + 2], 16).expect("非法十六进制"))
        .collect()
}

fn to_hex(bytes: &[u8]) -> String {
    use std::fmt::Write as _;
    let mut s = String::with_capacity(bytes.len() * 2);
    for b in bytes {
        let _ = write!(s, "{b:02x}");
    }
    s
}

#[test]
fn rust_writer_matches_jdk_zip_output_byte_for_byte() {
    for case in GOLDEN {
        let pages: Vec<(String, Vec<u8>)> = case
            .page_names
            .iter()
            .zip(case.page_hex.iter())
            .map(|(name, hex)| ((*name).to_string(), unhex(hex)))
            .collect();

        let mut out = Vec::new();
        pixfold_core::write_cbz_in_memory(
            &mut out,
            case.xml,
            &pages,
            pixfold_core::EntryTime {
                millis: case.time_millis,
                utc_offset_seconds: UTC_OFFSET_SECONDS,
            },
        )
        .unwrap_or_else(|e| panic!("{} 写入失败：{e}", case.name));

        let expected = unhex(case.expected_hex);
        assert_eq!(
            to_hex(&out),
            to_hex(&expected),
            "{} 的字节与 JDK 产物不一致（长度 {} vs {}）",
            case.name,
            out.len(),
            expected.len(),
        );
    }
}

#[test]
fn every_golden_case_is_actually_exercised() {
    // 反向守卫：若 GOLDEN 被误删成空数组，上面的循环会「全绿」而什么都没验。
    assert!(
        GOLDEN.len() >= 6,
        "golden 用例不该少于 6 个，实际 {}",
        GOLDEN.len()
    );
}
