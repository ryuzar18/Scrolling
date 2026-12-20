package com.ishar.scrolling

// Mesin feed sesi (1.0.17): model Kotlin murni, tanpa Android — yang
// memutuskan item mana boleh tayang. Halaman yang mengeksekusi gerakan
// (advance); model tidak pernah menyentuh WebView atau player.
// Identitas item dari bridge JS (DOM-dependent, rapuh): bila ID/author
// hilang, src URL jadi ID fallback — dedup tetap jalan, cap kreator mati.
enum class FeedLane {
    FOLLOWING,
    TRENDING,
    FRESH,
}

internal data class FeedItem(
    val id: String,
    val author: String,
    val src: String,
    val lane: FeedLane,
)

internal enum class FeedDecision {
    PLAY,
    SKIP_SEEN,
    SKIP_CREATOR_CAP,
}

internal class FeedSession(
    private val nowMillis: () -> Long = { System.currentTimeMillis() },
) {
    private val seen = LinkedHashMap<String, Long>()
    private var sessionStartMillis: Long = nowMillis()
    private var lastAuthor: String = ""
    private var consecutiveByAuthor: Int = 0
    private val upcoming = ArrayDeque<FeedItem>()

    // Nilai item yang baru tampil: PLAY = tayangkan + catat,
    // SKIP_* = jangan catat (item itu masih boleh tayang nanti).
    fun observe(item: FeedItem): FeedDecision {
        resetIfExpired()
        if (seen.containsKey(item.id)) return FeedDecision.SKIP_SEEN
        if (isOverCreatorCap(item)) return FeedDecision.SKIP_CREATOR_CAP
        record(item)
        return FeedDecision.PLAY
    }

    // Antrean kandidat dari bridge. next() mengambil yang pertama
    // yang boleh tayang (membuang yang sudah tayang / over-cap).
    fun offer(items: List<FeedItem>) {
        items.forEach { upcoming.addLast(it) }
    }

    fun next(): FeedItem? {
        resetIfExpired()
        while (upcoming.isNotEmpty()) {
            val candidate = upcoming.removeFirst()
            if (observe(candidate) == FeedDecision.PLAY) return candidate
        }
        return null
    }

    // Prefetch 1 ke depan: item pertama yang boleh tayang di antrean,
    // tanpa mengambil — yang dimuat duluan selagi item sekarang jalan.
    fun prefetch(): FeedItem? {
        resetIfExpired()
        return upcoming.firstOrNull { wouldPlay(it) }
    }

    private fun wouldPlay(item: FeedItem): Boolean =
        !seen.containsKey(item.id) && !isOverCreatorCap(item)

    private fun isOverCreatorCap(item: FeedItem): Boolean =
        item.author.isNotBlank() &&
            item.author == lastAuthor &&
            consecutiveByAuthor >= MAX_CONSECUTIVE_PER_CREATOR

    private fun record(item: FeedItem) {
        seen[item.id] = nowMillis()
        while (seen.size > MAX_SEEN) {
            val eldest = seen.keys.firstOrNull() ?: break
            seen.remove(eldest)
        }
        if (item.author.isNotBlank()) {
            consecutiveByAuthor =
                if (item.author == lastAuthor) consecutiveByAuthor + 1 else 1
            lastAuthor = item.author
        } else {
            // Tanpa author, cap kreator mati: jangan hitung.
            lastAuthor = ""
            consecutiveByAuthor = 0
        }
    }

    private fun resetIfExpired() {
        if (nowMillis() - sessionStartMillis > SESSION_TTL_MILLIS) {
            seen.clear()
            lastAuthor = ""
            consecutiveByAuthor = 0
            sessionStartMillis = nowMillis()
        }
    }

    private companion object {
        const val MAX_SEEN = 400
        const val MAX_CONSECUTIVE_PER_CREATOR = 3
        const val SESSION_TTL_MILLIS = 2L * 60L * 60L * 1000L
    }
}
