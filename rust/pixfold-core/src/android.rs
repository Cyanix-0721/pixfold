//! Android 桥接层：把 [`crate::writer`] / [`crate::rewrite`] 暴露给 Kotlin。
//!
//! # 为什么是手写 JNI 入口而不是 UniFFI
//!
//! UniFFI 的强项是把 Rust 类型系统映射成 Kotlin 值对象。但这一层要传的是
//! **`java.io.InputStream` / `OutputStream`** —— 那是 Java 的流，UniFFI 不认，
//! 仍要手写一个 callback 接口去桥接。于是它省下的（类型生成）恰好不是这里的成本，
//! 而它新增的成本（uniffi-bindgen 构建步骤、UDL/proc-macro 双份声明、版本对齐）
//! 却是实打实的。
//!
//! 这里只有 2 个入口，手写 JNI 的胶水比接 UniFFI 更少，也更少一处会随工具链版本漂移的东西。
//!
//! # 为什么需要 raw `JNIEnv` 指针
//!
//! Rust 的 `Read` / `Write` trait 方法签名里没有 `JNIEnv`。而这里必须实现「Rust 调
//! `InputStream.read()`、调 `OutputStream.write()`」—— 于是每个回调都得自己拿一份 env。
//!
//! 做法是：入口处把 `JNIEnv` 的裸指针存进桥接结构体，回调时用 `JNIEnv::from_raw` 取回。
//! **这是安全的，因为整条链路同步跑在同一个线程上**（Kotlin 侧负责放到 `Dispatchers.IO`），
//! 不存在跨线程使用 env 的情况。所有 `unsafe` 块都依赖这条前提。
//!
//! # 错误如何回到 Kotlin
//!
//! 失败时抛 Java 异常而不是返回错误码 —— Kotlin 侧的既有代码全用 `try/catch`
//! （`SafMetaUpdater` 就 catch 了 `NotAZipException`），改签名会牵动一大片。
//! 抛哪个类由 [`raise`] 决定，与 Kotlin 侧 `UpdateFailure` 的六种原因对齐。

use crate::error::CoreError;
use crate::writer::{CbzPage, SINGLE_PASS_LIMIT_BYTES, write_cbz};
use crate::zip::EntryTime;
use jni::JNIEnv;
use jni::objects::{
    GlobalRef, JByteArray, JClass, JObject, JObjectArray, JString, JThrowable, JValue,
};
use jni::sys::{JNIEnv as RawEnv, jint, jlong};
use std::cell::RefCell;
use std::io::{Read, Write};
use std::rc::Rc;

/// 读缓冲大小，与 Kotlin 侧 `CbzWriter.STREAM_BUFFER_BYTES` 一致。
const IO_BUFFER_BYTES: usize = 64 * 1024;

// ============================ Java 侧接口名 ============================

/// 要回调的 Java 方法签名。集中在这里，改 Kotlin 侧时一处对齐。
const SIG_OPEN_FOR: &str = "(Ljava/lang/String;)Ljava/io/InputStream;";
const SIG_READ: &str = "([B)I";
const SIG_WRITE: &str = "([BII)V";
const SIG_ON_PAGE_WRITTEN: &str = "(II)V";

/// `NotAZipException` 的全限定名。与 Kotlin 侧同名同包 —— `SafMetaUpdater` 直接 catch 它。
const NOT_A_ZIP: &str = "com/cyanix/pixfold/domain/pack/NotAZipException";

// ============================ 桥接实现 ============================

/// 把 Java 的 `OutputStream` 包成 Rust 的 [`Write`]。
///
/// 每 `write` 一次就分配一个 `byte[]` 交给 Java —— 这是 JNI 的固有成本，无法避免
/// （JNI 没有「借用 Java 数组」的安全写法）。64 KiB 一块的话，4.73 GiB 的包约 7.7 万次调用，
/// 单次 JNI 调用约百纳秒量级，合计不到一秒，可以接受。
struct JavaWriter {
    env: *mut RawEnv,
    out: JObject<'static>,
}

impl JavaWriter {
    fn env(&self) -> std::io::Result<JNIEnv<'static>> {
        // SAFETY: 见模块文档「为什么需要 raw JNIEnv 指针」—— 同一线程、同步执行。
        unsafe { JNIEnv::from_raw(self.env) }
            .map_err(|err| std::io::Error::other(format!("JNIEnv 指针无效：{err}")))
    }
}

impl Write for JavaWriter {
    fn write(&mut self, buf: &[u8]) -> std::io::Result<usize> {
        let mut env = self.env()?;
        // 先取出局部 JObject：`self.out` 与 `env` 同时借用 self 会冲突。
        let out = unsafe { JObject::from_raw(self.out.as_raw()) };
        let arr = env
            .new_byte_array(buf.len() as i32)
            .map_err(|e| std::io::Error::other(format!("new_byte_array 失败：{e}")))?;
        // JNI 的 byte 是有符号的，Rust 的 u8 与它在位模式上一一对应。
        let signed: Vec<i8> = buf.iter().map(|b| *b as i8).collect();
        env.set_byte_array_region(&arr, 0, &signed)
            .map_err(|e| std::io::Error::other(format!("set_byte_array_region 失败：{e}")))?;
        let call = env.call_method(
            &out,
            "write",
            SIG_WRITE,
            &[
                JValue::Object(&arr),
                JValue::Int(0),
                JValue::Int(buf.len() as i32),
            ],
        );
        // ★ 局部引用必须显式删：jni 0.21 的 JByteArray 没有 Drop，而 native 帧返回前
        //   所有局部引用都不会被回收。一次 4.7GB 转写要调这里的 write 上千次 ——
        //   2026-12-16 真机：写到 257MB（≈64KiB × 3923 次 = 245MiB 堆）就
        //   OutOfMemoryError 崩了。删掉立刻可回收。
        let _ = env.delete_local_ref(arr);
        call.map_err(|e| std::io::Error::other(format!("OutputStream.write 失败：{e}")))?;
        Ok(buf.len())
    }

    fn flush(&mut self) -> std::io::Result<()> {
        let mut env = self.env()?;
        let out = unsafe { JObject::from_raw(self.out.as_raw()) };
        env.call_method(&out, "flush", "()V", &[])
            .map_err(|e| std::io::Error::other(format!("OutputStream.flush 失败：{e}")))?;
        Ok(())
    }
}

impl Drop for JavaWriter {
    fn drop(&mut self) {
        // **不关** Java 流：所有权在调用方（与 Kotlin `CbzWriter` 的契约一致）。
        //
        // 这里也**不**手动释放全局引用：`JavaWriter.out` 只是从调用方的 `GlobalRef`
        // 借出来的裸 `JObject`，真正的 `GlobalRef` 由调用方持有、Drop 时自动释放。
        // （`jni` 0.21 的 `GlobalRef` 自带 Drop，没有 `delete_global_ref` 这个函数。）
        self.out = JObject::null();
    }
}

/// 把 Java 的 `InputStream` 包成 Rust 的 [`Read`]。
///
/// # 为什么字段是 `GlobalRef` 而不是裸 `JObject`
///
/// 这里踩过一次：闭包里 `env.new_global_ref(&stream)` 得到 `global`，然后
/// `JObject::from_raw(global.as_obj().as_raw())` 只存了裸指针 —— 闭包返回时
/// `global` 被 Drop，全局引用被释放，指针立刻悬空。后续分配（这里是复用缓冲的
/// byte[]）会占掉同一个槽位，于是 `read` 的接收者变成了 `[B`，报
/// `NoSuchMethodError: [B.read([B)I`。
///
/// 症状之所以难查：它不崩溃，只是「方法找不到」，看起来像签名写错。
/// 持有 `GlobalRef` 本身就没有这个问题 —— 生命周期由类型系统管。
enum PageCloseFailure {
    Thrown(GlobalRef),
    Jni(String),
}

type PageCloseFailureSlot = Rc<RefCell<Option<PageCloseFailure>>>;

struct JavaReader {
    env: *mut RawEnv,
    input: GlobalRef,
    /// 页面流由本层打开，必须在 Drop 时关闭；转写输入流归调用方，不能关闭。
    close_on_drop: bool,
    /// Drop 无法返回 `Result`，先把页面流 close 失败记下来，等 `write_cbz`
    /// 返回后由 JNI 入口恢复成调用方可见的 Java 异常。
    close_failure: Option<PageCloseFailureSlot>,
    /// 复用的 Java 数组：每页新建一块会让 GC 压力随页数线性增长。
    buffer: Option<GlobalRef>,
    /// 上面那块数组的长度。**必须跟着每次 `read` 的 `buf.len()` 走** ——
    /// 这个 `Read` 会被不同大小的缓冲反复调（读签名 4 字节、读头 30 字节、读数据 64 KiB）。
    /// 踩过一次：数组按第一次的 `want` 建大，后来读小 buf 时仍按老数组读回 ⇒ 越界 panic。
    buffer_len: usize,
}

impl JavaReader {
    fn env(&self) -> std::io::Result<JNIEnv<'static>> {
        // SAFETY: 同模块文档。
        unsafe { JNIEnv::from_raw(self.env) }
            .map_err(|err| std::io::Error::other(format!("JNIEnv 指针无效：{err}")))
    }
}

impl Read for JavaReader {
    fn read(&mut self, buf: &mut [u8]) -> std::io::Result<usize> {
        let want = buf.len().min(IO_BUFFER_BYTES);
        if want == 0 {
            return Ok(0);
        }
        let mut env = self.env()?;
        let input = self.input.as_obj();

        // 数组长度必须正好 `want`：不同调用方给的 buf 大小不同。
        if self.buffer.is_none() || self.buffer_len != want {
            let fresh = env
                .new_byte_array(want as i32)
                .map_err(|e| std::io::Error::other(format!("new_byte_array 失败：{e}")))?;
            let global = match acquire_global_ref(&mut env, &fresh) {
                Ok(global) => global,
                Err(err) => {
                    let _ = env.delete_local_ref(fresh);
                    return Err(std::io::Error::other(format!(
                        "持有读缓冲区全局引用失败：{}",
                        err.detail()
                    )));
                }
            };
            // 转成 GlobalRef 之后，new_byte_array 的那个局部引用要删掉（同 write 的教训）：
            // 头部读取的 buf 尺寸在 4/2/30/64KiB 之间来回变，每次都要新建一块。
            let _ = env.delete_local_ref(fresh);
            self.buffer = Some(global);
            self.buffer_len = want;
        }
        let Some(buffer) = self.buffer.as_ref() else {
            return Err(std::io::Error::other("读缓冲区全局引用缺失"));
        };
        let arr_raw = buffer.as_raw();
        let arr = unsafe { JByteArray::from_raw(arr_raw) };

        let n = env
            .call_method(input, "read", SIG_READ, &[JValue::Object(&arr)])
            .map_err(|e| std::io::Error::other(format!("InputStream.read 失败：{e}")))?
            .i()
            .map_err(|e| std::io::Error::other(format!("InputStream.read 返回值不是 int：{e}")))?;
        if n > i32::try_from(want).unwrap_or(i32::MAX) {
            return Err(std::io::Error::new(
                std::io::ErrorKind::InvalidData,
                format!("InputStream.read 返回值 {n} 超过缓冲区长度 {want}"),
            ));
        }
        if n <= 0 {
            return Ok(0);
        }
        let mut signed = vec![0i8; n as usize];
        env.get_byte_array_region(&arr, 0, &mut signed)
            .map_err(|e| std::io::Error::other(format!("get_byte_array_region 失败：{e}")))?;
        for (i, b) in signed.iter().enumerate() {
            buf[i] = *b as u8;
        }
        Ok(n as usize)
    }
}

impl Drop for JavaReader {
    fn drop(&mut self) {
        if !self.close_on_drop {
            return;
        }
        let Ok(mut env) = (unsafe { JNIEnv::from_raw(self.env) }) else {
            return;
        };
        // 读失败时 JVM 上可能已经挂着原始异常。调用 Java 的 close 前必须先暂存并清除它，
        // 关闭后再恢复同一个异常对象，否则既会漏关页面流，也可能让 JNI 调用踩到 pending
        // exception 的未定义行为。
        let pending = match env.exception_occurred() {
            Ok(ex) if !ex.is_null() => {
                let _ = env.exception_clear();
                Some(ex)
            }
            _ => None,
        };
        let close_result = env.call_method(self.input.as_obj(), "close", "()V", &[]);
        let close_threw = matches!(env.exception_check(), Ok(true));
        let close_jni_error = close_result.err().map(|e| e.to_string());
        let close_exception = if close_threw {
            env.exception_occurred().ok().filter(|ex| !ex.is_null())
        } else {
            None
        };
        if close_threw {
            let _ = env.exception_clear();
        }
        if pending.is_none() && (close_threw || close_jni_error.is_some()) {
            if let Some(slot) = &self.close_failure {
                let failure = match close_exception.as_ref() {
                    Some(ex) => match acquire_global_ref(&mut env, ex) {
                        Ok(global) => Some(PageCloseFailure::Thrown(global)),
                        Err(GlobalRefError::Pending) => None,
                        Err(err) => Some(PageCloseFailure::Jni(format!(
                            "页面流 close 引发异常，但无法持有全局引用：{}",
                            err.detail()
                        ))),
                    },
                    None => Some(PageCloseFailure::Jni(format!(
                        "页面流 close 失败：{}",
                        close_jni_error.as_deref().unwrap_or("未知 JNI 错误")
                    ))),
                };
                if let Some(failure) = failure {
                    let mut slot = slot.borrow_mut();
                    if slot.is_none() {
                        *slot = Some(failure);
                    }
                }
            }
        }
        if let Some(ex) = close_exception {
            let _ = env.delete_local_ref(ex);
        }
        if let Some(pending) = pending {
            if matches!(env.exception_check(), Ok(false)) {
                let _ = env.throw(&pending);
            }
            let _ = env.delete_local_ref(pending);
        }
    }
}

// ============================ 工具函数 ============================

/// JNI 返回的是 Modified UTF-8 / CESU-8；`JavaStr` 的 `String` 转换会先把代理对还原成
/// 标准 UTF-8，不能用 `to_string_lossy()` 按普通 UTF-8 直接解，否则 emoji 等补充平面字
/// 符会被替换成 `U+FFFD`。
fn jstring_to_string(env: &mut JNIEnv, s: &JString) -> Option<String> {
    env.get_string(s).ok().map(String::from)
}

/// 把 `CoreError` 映射成 Java 异常。
fn raise(env: &mut JNIEnv, err: &CoreError) {
    if !matches!(env.exception_check(), Ok(false)) {
        return;
    }
    let (class, msg) = match err {
        CoreError::NotAZip { .. } => (NOT_A_ZIP, err.to_string()),
        // 取消走 domain 的 `CancelledSignal`（`SafMetaUpdater` 单独 catch 它，走删临时包的分支）。
        CoreError::Cancelled => (
            "com/cyanix/pixfold/domain/pack/CancelledSignal",
            err.to_string(),
        ),
        // 与 JDK `ZipOutputStream.putNextEntry` / Android `ZipPathValidator` 的异常类保持一致。
        CoreError::DuplicateEntryName(_)
        | CoreError::UnsafeEntryPath(_)
        | CoreError::UnsupportedCompression { .. } => {
            ("java/util/zip/ZipException", err.to_string())
        }
        // Kotlin 侧底层 ZIP / IO 失败是 `IOException` 家族（ZipException 也是其子类）。
        CoreError::Io(_) => ("java/io/IOException", err.to_string()),
        CoreError::NonPositiveTime(_)
        | CoreError::EmptyEntryName
        | CoreError::DirectoryEntryName(_)
        | CoreError::InvalidUtf8EntryName(_)
        | CoreError::EntryNameTooLong { .. } => {
            ("java/lang/IllegalArgumentException", err.to_string())
        }
        _ => ("java/lang/IllegalStateException", err.to_string()),
    };
    let _ = env.throw_new(class, msg);
}

fn throw_new(env: &mut JNIEnv, class: &str, msg: impl AsRef<str>) {
    if matches!(env.exception_check(), Ok(false)) {
        let _ = env.throw_new(class, msg.as_ref());
    }
}

fn panic_payload_message(payload: &(dyn std::any::Any + Send)) -> String {
    if let Some(message) = payload.downcast_ref::<&str>() {
        (*message).to_string()
    } else if let Some(message) = payload.downcast_ref::<String>() {
        message.clone()
    } else {
        "非字符串 panic payload".to_string()
    }
}

fn throw_panic(env: &mut JNIEnv, payload: Box<dyn std::any::Any + Send>) {
    if matches!(env.exception_check(), Ok(false)) {
        let message = format!("Rust panic: {}", panic_payload_message(payload.as_ref()));
        let _ = env.throw_new("java/lang/IllegalStateException", message);
    }
}

enum GlobalRefError {
    Pending,
    Null,
    Jni(String),
}

impl GlobalRefError {
    fn detail(&self) -> String {
        match self {
            Self::Pending => "JVM 上已有 pending exception".to_string(),
            Self::Null => "JNI 返回了空全局引用".to_string(),
            Self::Jni(message) => message.clone(),
        }
    }
}

/// `jni 0.21` 的 `new_global_ref` 是 unchecked JNI：OOM 时可能返回包装 null 的
/// `Ok(GlobalRef)`，同时 JVM 上留着 pending exception。这里把三种失败形态统一收口，
/// 调用方不得在失败后继续做 JNI 调用。
fn acquire_global_ref<'local, 'other, O>(
    env: &mut JNIEnv<'local>,
    obj: O,
) -> std::result::Result<GlobalRef, GlobalRefError>
where
    O: AsRef<JObject<'other>>,
{
    let global = match env.new_global_ref(obj) {
        Ok(global) => global,
        Err(err) => {
            if matches!(env.exception_check(), Ok(true)) {
                return Err(GlobalRefError::Pending);
            }
            return Err(GlobalRefError::Jni(err.to_string()));
        }
    };
    let is_null = global.as_obj().is_null();
    let has_pending = matches!(env.exception_check(), Ok(true));
    if is_null || has_pending {
        drop(global);
        return Err(if has_pending {
            GlobalRefError::Pending
        } else {
            GlobalRefError::Null
        });
    }
    Ok(global)
}

/// 入口级全局引用：失败时保留已有 Java 异常；没有 pending exception 时补抛
/// `IllegalStateException`，返回 `None` 让 JNI 入口直接返回 `-1`。
fn require_global_ref<'local, 'other, O>(
    env: &mut JNIEnv<'local>,
    obj: O,
    what: &str,
) -> Option<GlobalRef>
where
    O: AsRef<JObject<'other>>,
{
    match acquire_global_ref(env, obj) {
        Ok(global) => Some(global),
        Err(GlobalRefError::Pending) => None,
        Err(err) => {
            throw_new(
                env,
                "java/lang/IllegalStateException",
                format!("{what}：{}", err.detail()),
            );
            None
        }
    }
}

/// 从两个 `String[]` 组装页面计划。
fn collect_pages(
    env: &mut JNIEnv,
    item_ids: &JObjectArray,
    file_names: &JObjectArray,
) -> Option<Vec<CbzPage>> {
    let ids = match env.get_array_length(item_ids) {
        Ok(n) => n,
        Err(e) => {
            throw_new(
                env,
                "java/lang/IllegalArgumentException",
                format!("无法读取 itemIds：{e}"),
            );
            return None;
        }
    };
    let names = match env.get_array_length(file_names) {
        Ok(n) => n,
        Err(e) => {
            throw_new(
                env,
                "java/lang/IllegalArgumentException",
                format!("无法读取 fileNames：{e}"),
            );
            return None;
        }
    };
    if ids != names {
        let _ = env.throw_new(
            "java/lang/IllegalArgumentException",
            format!("itemIds 与 fileNames 长度不一致：{ids} vs {names}"),
        );
        return None;
    }
    let mut out = Vec::with_capacity(ids as usize);
    for i in 0..ids {
        let id_obj = match env.get_object_array_element(item_ids, i) {
            Ok(obj) => obj,
            Err(e) => {
                throw_new(
                    env,
                    "java/lang/IllegalArgumentException",
                    format!("无法读取 itemIds[{i}]：{e}"),
                );
                return None;
            }
        };
        let name_obj = match env.get_object_array_element(file_names, i) {
            Ok(obj) => obj,
            Err(e) => {
                let _ = env.delete_local_ref(id_obj);
                throw_new(
                    env,
                    "java/lang/IllegalArgumentException",
                    format!("无法读取 fileNames[{i}]：{e}"),
                );
                return None;
            }
        };
        let id: JString = id_obj.into();
        let name: JString = name_obj.into();
        let id_is_null = id.is_null();
        let name_is_null = name.is_null();
        if id_is_null || name_is_null {
            let _ = env.delete_local_ref(id);
            let _ = env.delete_local_ref(name);
            let array = if id_is_null { "itemIds" } else { "fileNames" };
            throw_new(
                env,
                "java/lang/IllegalArgumentException",
                format!("{array}[{i}] 不能为 null"),
            );
            return None;
        }
        let id_s = jstring_to_string(env, &id);
        let name_s = jstring_to_string(env, &name);
        // get_object_array_element 每次给一个局部引用，同样不能留到 native 帧结束
        // （每页 2 个，千页就是几千个）。
        let _ = env.delete_local_ref(id);
        let _ = env.delete_local_ref(name);
        if id_s.is_none() || name_s.is_none() {
            let array = if id_s.is_none() {
                "itemIds"
            } else {
                "fileNames"
            };
            throw_new(
                env,
                "java/lang/IllegalArgumentException",
                format!("{array}[{i}] 不是合法的 Java 字符串"),
            );
            return None;
        }
        out.push(CbzPage::new(id_s?, name_s?));
    }
    Some(out)
}

// ============================ JNI 入口 ============================

/// `PixFoldNative.writeCbz(...)`：流式写出一卷 CBZ。
///
/// 返回写出的图片条目数（不含 `ComicInfo.xml`）；失败返回 `-1` 并抛异常。
///
/// # 参数顺序必须与 Kotlin 侧 `external fun` 逐一对齐
///
/// JNI 不做类型检查 —— 错位不会报错，只会读到垃圾然后崩溃。
#[unsafe(no_mangle)]
pub extern "system" fn Java_com_cyanix_pixfold_nativebridge_PixFoldNative_writeCbz(
    env: JNIEnv,
    _class: JClass,
    out: JObject,
    comic_info_xml: JString,
    item_ids: JObjectArray,
    file_names: JObjectArray,
    source: JObject,
    time_millis: jlong,
    utc_offset_seconds: jint,
    progress: JObject,
) -> jint {
    let raw_env = env.get_native_interface();
    match std::panic::catch_unwind(std::panic::AssertUnwindSafe(move || {
        write_cbz_impl(
            env,
            _class,
            out,
            comic_info_xml,
            item_ids,
            file_names,
            source,
            time_millis,
            utc_offset_seconds,
            progress,
        )
    })) {
        Ok(result) => result,
        Err(payload) => {
            if let Ok(mut env) = unsafe { JNIEnv::from_raw(raw_env) } {
                throw_panic(&mut env, payload);
            }
            -1
        }
    }
}

fn write_cbz_impl(
    mut env: JNIEnv,
    _class: JClass,
    out: JObject,
    comic_info_xml: JString,
    item_ids: JObjectArray,
    file_names: JObjectArray,
    source: JObject,
    time_millis: jlong,
    utc_offset_seconds: jint,
    progress: JObject,
) -> jint {
    let Some(xml) = jstring_to_string(&mut env, &comic_info_xml) else {
        throw_new(
            &mut env,
            "java/lang/IllegalArgumentException",
            if comic_info_xml.is_null() {
                "comicInfoXml 不能为 null"
            } else {
                "comicInfoXml 不是合法的 Java 字符串"
            },
        );
        return -1;
    };

    let Some(pages) = collect_pages(&mut env, &item_ids, &file_names) else {
        return -1;
    };

    let env_ptr = env.get_native_interface();

    let Some(out_ref) = require_global_ref(&mut env, &out, "无法持有输出流引用") else {
        return -1;
    };
    let Some(source_ref) = require_global_ref(&mut env, &source, "无法持有页来源引用")
    else {
        return -1;
    };
    let Some(progress_ref) = require_global_ref(&mut env, &progress, "无法持有进度回调引用")
    else {
        return -1;
    };

    let page_count = pages.len();
    let out_raw = unsafe { JObject::from_raw(out_ref.as_obj().as_raw()) };
    let mut writer = JavaWriter {
        env: env_ptr,
        out: out_raw,
    };
    let page_close_failure: PageCloseFailureSlot = Rc::new(RefCell::new(None));
    let opener_close_failure = Rc::clone(&page_close_failure);

    let mut opener = |item_id: &str| -> Option<Box<dyn Read + '_>> {
        let mut env = unsafe { JNIEnv::from_raw(env_ptr) }.ok()?;
        let key = match env.new_string(item_id) {
            Ok(key) => key,
            Err(_) => return None,
        };
        let stream = match env
            .call_method(
                source_ref.as_obj(),
                "openFor",
                SIG_OPEN_FOR,
                &[JValue::Object(&key)],
            )
            .and_then(|value| value.l())
        {
            Ok(stream) => stream,
            Err(_) => {
                let _ = env.delete_local_ref(key);
                return None;
            }
        };
        if stream.is_null() {
            let _ = env.delete_local_ref(key);
            return None;
        }
        // 这里必须**把 `GlobalRef` 存进 `JavaReader`**，不能只存裸指针 —— 见该结构体的文档。
        let global = match acquire_global_ref(&mut env, &stream) {
            Ok(global) => global,
            Err(GlobalRefError::Pending) => {
                let _ = env.delete_local_ref(stream);
                let _ = env.delete_local_ref(key);
                return None;
            }
            Err(err) => {
                let _ = env.delete_local_ref(stream);
                let _ = env.delete_local_ref(key);
                throw_new(
                    &mut env,
                    "java/lang/IllegalStateException",
                    format!("无法持有页流引用：{}", err.detail()),
                );
                return None;
            }
        };
        let _ = env.delete_local_ref(stream);
        let _ = env.delete_local_ref(key);
        Some(Box::new(JavaReader {
            env: env_ptr,
            input: global,
            close_on_drop: true,
            close_failure: Some(Rc::clone(&opener_close_failure)),
            buffer: None,
            buffer_len: 0,
        }) as Box<dyn Read + '_>)
    };

    // 注意：`write_cbz` 返回的写入器借用着 `writer`，所以这里**先**把结果转成
    // 「成功/错误」两态再 drop —— 否则会撞上借用检查器。
    let result: std::result::Result<&mut JavaWriter, CoreError> = write_cbz(
        &mut writer,
        &xml,
        &pages,
        &mut opener,
        EntryTime {
            millis: time_millis,
            utc_offset_seconds,
        },
        SINGLE_PASS_LIMIT_BYTES,
        |done, total| {
            let mut env = unsafe { JNIEnv::from_raw(env_ptr) }
                .map_err(|e| CoreError::Io(format!("进度回调 JNIEnv 无效：{e}")))?;
            env.call_method(
                progress_ref.as_obj(),
                "onPageWritten",
                SIG_ON_PAGE_WRITTEN,
                &[JValue::Int(done as i32), JValue::Int(total as i32)],
            )
            .map(|_| ())
            .map_err(|e| CoreError::Io(format!("onPageWritten 失败：{e}")))
        },
    );

    // `write_cbz` 把写入器还回来（「不关闭调用方的流」这条契约的形式）。
    // 先把借用结束掉再判结果 —— 否则 drop 会撞上借用检查器。
    let outcome = result.map(|_| ());
    drop(writer);
    let close_failure = page_close_failure.borrow_mut().take();

    if let Some(failure) = close_failure {
        let has_pending = matches!(env.exception_check(), Ok(true));
        if outcome.is_ok() || !has_pending {
            match failure {
                PageCloseFailure::Thrown(global) => {
                    let throwable: &JThrowable = global.as_obj().into();
                    if env.throw(throwable).is_err() {
                        throw_new(&mut env, "java/io/IOException", "页面流 close 异常无法恢复");
                    }
                }
                PageCloseFailure::Jni(message) => {
                    throw_new(&mut env, "java/io/IOException", message);
                }
            }
            return -1;
        }
    }

    match outcome {
        Ok(()) => page_count as jint,
        Err(e) => {
            raise(&mut env, &e);
            -1
        }
    }
}

// ============================ 元数据转写 ============================

/// Kotlin 侧 `SpillSlot` 的三个回调方法签名。
const SIG_SLOT_WRITE: &str = "([B)V";
const SIG_SLOT_FINISH: &str = "()V";
const SIG_SLOT_READ: &str = "([B)I";
const SIG_SLOT_DISCARD: &str = "()V";

/// 把 Kotlin 的 `SpillSlot` 包成 Rust 的 [`crate::spill::SpillSlot`]。
///
/// 这是「替掉 `domain/` 里唯一那处 `java.io.File`」的落点：领域层只说「给我一个能写、
/// 能回读、能删的槽位」，具体是 `cacheDir` 下的临时文件还是别的东西，由 Kotlin 平台层决定。
struct JavaSpillSlot {
    env: *mut RawEnv,
    slot: GlobalRef,
    discarded: bool,
}

impl JavaSpillSlot {
    fn env(&self) -> crate::Result<JNIEnv<'static>> {
        // SAFETY: 同模块文档 —— 同一线程、同步执行。
        unsafe { JNIEnv::from_raw(self.env) }
            .map_err(|err| CoreError::Io(format!("JNIEnv 指针无效：{err}")))
    }
}

impl crate::spill::SpillSlot for JavaSpillSlot {
    fn write(&mut self, bytes: &[u8]) -> crate::Result<()> {
        let mut env = self.env()?;
        let slot = self.slot.as_obj();
        let arr = env
            .new_byte_array(bytes.len() as i32)
            .map_err(|e| CoreError::Io(format!("new_byte_array 失败：{e}")))?;
        let signed: Vec<i8> = bytes.iter().map(|b| *b as i8).collect();
        env.set_byte_array_region(&arr, 0, &signed)
            .map_err(|e| CoreError::Io(format!("set_byte_array_region 失败：{e}")))?;
        let call = env.call_method(slot, "write", SIG_SLOT_WRITE, &[JValue::Object(&arr)]);
        let _ = env.delete_local_ref(arr);
        call.map_err(|e| CoreError::Io(format!("SpillSlot.write 失败：{e}")))?;
        Ok(())
    }

    fn finish_write(&mut self) -> crate::Result<()> {
        let mut env = self.env()?;
        let slot = self.slot.as_obj();
        env.call_method(slot, "finishWrite", SIG_SLOT_FINISH, &[])
            .map_err(|e| CoreError::Io(format!("SpillSlot.finishWrite 失败：{e}")))?;
        Ok(())
    }

    fn read(&mut self, buf: &mut [u8]) -> crate::Result<usize> {
        if buf.is_empty() {
            return Ok(0);
        }
        let mut env = self.env()?;
        let slot = self.slot.as_obj();
        let arr = env
            .new_byte_array(buf.len() as i32)
            .map_err(|e| CoreError::Io(format!("new_byte_array 失败：{e}")))?;
        let call = env.call_method(slot, "read", SIG_SLOT_READ, &[JValue::Object(&arr)]);
        let n = call
            .map_err(|e| CoreError::Io(format!("SpillSlot.read 失败：{e}")))?
            .i()
            .map_err(|e| CoreError::Io(format!("SpillSlot.read 返回值不是 int：{e}")))?;
        if n > i32::try_from(buf.len()).unwrap_or(i32::MAX) {
            let _ = env.delete_local_ref(arr);
            return Err(CoreError::Io(format!(
                "SpillSlot.read 返回值 {n} 超过缓冲区长度 {}",
                buf.len()
            )));
        }
        if n <= 0 {
            let _ = env.delete_local_ref(arr);
            return Ok(0);
        }
        let mut signed = vec![0i8; n as usize];
        let region = env.get_byte_array_region(&arr, 0, &mut signed);
        let _ = env.delete_local_ref(arr);
        region.map_err(|e| CoreError::Io(format!("get_byte_array_region 失败：{e}")))?;
        for (i, b) in signed.iter().enumerate() {
            buf[i] = *b as u8;
        }
        Ok(n as usize)
    }

    fn discard(&mut self) {
        if self.discarded {
            return;
        }
        self.discarded = true;
        // 失败路径上被调用：先暂存原始异常，清理后原样恢复，既不能漏删临时文件，
        // 也不能让清理抛出的新异常盖掉原始错误。
        if let Ok(mut env) = unsafe { JNIEnv::from_raw(self.env) } {
            let pending = match env.exception_occurred() {
                Ok(ex) if !ex.is_null() => {
                    let _ = env.exception_clear();
                    Some(ex)
                }
                _ => None,
            };
            let _ = env.call_method(self.slot.as_obj(), "discard", SIG_SLOT_DISCARD, &[]);
            if matches!(env.exception_check(), Ok(true)) {
                let _ = env.exception_clear();
            }
            if let Some(pending) = pending {
                if matches!(env.exception_check(), Ok(false)) {
                    let _ = env.throw(&pending);
                }
                let _ = env.delete_local_ref(pending);
            }
        }
    }
}

impl Drop for JavaSpillSlot {
    fn drop(&mut self) {
        // 正常路径已经显式 discard；panic/unwind 或异常提前返回时由这里兜底。
        crate::spill::SpillSlot::discard(self);
    }
}

/// Kotlin 的 `SpillStore`（造槽位的地方）。
struct JavaSpillStore {
    env: *mut RawEnv,
    store: JObject<'static>,
}

impl crate::spill::SpillStore for JavaSpillStore {
    fn create(&self) -> Option<Box<dyn crate::spill::SpillSlot + '_>> {
        let mut env = unsafe { JNIEnv::from_raw(self.env) }.ok()?;
        let created = env
            .call_method(
                &unsafe { JObject::from_raw(self.store.as_raw()) },
                "create",
                "()Lcom/cyanix/pixfold/domain/pack/SpillSlot;",
                &[],
            )
            .ok()?
            .l()
            .ok()?;
        if created.is_null() {
            return None;
        }
        let global = acquire_global_ref(&mut env, &created);
        let _ = env.delete_local_ref(created);
        match global {
            Ok(global) => Some(Box::new(JavaSpillSlot {
                env: self.env,
                slot: global,
                discarded: false,
            })),
            Err(GlobalRefError::Pending) => None,
            Err(err) => {
                throw_new(
                    &mut env,
                    "java/lang/IllegalStateException",
                    format!("无法持有 spill 槽位引用：{}", err.detail()),
                );
                None
            }
        }
    }
}

/// `PixFoldNative.rewriteCbz(...)`：把已有 CBZ 里的 `ComicInfo.xml` 换掉。
///
/// 返回写出的条目总数（含新的 ComicInfo.xml）；失败返回 `-1` 并抛异常。
///
/// `spillStore` 传 `null` 表示「我确认不会有需要落盘的条目」—— 遇到 DEFLATED 或
/// 超限条目会**报错**而不是退化成爆内存。
#[unsafe(no_mangle)]
pub extern "system" fn Java_com_cyanix_pixfold_nativebridge_PixFoldNative_rewriteCbz(
    env: JNIEnv,
    _class: JClass,
    input: JObject,
    out: JObject,
    comic_info_xml: JString,
    time_millis: jlong,
    utc_offset_seconds: jint,
    inline_limit: jlong,
    spill_store: JObject,
    on_entry_written: JObject,
    should_stop: JObject,
) -> jint {
    let raw_env = env.get_native_interface();
    match std::panic::catch_unwind(std::panic::AssertUnwindSafe(move || {
        rewrite_cbz_impl(
            env,
            _class,
            input,
            out,
            comic_info_xml,
            time_millis,
            utc_offset_seconds,
            inline_limit,
            spill_store,
            on_entry_written,
            should_stop,
        )
    })) {
        Ok(result) => result,
        Err(payload) => {
            if let Ok(mut env) = unsafe { JNIEnv::from_raw(raw_env) } {
                throw_panic(&mut env, payload);
            }
            -1
        }
    }
}

fn rewrite_cbz_impl(
    mut env: JNIEnv,
    _class: JClass,
    input: JObject,
    out: JObject,
    comic_info_xml: JString,
    time_millis: jlong,
    utc_offset_seconds: jint,
    inline_limit: jlong,
    spill_store: JObject,
    on_entry_written: JObject,
    should_stop: JObject,
) -> jint {
    if inline_limit < 0 {
        throw_new(
            &mut env,
            "java/lang/IllegalArgumentException",
            format!("inlineLimit 不能为负数：{inline_limit}"),
        );
        return -1;
    }

    let Some(xml) = jstring_to_string(&mut env, &comic_info_xml) else {
        throw_new(
            &mut env,
            "java/lang/IllegalArgumentException",
            if comic_info_xml.is_null() {
                "comicInfoXml 不能为 null"
            } else {
                "comicInfoXml 不是合法的 Java 字符串"
            },
        );
        return -1;
    };

    let env_ptr = env.get_native_interface();

    let Some(input_ref) = require_global_ref(&mut env, &input, "无法持有输入流引用")
    else {
        return -1;
    };
    let Some(out_ref) = require_global_ref(&mut env, &out, "无法持有输出流引用") else {
        return -1;
    };
    let Some(progress_ref) =
        require_global_ref(&mut env, &on_entry_written, "无法持有进度回调引用")
    else {
        return -1;
    };
    let Some(stop_ref) = require_global_ref(&mut env, &should_stop, "无法持有停止回调引用")
    else {
        return -1;
    };
    let spill_ref = if spill_store.is_null() {
        None
    } else {
        let Some(spill_ref) = require_global_ref(&mut env, &spill_store, "无法持有 spill 仓库引用")
        else {
            return -1;
        };
        Some(spill_ref)
    };

    let out_raw = unsafe { JObject::from_raw(out_ref.as_obj().as_raw()) };
    let mut writer = JavaWriter {
        env: env_ptr,
        out: out_raw,
    };

    let mut reader = JavaReader {
        env: env_ptr,
        // 直接把 `GlobalRef` 交给它 —— 见 `JavaReader` 文档里那个悬空指针的教训。
        input: input_ref,
        close_on_drop: false,
        close_failure: None,
        buffer: None,
        buffer_len: 0,
    };

    let store = spill_ref.as_ref().map(|r| JavaSpillStore {
        env: env_ptr,
        store: unsafe { JObject::from_raw(r.as_obj().as_raw()) },
    });

    let options = crate::rewrite::RewriteOptions {
        comic_info_xml: xml,
        time: EntryTime {
            millis: time_millis,
            utc_offset_seconds,
        },
        inline_limit: inline_limit as u64,
    };

    let result = crate::rewrite::rewrite_cbz(
        &mut reader,
        &mut writer,
        &options,
        store.as_ref().map(|s| s as &dyn crate::spill::SpillStore),
        |done, total| {
            let mut env = unsafe { JNIEnv::from_raw(env_ptr) }
                .map_err(|e| CoreError::Io(format!("进度回调 JNIEnv 无效：{e}")))?;
            env.call_method(
                progress_ref.as_obj(),
                "onEntryWritten",
                "(II)V",
                &[JValue::Int(done as i32), JValue::Int(total as i32)],
            )
            .map(|_| ())
            .map_err(|e| CoreError::Io(format!("onEntryWritten 失败：{e}")))
        },
        || {
            let mut env = unsafe { JNIEnv::from_raw(env_ptr) }
                .map_err(|e| CoreError::Io(format!("停止信号 JNIEnv 无效：{e}")))?;
            env.call_method(stop_ref.as_obj(), "shouldStop", "()Z", &[])
                .and_then(|v| v.z())
                .map_err(|e| CoreError::Io(format!("shouldStop 失败：{e}")))
        },
    );

    let outcome = result.map(|(_, stats)| stats.written_entries);
    drop(writer);

    match outcome {
        Ok(written) => written as jint,
        Err(e) => {
            raise(&mut env, &e);
            -1
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn panic_payload_message_handles_str_and_string_payloads() {
        let static_payload: Box<dyn std::any::Any + Send> = Box::new("boom");
        assert_eq!(
            panic_payload_message(static_payload.as_ref()),
            "boom".to_string()
        );

        let owned_payload: Box<dyn std::any::Any + Send> = Box::new("boom".to_string());
        assert_eq!(
            panic_payload_message(owned_payload.as_ref()),
            "boom".to_string()
        );

        let other_payload: Box<dyn std::any::Any + Send> = Box::new(7u32);
        assert_eq!(
            panic_payload_message(other_payload.as_ref()),
            "非字符串 panic payload".to_string()
        );
    }

    #[test]
    fn catch_unwind_captures_a_panic_payload_for_java_conversion() {
        let payload = std::panic::catch_unwind(|| panic!("injected panic"))
            .expect_err("panic 应被 catch_unwind 捕获");
        assert_eq!(panic_payload_message(payload.as_ref()), "injected panic");
    }
}
