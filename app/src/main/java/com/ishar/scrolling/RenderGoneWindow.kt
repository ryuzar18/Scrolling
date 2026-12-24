package com.ishar.scrolling

import android.content.Context

// Jendela renderer-gone (Kotlin murni, bisa unit-test): hitung
// renderer crash dalam 60 detik terakhir. Dipakai cap recreate di
// BrowserFrame (3x dalam 60 detik, selebihnya layar gagal-muat).
// Pola yang sama dengan CrashWindow lama (1.0.18, dihapus bersama
// safe mode di 1.0.21): jendela murni + simpan di SharedPreferences.
internal class RenderGoneWindow(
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

    // Keputusan cap: true berarti JANGAN recreate lagi — tampilkan
    // layar gagal-muat dengan tombol Coba lagi.
    fun shouldShowFailure(): Boolean = count() >= MAX_RECREATES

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
        const val MAX_RECREATES = 3
    }
}

// Simpan riwayat renderer-gone di SharedPreferences, supaya cap
// tetap berlaku setelah activity di-recreate MAUPUN setelah proses
// mati (OOM bisa membunuh proses juga). commit() sinkron —
// apply() belum tentu sempat tersimpan sebelum proses mati.
internal class RenderGoneStore(context: Context) {
    private val prefs = context.getSharedPreferences(
        "scrolling_render_gone",
        Context.MODE_PRIVATE,
    )

    fun loadWindow(nowMillis: Long): RenderGoneWindow {
        val window = RenderGoneWindow(nowMillis = { nowMillis })
        window.restore(crashStamps())
        return window
    }

    fun saveWindow(window: RenderGoneWindow) {
        prefs.edit().putString(KEY_CRASHES, window.snapshot().joinToString(",")).commit()
    }

    private fun crashStamps(): List<Long> =
        prefs.getString(KEY_CRASHES, "").orEmpty().split(",")
            .mapNotNull { it.toLongOrNull() }

    private companion object {
        const val KEY_CRASHES = "render_gone_crashes"
    }
}
