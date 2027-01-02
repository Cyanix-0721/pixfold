package com.cyanix.pixfold.domain.settings

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class BackgroundKeepAliveTest {

    @Test
    fun `maps known manufacturers case-insensitively and trims whitespace`() {
        val cases = listOf(
            "OnePlus" to ("https://dontkillmyapp.com/oneplus" to "OnePlus"),
            "  oneplus  " to ("https://dontkillmyapp.com/oneplus" to "OnePlus"),
            "OPPO" to ("https://dontkillmyapp.com/oppo" to "OPPO"),
            "Xiaomi" to ("https://dontkillmyapp.com/xiaomi" to "Xiaomi"),
            "Redmi" to ("https://dontkillmyapp.com/xiaomi" to "Xiaomi"),
            "POCO" to ("https://dontkillmyapp.com/xiaomi" to "Xiaomi"),
            "samsung" to ("https://dontkillmyapp.com/samsung" to "Samsung"),
            "HUAWEI" to ("https://dontkillmyapp.com/huawei" to "Huawei"),
            "Honor" to ("https://dontkillmyapp.com/huawei" to "Huawei"),
            "vivo" to ("https://dontkillmyapp.com/vivo" to "vivo"),
            "realme" to ("https://dontkillmyapp.com/realme" to "realme"),
            "Nothing" to ("https://dontkillmyapp.com/nothing" to "Nothing"),
            "Google" to ("https://dontkillmyapp.com/google" to "Google"),
        )
        for ((input, expected) in cases) {
            val (url, label) = expected
            assertEquals(url, dontKillMyAppUrlFor(input), "URL mismatch for $input")
            assertEquals(label, dontKillMyAppVendorLabel(input), "Label mismatch for $input")
        }
    }

    @Test
    fun `unknown or blank manufacturer falls back to root guide with null label`() {
        listOf("", "   ", "AcmePhone", "unknown").forEach { input ->
            assertEquals("https://dontkillmyapp.com/", dontKillMyAppUrlFor(input))
            assertNull(dontKillMyAppVendorLabel(input))
        }
    }
}
