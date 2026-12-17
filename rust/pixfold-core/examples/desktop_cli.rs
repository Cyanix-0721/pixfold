//! 桌面 CLI 复用面：证明 `pixfold-core` 不依赖 Android 就能直接调。
//!
//! 用法：
//!   cargo run --example desktop_cli -- <input.cbz> <comic_info.xml> <out.cbz>
//!
//! 本轮只留一个可编译的最小入口，不做正式 CLI（用户裁决「只迁 IO + zip，桌面 CLI
//! 复用 Rust 那层」—— 正式 CLI 是以后的事）。
//!
//! 这个 example 不经过 JNI：桌面侧直接把 `std::fs::File` 传给 `rewrite_cbz`。
//! 正因为如此，它也是「这层真的可复用」的活证据 —— 没有 Android 也能跑。

use pixfold_core::{EntryTime, RewriteOptions, rewrite_cbz};
use std::fs::File;
use std::io::{BufReader, BufWriter};

fn main() -> Result<(), Box<dyn std::error::Error>> {
    let args: Vec<String> = std::env::args().collect();
    if args.len() != 4 {
        eprintln!("用法: desktop_cli <input.cbz> <comic_info.xml> <out.cbz>");
        std::process::exit(2);
    }

    let xml = std::fs::read_to_string(&args[2])?;
    // 桌面侧时区偏移：本轮只做示例，默认 0（UTC）。正式 CLI 会读系统时区。
    let offset: i32 = std::env::var("PIXFOLD_UTC_OFFSET_SECONDS")
        .ok()
        .and_then(|s| s.parse().ok())
        .unwrap_or(0);

    let time = EntryTime {
        millis: std::time::SystemTime::now()
            .duration_since(std::time::UNIX_EPOCH)?
            .as_millis() as i64,
        utc_offset_seconds: offset,
    };

    let input = BufReader::new(File::open(&args[1])?);
    let out = BufWriter::new(File::create(&args[3])?);

    let (mut out, stats) = rewrite_cbz(
        input,
        out,
        &RewriteOptions::new(xml, time),
        None,
        |_, _| Ok(()),
        || Ok(false),
    )?;
    use std::io::Write;
    out.flush()?;

    eprintln!("写出 {} 个条目 -> {}", stats.written_entries, &args[3]);
    Ok(())
}
