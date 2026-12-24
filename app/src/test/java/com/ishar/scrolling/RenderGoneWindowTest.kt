package com.ishar.scrolling

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

// Pengganti CrashWindowTest yang dihapus di 1.0.21: cap recreate
// renderer (3x dalam 60 detik) harus aktif walau tiap crash dibaca
// instance baru — seperti activity baru setelah recreate.
class RenderGoneWindowTest {
    @Test
    fun capEngagesAtThirdCrashInsideSixtySecondsAcrossFreshInstances() {
        // Crash 1 (t=0), crash 2 (t=20 detik), crash 3 (t=40 detik).
        var now = 0L
        var window = RenderGoneWindow(nowMillis = { now })
        assertFalse(window.shouldShowFailure())
        window.record()
        var saved = window.snapshot()

        now = 20_000L
        window = RenderGoneWindow(nowMillis = { now })
        window.restore(saved)
        assertFalse(window.shouldShowFailure())
        window.record()
        saved = window.snapshot()

        now = 40_000L
        window = RenderGoneWindow(nowMillis = { now })
        window.restore(saved)
        assertFalse(window.shouldShowFailure())
        window.record()
        saved = window.snapshot()

        // Crash ke-4 (t=50 detik), instance baru lagi: 3 crash dalam
        // 60 detik sudah tercatat — cap aktif, jangan recreate.
        now = 50_000L
        window = RenderGoneWindow(nowMillis = { now })
        window.restore(saved)
        assertEquals(3, window.count())
        assertTrue(window.shouldShowFailure())
    }

    @Test
    fun spreadOutCrashesDoNotEngageCap() {
        var now = 0L
        var window = RenderGoneWindow(nowMillis = { now })
        window.record() // t=0
        var saved = window.snapshot()

        now = 40_000L
        window = RenderGoneWindow(nowMillis = { now })
        window.restore(saved)
        assertFalse(window.shouldShowFailure())
        window.record()
        saved = window.snapshot()

        now = 80_000L
        window = RenderGoneWindow(nowMillis = { now })
        window.restore(saved)
        assertEquals(1, window.count())
        assertFalse(window.shouldShowFailure())
        window.record()
        assertEquals(2, window.count())
        assertFalse(window.shouldShowFailure())
    }

    @Test
    fun oldStampsAgeOutOfWindow() {
        var now = 0L
        val window = RenderGoneWindow(nowMillis = { now })
        window.record() // t=0
        now = 30_000L
        window.record()
        now = 59_000L
        window.record()
        assertTrue(window.shouldShowFailure())
        now = 60_001L
        assertEquals(2, window.count())
        assertFalse(window.shouldShowFailure())
        now = 120_000L
        assertEquals(0, window.count())
        assertFalse(window.shouldShowFailure())
    }
}
