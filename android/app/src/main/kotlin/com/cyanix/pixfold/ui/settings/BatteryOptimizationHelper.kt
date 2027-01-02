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
 * 未忽略时优先发起系统原生一键忽略电池优化确认窗；
 * 已忽略或部分 ROM 不支持该 Intent 时，优先打开系统电池优化设置页（不带 data URI，否则部分系统会抛 ActivityNotFoundException）；
 * 系统电池优化设置页也不可用时，回退打开本应用详情页；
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

    val batterySettingsLaunched = runCatching {
        context.startActivity(
            Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        true
    }.getOrDefault(false)
    if (batterySettingsLaunched) return

    val appDetailsLaunched = runCatching {
        context.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkgUri)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        true
    }.getOrDefault(false)
    if (!appDetailsLaunched) {
        Toast.makeText(context, failedMessage, Toast.LENGTH_SHORT).show()
    }
}
