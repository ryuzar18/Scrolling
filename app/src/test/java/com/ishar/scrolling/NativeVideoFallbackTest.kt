package com.ishar.scrolling

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NativeVideoFallbackTest {
    private val first = "https://v16-webapp-prime.tiktok.com/video/tos/1/play.mp4"
    private val second = "https://v16-webapp-prime.tiktok.com/video/tos/2/play.mp4"
    private val third = "https://v16-webapp-prime.tiktok.com/video/tos/3/play.mp4"

    @Test
    fun candidatesAreDeduplicatedCappedAtThreeAndNonHttpsDropped() {
        val fallback = StreamFallback(
            listOf(first, first, second, third, "https://example.com/4.mp4", "blob:https://x/1", ""),
        )
        assertEquals(listOf(first, second, third), fallback.candidates)
        assertEquals(first, fallback.currentCandidate)
        assertFalse(fallback.isEmpty)
    }

    @Test
    fun advanceWalksCandidatesThenReportsExhaustion() {
        val fallback = StreamFallback(listOf(first, second))
        assertTrue(fallback.advance())
        assertEquals(second, fallback.currentCandidate)
        assertFalse(fallback.advance())
        assertEquals(second, fallback.currentCandidate)
    }

    @Test
    fun oneRetryRoundIsAllowedThenNoMore() {
        val fallback = StreamFallback(listOf(first, second))
        assertTrue(fallback.canRetryRound())
        assertTrue(fallback.retryRound())
        assertEquals(2, fallback.roundsUsed)
        assertEquals(first, fallback.currentCandidate)
        assertFalse(fallback.canRetryRound())
        assertFalse(fallback.retryRound())
    }

    @Test
    fun emptyCandidatesHaveNoCurrentCandidate() {
        val fallback = StreamFallback(listOf("blob:https://x/1"))
        assertTrue(fallback.isEmpty)
        assertNull(fallback.currentCandidate)
        assertFalse(fallback.advance())
    }

    @Test
    fun attemptTimeoutIsFifteenSeconds() {
        assertEquals(15_000L, StreamFallback.ATTEMPT_TIMEOUT_MILLIS)
        assertEquals(3, StreamFallback.MAX_CANDIDATES)
        assertEquals(2, StreamFallback.MAX_ROUNDS)
    }
}
