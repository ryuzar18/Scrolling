package com.ishar.scrolling

import org.junit.Assert.assertEquals
import org.junit.Test

class CrashWindowTest {
    @Test
    fun countsOnlyCrashesInsideSixtySeconds() {
        var now = 0L
        val window = CrashWindow(nowMillis = { now })
        window.record() // t=0
        now = 30_000L
        window.record()
        now = 59_000L
        window.record()
        assertEquals(3, window.count())
        now = 60_001L
        assertEquals(2, window.count())
        now = 120_000L
        assertEquals(0, window.count())
    }

    @Test
    fun clearResetsTheCount() {
        val window = CrashWindow(nowMillis = { 0L })
        repeat(3) { window.record() }
        assertEquals(3, window.count())
        window.clear()
        assertEquals(0, window.count())
    }

    @Test
    fun snapshotAndRestoreRoundTrip() {
        var now = 0L
        val window = CrashWindow(nowMillis = { now })
        window.record()
        now = 10_000L
        window.record()
        val saved = window.snapshot()
        val restored = CrashWindow(nowMillis = { now })
        restored.restore(saved)
        assertEquals(2, restored.count())
    }
}
