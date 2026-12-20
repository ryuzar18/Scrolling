package com.ishar.scrolling

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateTest {
    @Test
    fun newerVersionDetectedPerSegment() {
        assertTrue(AppVersion.isNewer("1.0.18", "1.0.17"))
        assertTrue(AppVersion.isNewer("v1.0.18", "1.0.17"))
        assertTrue(AppVersion.isNewer("1.1.0", "1.0.18"))
        assertTrue(AppVersion.isNewer("2.0.0", "1.9.9"))
        assertFalse(AppVersion.isNewer("1.0.17", "1.0.17"))
        assertFalse(AppVersion.isNewer("1.0.16", "1.0.17"))
        assertFalse(AppVersion.isNewer("1.0.18", "1.0.18"))
    }

    @Test
    fun phoneAndTvApkSelectedByFlavor() {
        val info = ReleaseInfo(
            tag = "v1.0.18",
            assets = listOf(
                ReleaseAsset("Scrolling_v1_0_18.apk", "https://example.com/phone.apk"),
                ReleaseAsset("ScrollingTv_v1_0_18.apk", "https://example.com/tv.apk"),
                ReleaseAsset("Scrolling_v1_0_18.apk.sha256", "https://example.com/phone.sha256"),
            ),
        )
        assertEquals("Scrolling_v1_0_18.apk", AppUpdateChecker.selectApk(info, tvFlavor = false)?.name)
        assertEquals("ScrollingTv_v1_0_18.apk", AppUpdateChecker.selectApk(info, tvFlavor = true)?.name)
        assertEquals(
            "https://example.com/phone.sha256",
            AppUpdateChecker.selectChecksumAsset(info, "Scrolling_v1_0_18.apk")?.downloadUrl,
        )
        assertNull(AppUpdateChecker.selectChecksumAsset(info, "ScrollingTv_v1_0_18.apk"))
    }

    @Test
    fun checksumFileParsesSha256sumFormatAndBareHex() {
        val hex = "a".repeat(64)
        assertEquals(hex, AppUpdateChecker.parseChecksumFile("$hex  Scrolling_v1_0_18.apk\n"))
        assertEquals(hex, AppUpdateChecker.parseChecksumFile(hex))
        assertNull(AppUpdateChecker.parseChecksumFile("not-a-hash"))
        assertNull(AppUpdateChecker.parseChecksumFile(""))
        assertNull(AppUpdateChecker.parseChecksumFile("z".repeat(64)))
    }
}
