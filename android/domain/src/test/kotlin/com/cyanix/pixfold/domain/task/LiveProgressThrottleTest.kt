package com.cyanix.pixfold.domain.task

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LiveProgressThrottleTest {

    private fun assertNear(expected: Float, actual: Float, eps: Float = 0.0001f) {
        assertTrue(
            abs(expected - actual) <= eps,
            "Expected $expected ± $eps, got $actual",
        )
    }

    @Test
    fun `computeContinuousFraction handles empty, single volume pages, multi volume, and clamping`() {
        assertNear(1f, computeContinuousFraction(0, 0, null, null))
        assertNear(0f, computeContinuousFraction(0, 1, 0, 1000))
        assertNear(0.35f, computeContinuousFraction(0, 1, 350, 1000))
        assertNear(0.75f, computeContinuousFraction(1, 2, 50, 100))
        assertNear(0.5f, computeContinuousFraction(1, 2, null, 100))
        assertNear(0.5f, computeContinuousFraction(1, 2, 50, 0))
        assertNear(1f, computeContinuousFraction(0, 1, 1500, 1000))
        assertNear(1f, computeContinuousFraction(2, 2, 10, 100))
        assertNear(0f, computeContinuousFraction(-1, 2, -5, 100))
    }

    @Test
    fun `shouldEmitLiveNotification emits on first, completion, delta, interval, and regression`() {
        assertTrue(shouldEmitLiveNotification(null, 0f, 0L, 0L))
        assertTrue(shouldEmitLiveNotification(0.99f, 1f, 1000L, 1010L))
        assertTrue(shouldEmitLiveNotification(0.10f, 0.125f, 1000L, 1010L))
        assertFalse(shouldEmitLiveNotification(0.10f, 0.11f, 1000L, 1100L))
        assertTrue(shouldEmitLiveNotification(0.10f, 0.105f, 1000L, 1250L))
        assertTrue(shouldEmitLiveNotification(0.50f, 0.10f, 1000L, 1010L))
        assertFalse(shouldEmitLiveNotification(1f, 1f, 1000L, 1100L))
    }

    @Test
    fun `computeTwoPhaseVolumeFraction is monotonic from checking through writing`() {
        assertNear(0f, computeTwoPhaseVolumeFraction(0, 1, PackStepStage.Checking, 0, 1599))
        assertNear(0.15f, computeTwoPhaseVolumeFraction(0, 1, PackStepStage.Checking, 800, 1600))
        val endCheck = computeTwoPhaseVolumeFraction(0, 1, PackStepStage.Checking, 1599, 1599)
        assertNear(0.30f, endCheck)
        val earlyWrite = computeTwoPhaseVolumeFraction(0, 1, PackStepStage.Writing, 145, 1599)
        assertTrue(earlyWrite > endCheck, "Writing progress ($earlyWrite) must stay >= end of checking ($endCheck)")
        assertNear(0.30f + 0.70f * (145f / 1599f), earlyWrite)
        assertNear(1f, computeTwoPhaseVolumeFraction(0, 1, PackStepStage.Writing, 1599, 1599))
        // Multi-volume: vol 0 finished (0.5), vol 1 checking complete (0.5 + 0.5*0.30 = 0.65)
        assertNear(0.65f, computeTwoPhaseVolumeFraction(1, 2, PackStepStage.Checking, 100, 100))
    }

    @Test
    fun `abbreviateNotificationFileName weights CJK width and preserves prefix and cbz suffix`() {
        assertEquals("", abbreviateNotificationFileName("   "))
        assertEquals("子産み島2&3_unzip (1).cbz", abbreviateNotificationFileName("子産み島2&3_unzip (1).cbz"))

        val cjkLong = "[超长作者名称] 非常非常长的漫画系列合集 第02卷 (1).cbz"
        val cjkShort = abbreviateNotificationFileName(cjkLong)
        assertTrue(cjkShort.contains("…"), "Expected middle ellipsis in $cjkShort")
        assertTrue(cjkShort.startsWith("[超长作者"), "Expected prefix preserved in $cjkShort")
        assertTrue(cjkShort.endsWith("(1).cbz"), "Expected trailing suffix preserved in $cjkShort")
        assertTrue(cjkShort.length <= 20, "CJK should be weighted 2x so string length stays compact, got ${cjkShort.length}: $cjkShort")

        val jpLong = "[Cior] 彼女がボクの知らないところで 第02卷.cbz"
        val jpShort = abbreviateNotificationFileName(jpLong)
        assertTrue(jpShort.contains("…"), "Expected middle ellipsis in $jpShort")
        assertTrue(jpShort.startsWith("[Cior] "), "Expected prefix preserved in $jpShort")
        assertTrue(jpShort.endsWith("02卷.cbz"), "Expected trailing suffix preserved in $jpShort")
        assertTrue(jpShort.length <= 20, "CJK+JP should be weighted 2x, got ${jpShort.length}: $jpShort")

        val asciiLong = "VeryLongMangaSeriesName_Volume_01_Deluxe_Edition.cbz"
        val asciiShort = abbreviateNotificationFileName(asciiLong)
        assertEquals(26, asciiShort.length)
        assertTrue(asciiShort.contains("…"), "Expected middle ellipsis in $asciiShort")
        assertTrue(asciiShort.endsWith(".cbz"), "Expected .cbz preserved in $asciiShort")
    }

    @Test
    fun `currentVolumeIndexOneBased converts done counts to 1-based human indices`() {
        assertEquals(0, currentVolumeIndexOneBased(0, 0))
        assertEquals(1, currentVolumeIndexOneBased(0, 3))
        assertEquals(2, currentVolumeIndexOneBased(1, 3))
        assertEquals(3, currentVolumeIndexOneBased(2, 3))
        assertEquals(3, currentVolumeIndexOneBased(3, 3))
    }
}
