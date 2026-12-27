package com.cyanix.pixfold.ui.settings

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.core.net.toUri

/**
 * 查询本应用当前是否已被系统加入电池优化白名单（查询无需权限）。
 */
internal fun isIgnoringBatteryOptimizations(context: Context): Boolean {
    val power = context.getSystemService(PowerManager::class.java) ?: return false
    return runCatching { power.isIgnoringBatteryOptimizations(context.packageName) }
        .getOrDefault(false)
}

/**
 * 方式 1：未忽略时优先发起系统原生一键忽略电池优化确认窗；
 * 已忽略或部分 ROM 不支持该 Intent 时，自动回退打开本应用详情页；
 * 仍无可用页面时弹 Toast 提示（绝不崩溃）。
 */
@SuppressLint("BatteryLife")
internal fun openBatteryOptimizationRequest(context: Context, failedMessage: String) {
    val pkgUri = "package:${context.packageName}".toUri()
    val launched = if (!isIgnoringBatteryOptimizations(context)) {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, pkgUri)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            true
        }.getOrDefault(false)
    } else {
        false
    }
    if (launched) return

    val fallbackLaunched = runCatching {
        context.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkgUri)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        true
    }.getOrDefault(false)
    if (!fallbackLaunched) {
        Toast.makeText(context, failedMessage, Toast.LENGTH_SHORT).show()
    }
}
