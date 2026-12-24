package com.ishar.scrolling

import android.content.Context
import java.security.MessageDigest
import org.json.JSONObject

// SHA-256 untuk verifikasi config selektor + APK update. Satu tempat,
// supaya tidak ada dua implementasi hex yang bisa berbeda.
internal object Sha256 {
    fun hex(bytes: ByteArray): String =
        hexDigest(MessageDigest.getInstance("SHA-256").digest(bytes))

    fun hexDigest(digest: ByteArray): String =
        digest.joinToString("") { "%02x".format(it.toInt() and 0xFF) }

    fun verify(bytes: ByteArray, expectedHex: String?): Boolean {
        if (expectedHex.isNullOrBlank()) return false
        val expected = expectedHex.trim().lowercase()
        if (expected.length != 64 ||
            !expected.all { it in '0'..'9' || it in 'a'..'f' }
        ) {
            return false
        }
        val actual = hex(bytes)
        // Perbandingan tanpa short-circuit: hash bukan rahasia, tapi
        // tidak ada alasan memberi sinyal timing.
        var diff = 0
        for (i in actual.indices) diff = diff or (actual[i].code xor expected[i].code)
        return diff == 0
    }
}

// Remote selector config (1.0.18, Fase 4 item 1): selektor JS TikTok
// yang rapuh terhadap perubahan DOM tinggal di file JSON berversi di
// repo sendiri, bukan hardcode di kode. Bila TikTok mengubah DOM,
// cukup update config di repo — tanpa rilis APK baru.
// Sumber: https://raw.githubusercontent.com/ryuzar18/Scrolling/main/config/selectors-v1.json
// (+ .sha256 di sebelahnya). Unduh saat start, cache lokal, fallback
// ke bawaan (hardcode di JS) bila offline/gagal. Config versi lebih
// lama dari yang sudah dipakai, atau hash tidak cocok, ditolak.
internal data class SelectorConfig(
    val version: Int,
    val values: Map<String, String>,
) {
    // Nilai yang dipakai JS bila config tidak ada / kunci hilang —
    // sama persis dengan hardcode lama di TikTokPageAutomation.
    fun selector(key: String): String = values[key] ?: DEFAULTS[key] ?: ""

    // Serialisasi untuk injeksi JS (window.__scrollingSelectors = ...).
    // Escaper kecil, bukan org.json: supaya fungsi ini bisa unit-test
    // (org.json di android.jar adalah stub di unit test JVM).
    fun toJson(): String {
        val entries = (DEFAULTS.keys + values.keys).distinct()
            .sorted()
            .joinToString(",") { key ->
                "\"${escapeJson(key)}\":\"${escapeJson(selector(key))}\""
            }
        return "{\"version\":$version,\"selectors\":{$entries}}"
    }

    companion object {
        const val CURRENT_VERSION = 1
        const val CONFIG_URL =
            "https://raw.githubusercontent.com/ryuzar18/Scrolling/main/config/selectors-v1.json"
        const val CONFIG_HASH_URL =
            "https://raw.githubusercontent.com/ryuzar18/Scrolling/main/config/selectors-v1.sha256"

        // Default = hardcode lama. Kunci baru ditambah di sini + di
        // config/selectors-v1.json + di JS (sel('kunci', default)).
        val DEFAULTS: Map<String, String> = mapOf(
            "adWords" to "sponsored|sponsor|bersponsor|disponsori|promoted|dipromosikan|iklan|advertisement|ads|ad",
            "videoDesc" to "[data-e2e=\"browse-video-desc\"], [data-e2e=\"video-desc\"]",
            "feedMainId" to "main-content-homepage_hot",
            "sideNavClass" to "--DivSideNav",
            "sideNavPlaceholderClass" to "--DivSideNavPlaceholderContainer",
            "sideNavContainerClass" to "--DivSideNavContainer",
            "baseBodyClass" to "--BaseBodyContainer",
            "railAnchors" to "[data-e2e=\"like-icon\"], [data-e2e=\"browse-like-icon\"], " +
                "[data-e2e=\"comment-icon\"], [data-e2e=\"browse-comment-icon\"]",
            "itemDescOrUsername" to "[data-e2e*=\"desc\"], [data-e2e*=\"username\"]",
            "username" to "[data-e2e*=\"username\"]",
            "videoLink" to "a[href*=\"/video/\"]",
            "videoIdPattern" to "/video/(\\d+)",
            "likeIcons" to "[data-e2e=\"like-icon\"],[data-e2e=\"browse-like-icon\"]",
            "commentIcons" to "[data-e2e=\"comment-icon\"],[data-e2e=\"browse-comment-icon\"]",
        )

        // Terima remote hanya bila tidak lebih lama dari yang sudah
        // dipakai (bawaan atau cache): jangan pernah downgrade.
        fun shouldAccept(remoteVersion: Int, currentVersion: Int): Boolean =
            remoteVersion >= currentVersion

        // Aturan validasi murni (bisa unit-test): versi >= 1 dan
        // minimal satu selektor tak-kosong, kalau tidak fail closed.
        fun fromMap(version: Int, rawValues: Map<String, String>): SelectorConfig? {
            if (version < 1) return null
            val values = rawValues.filterValues { it.isNotEmpty() }
            if (values.isEmpty()) return null
            return SelectorConfig(version, values)
        }

        // Tipis di atas org.json (dipakai perangkat; sama seperti
        // bridge JSON di BrowserFrame): ekstraksi saja, aturan di
        // fromMap() yang sudah diuji.
        fun parse(jsonText: String): SelectorConfig? {
            return runCatching {
                val root = JSONObject(jsonText)
                val version = root.optInt("version", -1)
                val obj = root.optJSONObject("selectors") ?: return@runCatching null
                val values = mutableMapOf<String, String>()
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    values[key] = obj.optString(key, "")
                }
                fromMap(version, values)
            }.getOrNull()
        }

        fun escapeJson(value: String): String {
            val out = StringBuilder()
            for (ch in value) {
                when (ch) {
                    '"' -> out.append("\\\"")
                    '\\' -> out.append("\\\\")
                    '\n' -> out.append("\\n")
                    '\r' -> out.append("\\r")
                    '\t' -> out.append("\\t")
                    else -> if (ch.code < 0x20) out.append("\\u%04x".format(ch.code)) else out.append(ch)
                }
            }
            return out.toString()
        }
    }
}

// Cache + unduh config. Dipakai BrowserFrame di thread background.
internal class SelectorConfigStore(private val context: Context) {
    fun loadCached(): SelectorConfig? {
        val file = cacheFile()
        if (!file.exists()) return null
        return runCatching { SelectorConfig.parse(file.readText()) }.getOrNull()
    }

    // Unduh + verifikasi hash + tolak versi lama. Kembalikan config
    // yang berlaku (remote bila lolos, cache bila remote gagal).
    // null = tidak ada config sama sekali (pakai bawaan di JS).
    fun refresh(): SelectorConfig? {
        val cached = loadCached()
        val currentVersion = maxOf(SelectorConfig.CURRENT_VERSION, cached?.version ?: 0)
        val remote = fetchRemote()
        if (remote != null && SelectorConfig.shouldAccept(remote.version, currentVersion)) {
            save(remote)
            return remote
        }
        return cached
    }

    private fun fetchRemote(): SelectorConfig? {
        return runCatching {
            val jsonBytes = HttpFetch.getBytes(SelectorConfig.CONFIG_URL) ?: return@runCatching null
            val hashText = HttpFetch.getText(SelectorConfig.CONFIG_HASH_URL) ?: return@runCatching null
            val expected = hashText.trim().split(Regex("\\s+")).firstOrNull()
            if (!Sha256.verify(jsonBytes, expected)) return@runCatching null
            SelectorConfig.parse(String(jsonBytes, Charsets.UTF_8))
        }.getOrNull()
    }

    private fun save(config: SelectorConfig) {
        runCatching { cacheFile().writeText(config.toJson()) }
    }

    private fun cacheFile() = java.io.File(context.filesDir, CACHE_FILE)

    private companion object {
        const val CACHE_FILE = "selector-config.json"
    }
}
