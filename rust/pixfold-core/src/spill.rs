//! 大条目的落盘端口。
//!
//! # 为什么要有这一层
//!
//! 转写时若遇到「大小未知」（DEFLATED）或「超过内联上限」的条目，只有两条路：
//! 读进内存，或者落盘。前者正是真机 OOM 的触发方式（D2b 踩过：256MB 堆上读 100MB
//! 页直接被系统杀掉），所以必须落盘 —— 但**落到哪**不是领域层该决定的事。
//!
//! 迁移前 Kotlin 侧直接收 `java.io.File spillDir`，那是 `domain/` 里唯一一处文件系统
//! 依赖。这个 trait 就是替掉它的端口：领域层只说「给我一个能写能读能删的槽位」，
//! 平台层决定它是 `cacheDir` 下的临时文件、SAF 里的临时文档，还是（测试里）一段内存。

use crate::error::Result;

/// 一个可写、可回读、可删除的临时槽位。
///
/// 生命周期固定为「写 → 结束 → 读 → 丢弃」，不支持随机写。
pub trait SpillSlot {
    /// 追加写入。
    fn write(&mut self, bytes: &[u8]) -> Result<()>;

    /// 结束写入并刷新 —— 之后才能 [`read`](Self::read)。
    fn finish_write(&mut self) -> Result<()>;

    /// 从头读出；返回 `0` 表示读完。
    fn read(&mut self, buf: &mut [u8]) -> Result<usize>;

    /// 删除底层资源。**必须幂等且不抛异常** —— 它在失败路径上被调用，
    /// 清理者再炸一次只会把原始错误盖掉。
    fn discard(&mut self);
}

/// 造槽位的地方。
///
/// 返回 `None` 表示「这次不提供落盘能力」，调用方据此在遇到大条目时**明确报错**，
/// 而不是退化成爆内存（与 Kotlin 侧 `spillDir = null` 的语义一致）。
pub trait SpillStore {
    /// 新建一个槽位。
    fn create(&self) -> Option<Box<dyn SpillSlot + '_>>;
}

/// 内存实现。
///
/// 仅供 Rust 侧测试与「明确知道不会有落盘条目」的场景使用。Android 侧由平台层
/// 提供基于 `cacheDir` 的实现 —— 这里刻意**不**给文件实现，因为那会把 `std::fs`
/// 与路径策略重新拉回领域层，正是这个端口要避免的。
#[derive(Debug, Clone, Copy, Default)]
pub struct MemorySpill;

impl SpillStore for MemorySpill {
    fn create(&self) -> Option<Box<dyn SpillSlot + '_>> {
        Some(Box::new(MemorySlot {
            data: Vec::new(),
            read_pos: 0,
            writable: true,
        }))
    }
}

#[derive(Debug)]
struct MemorySlot {
    data: Vec<u8>,
    read_pos: usize,
    writable: bool,
}

impl SpillSlot for MemorySlot {
    fn write(&mut self, bytes: &[u8]) -> Result<()> {
        if !self.writable {
            return Err(crate::error::CoreError::Io(
                "spill 槽位在 finish_write 之后又被写入".to_string(),
            ));
        }
        self.data.extend_from_slice(bytes);
        Ok(())
    }

    fn finish_write(&mut self) -> Result<()> {
        self.writable = false;
        self.read_pos = 0;
        Ok(())
    }

    fn read(&mut self, buf: &mut [u8]) -> Result<usize> {
        let remaining = self.data.len().saturating_sub(self.read_pos);
        let n = remaining.min(buf.len());
        buf[..n].copy_from_slice(&self.data[self.read_pos..self.read_pos + n]);
        self.read_pos += n;
        Ok(n)
    }

    fn discard(&mut self) {
        self.data.clear();
        self.data.shrink_to_fit();
        self.read_pos = 0;
    }
}
