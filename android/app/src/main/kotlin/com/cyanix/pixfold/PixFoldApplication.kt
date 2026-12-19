package com.cyanix.pixfold

import android.app.Application
import android.util.Log
import com.cyanix.pixfold.nativebridge.FileSpillStore
import com.cyanix.pixfold.nativebridge.NativeCbzCodec

/**
 * 进程入口。目前只做一件事：**装上 Rust 核心实现**。
 *
 * ## 为什么不在 `MainActivity.onCreate` 里装
 *
 * `PackTaskService` 可以在 Activity 已被回收时继续跑；而它要调 `CbzCodecRegistry`。
 * 装在 Application 上，进程活着就一定装过（Activity 与 Service 共享同一个进程）。
 *
 * ## 装不上会怎样
 *
 * `NativeCbzCodec.installIfAvailable()` 在 `.so` 缺失时返回 false，**静默退回
 * Kotlin 实现**。这不是「以后再说」—— 生产 APK 里 `.so` 由 `cargoBuildAndroid` 生成
 * 并打进 jniLibs；装不上说明构建链断了，日志会留一条 warning。
 */
class PixFoldApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        runCatching {
            FileSpillStore.cleanupStale(cacheDir)
        }.onFailure {
            Log.w(TAG, "清理残留的 CBZ spill 文件失败", it)
        }
        val installed = NativeCbzCodec.installIfAvailable()
        if (!installed) {
            Log.w(TAG, "Rust 核心不可用，退回 Kotlin 实现（检查 libpixfold_core.so 是否打进 APK）")
        }
    }

    private companion object {
        const val TAG = "PixFoldApplication"
    }
}
