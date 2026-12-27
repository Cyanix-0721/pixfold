package com.cyanix.pixfold.domain.settings

import java.util.Locale

private const val DKMA_ROOT_URL = "https://dontkillmyapp.com/"

private data class VendorGuide(
    val slug: String,
    val label: String,
)

private val VENDOR_GUIDES: Map<String, VendorGuide> = mapOf(
    "oneplus" to VendorGuide("oneplus", "OnePlus"),
    "oppo" to VendorGuide("oppo", "OPPO"),
    "xiaomi" to VendorGuide("xiaomi", "Xiaomi"),
    "redmi" to VendorGuide("xiaomi", "Xiaomi"),
    "poco" to VendorGuide("xiaomi", "Xiaomi"),
    "samsung" to VendorGuide("samsung", "Samsung"),
    "huawei" to VendorGuide("huawei", "Huawei"),
    "honor" to VendorGuide("huawei", "Huawei"),
    "vivo" to VendorGuide("vivo", "vivo"),
    "iqoo" to VendorGuide("vivo", "vivo"),
    "realme" to VendorGuide("realme", "realme"),
    "nothing" to VendorGuide("nothing", "Nothing"),
    "google" to VendorGuide("google", "Google"),
)

/**
 * 按设备制造商返回 Don't Kill My App 的直达指南链接，未知厂商回退首页。
 */
fun dontKillMyAppUrlFor(manufacturer: String): String {
    val key = manufacturer.trim().lowercase(Locale.ROOT)
    val guide = VENDOR_GUIDES[key] ?: return DKMA_ROOT_URL
    return "$DKMA_ROOT_URL${guide.slug}"
}

/**
 * 按设备制造商返回面向用户展示的厂商名，未知厂商返回 `null`（展示通用说明）。
 */
fun dontKillMyAppVendorLabel(manufacturer: String): String? {
    val key = manufacturer.trim().lowercase(Locale.ROOT)
    return VENDOR_GUIDES[key]?.label
}
