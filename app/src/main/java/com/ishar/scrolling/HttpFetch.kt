package com.ishar.scrolling

import java.net.HttpURLConnection
import java.net.URL

// GET kecil (config JSON, hash, JSON rilis). HTTPS saja, timeout
// pendek, tanpa redirect buta: redirect hanya diikuti bila target
// tetap https (maks 5) — sesuai usesCleartextTraffic=false.
internal object HttpFetch {
    fun getBytes(url: String, timeoutMillis: Int = 10_000): ByteArray? {
        var currentUrl = url
        var redirects = 0
        while (true) {
            when (val result = getOnce(currentUrl, timeoutMillis)) {
                is FetchResult.Bytes -> return result.bytes
                is FetchResult.Failed -> return null
                is FetchResult.Redirect -> {
                    if (++redirects > MAX_REDIRECTS) return null
                    currentUrl = result.location
                }
            }
        }
    }

    fun getText(url: String, timeoutMillis: Int = 10_000): String? =
        getBytes(url, timeoutMillis)?.let { String(it, Charsets.UTF_8) }

    private sealed interface FetchResult {
        data class Bytes(val bytes: ByteArray) : FetchResult
        data class Redirect(val location: String) : FetchResult
        data object Failed : FetchResult
    }

    private fun getOnce(url: String, timeoutMillis: Int): FetchResult {
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = timeoutMillis
                readTimeout = timeoutMillis
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "Scrolling-App")
                instanceFollowRedirects = false
            }
            when (connection.responseCode) {
                HttpURLConnection.HTTP_OK ->
                    FetchResult.Bytes(connection.inputStream.use { it.readBytes() })

                HttpURLConnection.HTTP_MOVED_PERM,
                HttpURLConnection.HTTP_MOVED_TEMP,
                HttpURLConnection.HTTP_SEE_OTHER,
                307, 308,
                -> {
                    val location = connection.getHeaderField("Location").orEmpty()
                    if (location.startsWith("https://")) FetchResult.Redirect(location)
                    else FetchResult.Failed
                }

                else -> FetchResult.Failed
            }
        } catch (error: Exception) {
            FetchResult.Failed
        } finally {
            connection?.disconnect()
        }
    }

    private const val MAX_REDIRECTS = 5
}
