package com.ishar.scrolling

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FeedSessionTest {
    private fun item(id: String, author: String = "author-$id") =
        FeedItem(
            id = id,
            author = author,
            src = "https://example.com/$id.mp4",
            lane = FeedLane.TRENDING,
        )

    @Test
    fun firstPlayOfAnItemIsAcceptedAndRepeatIsSeen() {
        val session = FeedSession(nowMillis = { 0L })
        assertEquals(FeedDecision.PLAY, session.observe(item("1")))
        assertEquals(FeedDecision.SKIP_SEEN, session.observe(item("1")))
    }

    @Test
    fun creatorCapIsThreeInARowThenSkipsUntilAnotherCreatorPlays() {
        val session = FeedSession(nowMillis = { 0L })
        repeat(3) { i ->
            assertEquals(FeedDecision.PLAY, session.observe(item("a$i", author = "same")))
        }
        assertEquals(
            FeedDecision.SKIP_CREATOR_CAP,
            session.observe(item("a3", author = "same")),
        )
        assertEquals(FeedDecision.PLAY, session.observe(item("b0", author = "other")))
        assertEquals(FeedDecision.PLAY, session.observe(item("a4", author = "same")))
    }

    @Test
    fun itemsWithoutAuthorAreNeverCreatorCapped() {
        val session = FeedSession(nowMillis = { 0L })
        repeat(5) { i ->
            assertEquals(FeedDecision.PLAY, session.observe(item("x$i", author = "")))
        }
    }

    @Test
    fun sessionResetsAfterTwoHoursSoSeenItemsPlayAgain() {
        var now = 0L
        val session = FeedSession(nowMillis = { now })
        assertEquals(FeedDecision.PLAY, session.observe(item("1")))
        assertEquals(FeedDecision.SKIP_SEEN, session.observe(item("1")))
        now = 2L * 60L * 60L * 1000L + 1L
        assertEquals(FeedDecision.PLAY, session.observe(item("1")))
    }

    @Test
    fun seenCapEjectsTheOldestItem() {
        val session = FeedSession(nowMillis = { 0L })
        repeat(401) { i -> session.observe(item("id$i")) }
        // id0 terdesak keluar (cap 400): boleh tayang lagi.
        assertEquals(FeedDecision.PLAY, session.observe(item("id0")))
        // Masuknya id0 mendesak id1 keluar — yang tertua sesudahnya
        // (id2) dan yang terbaru (id400) masih diingat.
        assertEquals(FeedDecision.SKIP_SEEN, session.observe(item("id2")))
        assertEquals(FeedDecision.SKIP_SEEN, session.observe(item("id400")))
    }

    @Test
    fun nextTakesTheFirstPlayableAndPrefetchPeeksOneFurtherAhead() {
        val session = FeedSession(nowMillis = { 0L })
        session.offer(listOf(item("1"), item("2"), item("3")))
        assertEquals("1", session.next()?.id)
        assertEquals("2", session.prefetch()?.id)
        assertEquals("2", session.next()?.id)
        assertEquals("3", session.prefetch()?.id)
        assertEquals("3", session.next()?.id)
        assertNull(session.prefetch())
        assertNull(session.next())
    }

    @Test
    fun nextSkipsSeenAndOverCapCandidates() {
        val session = FeedSession(nowMillis = { 0L })
        session.observe(item("seen"))
        session.offer(listOf(item("seen"), item("fresh")))
        assertEquals("fresh", session.next()?.id)
    }
}
