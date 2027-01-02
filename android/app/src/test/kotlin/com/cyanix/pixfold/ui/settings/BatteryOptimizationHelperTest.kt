package com.cyanix.pixfold.ui.settings

import android.app.Application
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.os.PowerManager
import android.provider.Settings
import androidx.core.net.toUri
import androidx.test.core.app.ApplicationProvider
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BatteryOptimizationHelperTest {

    private class RecordingContext(
        base: Context,
        private val failingActions: Set<String> = emptySet(),
    ) : ContextWrapper(base) {
        val startedIntents: MutableList<Intent> = mutableListOf()

        override fun startActivity(intent: Intent) {
            startedIntents += intent
            if (intent.action in failingActions) {
                throw ActivityNotFoundException("simulated: ${intent.action}")
            }
        }
    }

    private fun appContext(ignored: Boolean): Application {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val power = app.getSystemService(PowerManager::class.java)
        Shadows.shadowOf(power).setIgnoringBatteryOptimizations(app.packageName, ignored)
        return app
    }

    @Test
    fun whenNotIgnored_launchesOneTapRequestWithPackageUri() {
        val app = appContext(ignored = false)
        val ctx = RecordingContext(app)

        openBatteryOptimizationRequest(ctx, "open failed")

        assertEquals(1, ctx.startedIntents.size)
        val intent = ctx.startedIntents.single()
        assertEquals(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, intent.action)
        assertEquals("package:${app.packageName}".toUri(), intent.data)
        assertNotEquals(0, intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    @Test
    fun whenAlreadyIgnored_opensSystemBatteryOptimizationSettingsWithoutDataUri() {
        val app = appContext(ignored = true)
        val ctx = RecordingContext(app)

        openBatteryOptimizationRequest(ctx, "open failed")

        assertEquals(1, ctx.startedIntents.size)
        val intent = ctx.startedIntents.single()
        assertEquals(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS, intent.action)
        assertNull(intent.data)
        assertNotEquals(0, intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    @Test
    fun whenOneTapRequestFails_fallsBackToSystemBatteryOptimizationSettings() {
        val app = appContext(ignored = false)
        val ctx = RecordingContext(
            base = app,
            failingActions = setOf(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS),
        )

        openBatteryOptimizationRequest(ctx, "open failed")

        assertEquals(2, ctx.startedIntents.size)
        val first = ctx.startedIntents[0]
        assertEquals(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, first.action)
        assertEquals("package:${app.packageName}".toUri(), first.data)

        val second = ctx.startedIntents[1]
        assertEquals(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS, second.action)
        assertNull(second.data)
        assertNotEquals(0, second.flags and Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    @Test
    fun whenSystemBatterySettingsFails_fallsBackToAppDetailsSettings() {
        val app = appContext(ignored = true)
        val ctx = RecordingContext(
            base = app,
            failingActions = setOf(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
        )

        openBatteryOptimizationRequest(ctx, "open failed")

        assertEquals(2, ctx.startedIntents.size)
        val first = ctx.startedIntents[0]
        assertEquals(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS, first.action)
        assertNull(first.data)

        val second = ctx.startedIntents[1]
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, second.action)
        assertEquals("package:${app.packageName}".toUri(), second.data)
        assertNotEquals(0, second.flags and Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    @Test
    fun whenAllIntentsFail_showsToastWithoutThrowing() {
        val app = appContext(ignored = false)
        val ctx = RecordingContext(
            base = app,
            failingActions = setOf(
                Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS,
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            ),
        )

        openBatteryOptimizationRequest(ctx, "open failed")

        assertEquals(3, ctx.startedIntents.size)
        assertEquals(
            listOf(
                Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS,
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            ),
            ctx.startedIntents.map { it.action },
        )
        assertEquals("open failed", ShadowToast.getTextOfLatestToast())
    }
}
