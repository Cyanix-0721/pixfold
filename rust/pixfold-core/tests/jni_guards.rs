//! JNI 桥接层的源码守卫。
//!
//! 这里不执行 Java 代码：`jni 0.21` 的 `new_global_ref` 是 unchecked JNI，OOM 时
//! 可能返回包装 null 的 `Ok(GlobalRef)`，同时 JVM 上留着 pending exception。
//! 只靠类型系统看不到这条失败路径，因此用源码断言防止以后又把它 `.ok()` 吞掉。

const ANDROID_RS: &str = include_str!("../src/android.rs");
const RUST_CARGO_TOML: &str = include_str!("../../Cargo.toml");

#[test]
fn android_bridge_never_swallows_new_global_ref_failures_with_ok() {
    let code = ANDROID_RS
        .lines()
        .filter(|line| !line.trim_start().starts_with("//"))
        .collect::<Vec<_>>()
        .join("\n");
    for statement in code.split(';') {
        if statement.contains("new_global_ref") {
            assert!(
                !statement.contains(".ok()"),
                "new_global_ref 失败不能降级为 None 后继续执行：\n{statement}"
            );
        }
    }
}

#[test]
fn jni_entries_use_unwind_and_catch_panics() {
    assert!(
        RUST_CARGO_TOML.contains("panic = \"unwind\""),
        "JNI 入口需要 unwind 才能执行 catch_unwind 与 Drop 清理"
    );
    assert!(
        !RUST_CARGO_TOML.contains("panic = \"abort\""),
        "panic=abort 会绕过 JNI 的 catch_unwind"
    );
    assert!(
        ANDROID_RS.matches("catch_unwind").count() >= 2,
        "writeCbz 与 rewriteCbz 两个 JNI 入口都必须包 catch_unwind"
    );
}

#[test]
fn android_bridge_has_no_expect_or_unwrap_on_the_entry_path() {
    let code = ANDROID_RS
        .lines()
        .filter(|line| !line.trim_start().starts_with("//"))
        .collect::<Vec<_>>()
        .join("\n");
    for statement in code.split(';') {
        assert!(
            !statement.contains(".expect(") && !statement.contains(".unwrap("),
            "JNI 入口链不应依赖 expect/unwrap：\n{statement}"
        );
    }
}
