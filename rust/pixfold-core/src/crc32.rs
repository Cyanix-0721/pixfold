//! CRC-32（IEEE 802.3，ZIP 用的那一个）。
//!
//! # 为什么自己实现
//!
//! 见 crate 文档「零第三方依赖」。多项式 `0xEDB88320`（反射形式），与
//! `java.util.zip.CRC32` 逐位一致 —— 跨语言对拍测试会把它钉死。

const POLY: u32 = 0xEDB8_8320;

/// 编译期生成的查找表。
const TABLE: [u32; 256] = build_table();

const fn build_table() -> [u32; 256] {
    let mut table = [0u32; 256];
    let mut i = 0usize;
    while i < 256 {
        let mut crc = i as u32;
        let mut bit = 0;
        while bit < 8 {
            crc = if crc & 1 != 0 {
                (crc >> 1) ^ POLY
            } else {
                crc >> 1
            };
            bit += 1;
        }
        table[i] = crc;
        i += 1;
    }
    table
}

/// 增量 CRC32，语义对齐 `java.util.zip.CRC32`。
///
/// 初始值为 0；[`update`](Self::update) 可多次调用；[`finish`](Self::finish) 取当前值。
/// 这正好对上流式写入的用法：一边读一边喂，读完才知道 CRC。
#[derive(Debug, Clone, Default)]
pub struct Crc32 {
    state: u32,
}

impl Crc32 {
    pub const fn new() -> Self {
        Self { state: 0 }
    }

    /// 喂一段字节。
    pub fn update(&mut self, bytes: &[u8]) {
        let mut crc = !self.state;
        for &b in bytes {
            crc = TABLE[((crc ^ u32::from(b)) & 0xFF) as usize] ^ (crc >> 8);
        }
        self.state = !crc;
    }

    /// 取最终值（与 `java.util.zip.CRC32.getValue()` 同一个数）。
    pub const fn finish(&self) -> u32 {
        self.state
    }
}

/// 一次算完一段字节的 CRC32。
pub fn crc32(bytes: &[u8]) -> u32 {
    let mut c = Crc32::new();
    c.update(bytes);
    c.finish()
}