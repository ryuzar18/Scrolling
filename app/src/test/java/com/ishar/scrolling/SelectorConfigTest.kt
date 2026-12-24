package com.ishar.scrolling

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SelectorConfigTest {
    @Test
    fun missingKeyFallsBackToHardcodedDefault() {
        val config = SelectorConfig(version = 1, values = emptyMap())
        assertEquals(
            "[data-e2e=\"browse-video-desc\"], [data-e2e=\"video-desc\"]",
            config.selector("videoDesc"),
        )
        assertEquals("", config.selector("unknown-key"))
    }

    @Test
    fun remoteValueOverridesDefault() {
        val config = SelectorConfig(version = 1, values = mapOf("videoDesc" to "[data-e2e=\"x\"]"))
        assertEquals("[data-e2e=\"x\"]", config.selector("videoDesc"))
    }

    @Test
    fun olderRemoteVersionIsRejected() {
        assertFalse(SelectorConfig.shouldAccept(remoteVersion = 0, currentVersion = 1))
        assertFalse(SelectorConfig.shouldAccept(remoteVersion = 1, currentVersion = 2))
        assertTrue(SelectorConfig.shouldAccept(remoteVersion = 2, currentVersion = 1))
        assertTrue(SelectorConfig.shouldAccept(remoteVersion = 1, currentVersion = 1))
    }

    @Test
    fun fromMapRejectsBadVersionAndEmptySelectors() {
        assertNull(SelectorConfig.fromMap(0, mapOf("videoDesc" to "x")))
        assertNull(SelectorConfig.fromMap(1, emptyMap()))
        assertNull(SelectorConfig.fromMap(1, mapOf("videoDesc" to "")))
        val ok = SelectorConfig.fromMap(1, mapOf("videoDesc" to "x", "empty" to ""))
        assertEquals(1, ok?.version)
        assertEquals("x", ok?.selector("videoDesc"))
    }

    @Test
    fun toJsonEscapesBackslashAndQuotesForJsInjection() {
        val config = SelectorConfig(version = 1, values = mapOf("videoIdPattern" to "/video/(\\d+)"))
        val json = config.toJson()
        assertTrue(json.contains("\"version\":1"))
        assertTrue(json.contains("\"videoIdPattern\":\"/video/(\\\\d+)\""))
        // Semua default ikut terserialisasi, supaya cache berisi
        // snapshot lengkap yang bisa langsung dipakai.
        assertTrue(json.contains("\"feedMainId\":\"main-content-homepage_hot\""))
    }

    @Test
    fun sha256VerifyAcceptsOnlyExactHex() {
        val bytes = "abc".toByteArray(Charsets.UTF_8)
        val hex = Sha256.hex(bytes)
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", hex)
        assertTrue(Sha256.verify(bytes, hex))
        assertTrue(Sha256.verify(bytes, hex.uppercase()))
        assertFalse(Sha256.verify(bytes, "00$hex"))
        assertFalse(Sha256.verify(bytes, null))
        assertFalse(Sha256.verify(bytes, "xyz"))
    }
}
