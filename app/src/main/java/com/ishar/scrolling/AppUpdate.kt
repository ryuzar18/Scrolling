package com.ishar.scrolling

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import org.json.JSONObject

// Update dalam aplikasi via GitHub Releases (1.0.18, Fase 4 item 3):
// cek rilis terbaru repo sendiri, unduh APK, verifikasi SHA-256
// terhadap checksum yang dipublikasikan di rilis, lalu minta instal.
// Tidak auto-install: instal hanya lewat tombol + prompt sistem.
// Tidak ada sumber lain selain repo GitHub sendiri.
internal data class ReleaseAsset(val name: String, val downloadUrl: String)

internal data class ReleaseInfo(val tag: String, val assets: List<ReleaseAsset>) {
    val version: String get() = tag.trimStart('v', 'V')
}

internal object AppVersion {
    // Bandingkan per segmen angka ("1.0.18" > "1.0.17"). Segmen
    // non-angka dihitung 0 — cukup untuk tag rilis vMAJOR.MINOR.PATCH.
    fun isNewer(latest: String, current: String): Boolean {
        val a = segments(latest)
        val b = segments(current)
        val n = maxOf(a.size, b.size)
        for (i in 0 until n) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    fun segments(version: String): List<Int> =
        version.trim().trimStart('v', 'V').split(".", "-", "_")
            .map { it.filter { ch -> ch.isDigit() }.toIntOrNull() ?: 0 }
}

internal object AppUpdateChecker {
    const val RELEASES_LATEST_URL =
        "https://api.github.com/repos/ryuzar18/Scrolling/releases/latest"
    const val APK_NAME_PHONE_PREFIX = "Scrolling_v"
    const val APK_NAME_TV_PREFIX = "ScrollingTv_v"

    // Tipis di atas org.json (dipakai perangkat; sama seperti bridge
    // JSON di BrowserFrame): ekstraksi saja, pemilihan asset di bawah
    // adalah fungsi murni yang sudah diuji.
    fun parseRelease(jsonText: String): ReleaseInfo? {
        return runCatching {
            val root = JSONObject(jsonText)
            val tag = root.optString("tag_name", "")
            if (tag.isBlank()) return@runCatching null
            val array = root.optJSONArray("assets") ?: return@runCatching null
            val assets = mutableListOf<ReleaseAsset>()
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val name = item.optString("name", "")
                val url = item.optString("browser_download_url", "")
                if (name.isNotBlank() && url.startsWith("https://")) {
                    assets.add(ReleaseAsset(name, url))
                }
            }
            ReleaseInfo(tag, assets)
        }.getOrNull()
    }

    // APK sesuai flavor: phone Scrolling_vX_Y_Z.apk, TV ScrollingTv_vX_Y_Z.apk.
    fun selectApk(info: ReleaseInfo, tvFlavor: Boolean): ReleaseAsset? {
        val prefix = if (tvFlavor) APK_NAME_TV_PREFIX else APK_NAME_PHONE_PREFIX
        return info.assets.firstOrNull { it.name.startsWith(prefix) && it.name.endsWith(".apk") }
    }

    fun selectChecksumAsset(info: ReleaseInfo, apkName: String): ReleaseAsset? =
        info.assets.firstOrNull { it.name == "$apkName.sha256" }

    // Format sha256sum: "<hex>  <nama file>" atau hex polos.
    fun parseChecksumFile(text: String): String? {
        val token = text.trim().split(Regex("\\s+")).firstOrNull().orEmpty()
        if (token.length != 64) return null
        if (!token.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) return null
        return token.lowercase()
    }

    fun fetchLatest(): ReleaseInfo? {
        val bytes = HttpFetch.getBytes(RELEASES_LATEST_URL) ?: return null
        return parseRelease(String(bytes, Charsets.UTF_8))
    }

    // Unduh sambil hitung SHA-256; false = gagal / hash tidak cocok
    // (file dihapus). APK tidak pernah masuk memori utuh. Redirect
    // hanya diikuti bila target tetap https (asset rilis GitHub
    // redirect ke objects.githubusercontent.com).
    fun downloadAndVerify(apkUrl: String, expectedShaHex: String, destFile: File): Boolean {
        var url = apkUrl
        var redirects = 0
        while (true) {
            when (val result = tryDownloadOnce(url, expectedShaHex, destFile)) {
                is DownloadResult.Done -> return result.ok
                is DownloadResult.Redirect -> {
                    if (++redirects > MAX_REDIRECTS) {
                        destFile.delete()
                        return false
                    }
                    url = result.location
                }
            }
        }
    }

    private sealed interface DownloadResult {
        data class Done(val ok: Boolean) : DownloadResult
        data class Redirect(val location: String) : DownloadResult
    }

    private fun tryDownloadOnce(
        url: String,
        expectedShaHex: String,
        destFile: File,
    ): DownloadResult {
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 15_000
                readTimeout = 30_000
                setRequestProperty("User-Agent", "Scrolling-App")
                instanceFollowRedirects = false
            }
            when (connection.responseCode) {
                HttpURLConnection.HTTP_OK -> {
                    destFile.parentFile?.mkdirs()
                    val digest = MessageDigest.getInstance("SHA-256")
                    connection.inputStream.use { input ->
                        FileOutputStream(destFile).use { output ->
                            val buffer = ByteArray(8192)
                            var read = input.read(buffer)
                            while (read >= 0) {
                                if (read > 0) {
                                    digest.update(buffer, 0, read)
                                    output.write(buffer, 0, read)
                                }
                                read = input.read(buffer)
                            }
                        }
                    }
                    val ok = Sha256.hexDigest(digest.digest()) == expectedShaHex.trim().lowercase()
                    if (!ok) destFile.delete()
                    DownloadResult.Done(ok)
                }

                HttpURLConnection.HTTP_MOVED_PERM,
                HttpURLConnection.HTTP_MOVED_TEMP,
                HttpURLConnection.HTTP_SEE_OTHER,
                307, 308,
                -> {
                    val location = connection.getHeaderField("Location").orEmpty()
                    if (location.startsWith("https://")) DownloadResult.Redirect(location)
                    else DownloadResult.Done(false)
                }

                else -> DownloadResult.Done(false)
            }
        } catch (error: Exception) {
            destFile.delete()
            DownloadResult.Done(false)
        } finally {
            connection?.disconnect()
        }
    }

    // Intent instal lewat FileProvider (cache-path updates/). Sistem
    // tetap minta konfirmasi instal + izin "unknown apps" bila belum ada.
    fun installIntent(context: Context, apkFile: File): Intent? {
        return runCatching {
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile,
            )
            Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }.getOrNull()
    }

    private const val MAX_REDIRECTS = 5
}
