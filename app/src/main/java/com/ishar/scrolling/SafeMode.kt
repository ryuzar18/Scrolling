package com.ishar.scrolling

import android.content.Context

// Jendela crash (Kotlin murni, bisa unit-test): hitung crash dalam
// 60 detik terakhir. Dipakai safe mode untuk crash app (disimpan di
// SharedPreferences) — pola yang sama dengan cap recreate renderer
// di BrowserFrame (3x dalam 60 detik).
internal class CrashWindow(
    private val nowMillis: () -> Long = { System.currentTimeMillis() },
) {
    private val times = ArrayDeque<Long>()

    fun record() {
        val now = nowMillis()
        times.addLast(now)
        prune(now)
    }

    fun count(): Int {
        prune(nowMillis())
        return times.size
    }

    fun clear() {
        times.clear()
    }

    fun snapshot(): List<Long> = times.toList()

    fun restore(stamps: List<Long>) {
        times.clear()
        times.addAll(stamps)
    }

    private fun prune(now: Long) {
        while (times.isNotEmpty() && now - times.first() > WINDOW_MILLIS) {
            times.removeFirst()
        }
    }

    companion object {
        const val WINDOW_MILLIS = 60_000L
        const val MAX_CRASHES = 3
    }
}

// Safe mode (1.0.18, Fase 4 item 2): crash berulang (renderer 3x
// dalam 60 detik, atau app crash 3x dalam 60 detik) mematikan player
// native + otomasi JS. WebView polos tetap jalan; user bisa Retry
// (tetap mode aman) atau "Kembali ke mode normal". Tidak ada
// recreate loop: sekali masuk mode aman, renderer mati lagi pun
// tidak me-recreate.
internal class SafeModeStore(context: Context) {
    private val prefs = context.getSharedPreferences(
        "scrolling_safe_mode",
        Context.MODE_PRIVATE,
    )

    val isSafeMode: Boolean
        get() = prefs.getBoolean(KEY_SAFE_MODE, false)

    fun enterSafeMode() {
        prefs.edit().putBoolean(KEY_SAFE_MODE, true).apply()
    }

    // Keluar + bersihkan riwayat crash: kalau tidak, start berikut
    // langsung masuk safe mode lagi.
    fun exitSafeMode() {
        prefs.edit()
            .putBoolean(KEY_SAFE_MODE, false)
            .remove(KEY_CRASHES)
            .apply()
    }

    // Dicatat saat app crash (uncaught handler): commit() sinkron —
    // apply() belum tentu sempat tersimpan sebelum proses mati.
    fun recordAppCrash(nowMillis: Long) {
        val window = loadCrashWindow(nowMillis)
        window.record()
        saveCrashWindow(window)
    }

    fun recentAppCrashCount(nowMillis: Long = System.currentTimeMillis()): Int =
        loadCrashWindow(nowMillis).count()

    private fun loadCrashWindow(nowMillis: Long): CrashWindow {
        val window = CrashWindow(nowMillis = { nowMillis })
        window.restore(crashStamps())
        return window
    }

    private fun saveCrashWindow(window: CrashWindow) {
        prefs.edit().putString(KEY_CRASHES, window.snapshot().joinToString(",")).commit()
    }

    private fun crashStamps(): List<Long> =
        prefs.getString(KEY_CRASHES, "").orEmpty().split(",")
            .mapNotNull { it.toLongOrNull() }

    private companion object {
        const val KEY_SAFE_MODE = "safe_mode"
        const val KEY_CRASHES = "app_crashes"
    }
}
