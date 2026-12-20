package com.ishar.scrolling

import android.app.Activity
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.ui.PlayerView
import org.json.JSONObject

internal data class BrowserLoadFailure(val host: String, val errorCode: Int)

// Native playback failed after every candidate and the retry round:
// the page player keeps playing from this position instead.
internal data class NativeVideoError(val positionMs: Long)

internal class BrowserFrame(
    private val hostActivity: Activity,
    initialDestination: BrowserDestination,
) : FrameLayout(hostActivity) {
    private val site = initialDestination.site
    private var pointerX = 0f
    private var pointerY = 0f
    val webView = WebView(hostActivity)
    private val deviceDefaultUserAgent = webView.settings.userAgentString
    private val pointerOverlay = VirtualPointerOverlay(hostActivity)
    var currentDestination: BrowserDestination = initialDestination
        private set
    var isShowingFullscreenVideo: Boolean = false
        private set
    var loadFailure by mutableStateOf<BrowserLoadFailure?>(null)
        private set
    var externalLinkBlocked by mutableStateOf(false)
        private set
    var googlePlayNoticeVisible by mutableStateOf(false)
        private set
    var remoteControlsVisible by mutableStateOf(false)
        private set
    var virtualPointerEnabled by mutableStateOf(false)
        private set
    var audioNormalizerEnabled by mutableStateOf(true)
        private set
    // Native video (1.0.16): one ExoPlayer, reused across items.
    var nativeModeEnabled by mutableStateOf(true)
        private set
    // Grid (1.0.17): default. Halaman explore TikTok memang grid;
    // auto-scroll vertikal (For You) jadi opsi lewat panel remote.
    var gridModeEnabled by mutableStateOf(initialDestination == BrowserDestination.TIKTOK_EXPLORE)
        private set
    // Mesin sesi (1.0.17): yang memutuskan item boleh tayang.
    private val feedSession = FeedSession()
    // True hanya saat advance otomatis (onEnded / D-pad Bawah native):
    // laporan bridge berikutnya dikonsultasikan ke sesi; navigasi
    // manual tidak pernah dipaksa maju.
    private var feedAdvancePending: Boolean = false
    var isNativeVideoActive by mutableStateOf(false)
        private set
    var nativeVideoError by mutableStateOf<NativeVideoError?>(null)
        private set
    var nativeRetryAvailable by mutableStateOf(false)
        private set
    private val nativePlayerView = PlayerView(hostActivity)
    // Player native (1.0.17): container tetap + scrim gelap di belakang
    // PlayerView. Blur asli mahal di GPU TV — scrim ini pengganti jujur;
    // karena PlayerView opaque fullscreen, scrim hanya tampak bila
    // player mengecil (mis. letterbox di luar PlayerView).
    private val nativePlayerContainer = FrameLayout(hostActivity).apply {
        setBackgroundColor(AndroidColor.BLACK)
        visibility = View.GONE
        addView(
            View(hostActivity).apply {
                setBackgroundColor(AndroidColor.BLACK)
                alpha = 0.6f
            },
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT),
        )
        addView(
            nativePlayerView,
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT),
        )
    }
    private var nativePlayer: NativeVideoPlayer? = null
    private val nativeSessionStore = NativeVideoSessionStore(hostActivity)
    private var pendingSessionRestore: NativeVideoSession? = null
    // Last bridge report: the item on screen and where it was.
    private var lastKnownSrc: String? = null
    private var lastKnownPositionMs: Long = 0L
    private val savedPositions = mutableMapOf<String, Long>()
    // Items native playback already failed for: never re-engage them,
    // the page player owns them (pageOnly).
    private val pageOnlySrcs = mutableSetOf<String>()
    // Sniffer (1.0.16): the most recent direct .mp4 URLs the page
    // itself fetched from TikTok CDNs. Only used when the bridge has
    // no playable URL (e.g. a blob: src); never trusted over the bridge.
    private val snifferMediaUrls = ArrayDeque<String>()
    private var customView: View? = null
    private var customViewCallback: WebChromeClient.CustomViewCallback? = null
    private var previousSystemUiVisibility: Int = 0
    private var destroyed: Boolean = false
    private var pausedByLifecycle: Boolean = false
    private var wasPlayingWhenPaused: Boolean = false
    private var firstPaintSeen: Boolean = false
    private var pendingNormalizerInstall: Boolean = false
    private val renderProcessGoneTimes = mutableListOf<Long>()
    private val externalNavigationSession = ExternalNavigationSession()
    private val googlePlayNoticeSession = GooglePlayNoticeSession()
    // Safe mode (1.0.18, Fase 4 item 2): renderer/app crash berulang
    // mematikan player native + otomasi JS. WebView polos tetap jalan.
    private val safeModeStore = SafeModeStore(hostActivity)
    var safeMode by mutableStateOf(safeModeStore.isSafeMode)
        private set
    // Remote selector config (1.0.18, Fase 4 item 1): cache lokal
    // dibaca saat start; refresh di background.
    private val selectorConfigStore = SelectorConfigStore(hostActivity)
    @Volatile
    private var selectorConfig: SelectorConfig? = selectorConfigStore.loadCached()

    init {
        setBackgroundColor(AndroidColor.BLACK)
        isFocusable = true
        isFocusableInTouchMode = true

        webView.apply {
            setBackgroundColor(AndroidColor.BLACK)
            isFocusable = true
            isFocusableInTouchMode = true
            contentDescription = "Situs ${site.title}"
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            settings.javaScriptCanOpenWindowsAutomatically = false
            settings.setSupportMultipleWindows(false)
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.setGeolocationEnabled(false)
            settings.cacheMode = WebViewSettings.LOAD_DEFAULT
            @Suppress("DEPRECATION")
            settings.saveFormData = false
            settings.userAgentString = BrowserUserAgentPolicy.forTv(deviceDefaultUserAgent)
        }

        CookieManager.getInstance().apply {
            setAcceptCookie(true)
            setAcceptThirdPartyCookies(webView, true)
        }

        // Native video bridge (1.0.16): the page reports the active
        // video's direct URL(s); the app never scrapes the page itself.
        webView.addJavascriptInterface(NativeVideoBridge(), "ScrollingNativeBridge")
        nativePlayerView.apply {
            setBackgroundColor(AndroidColor.BLACK)
            useController = false
        }
        // A previous process left a position behind (renderer crash or
        // process death): resume it once the page loads again.
        pendingSessionRestore = nativeSessionStore.load()
        // Safe mode: posisi disimpan — restore baru jalan saat kembali
        // ke mode normal (otomasi mati di mode aman).
        if (!safeMode) nativeSessionStore.clear()
        // Safe mode: player native mati sejak awal.
        if (safeMode) nativeModeEnabled = false

        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(
                view: WebView,
                request: WebResourceRequest,
            ): Boolean = handleNavigationRequest(request.url.toString(), request.isForMainFrame)

            @Suppress("DEPRECATION")
            override fun shouldOverrideUrlLoading(view: WebView, url: String): Boolean =
                handleNavigationRequest(url, isForMainFrame = true)

            // Refuse the requests the viewing experience never needs
            // (third-party trackers/ads, webfonts): every refused request is
            // one less download and parse on the TV's CPU and connection.
            override fun shouldInterceptRequest(
                view: WebView,
                request: WebResourceRequest,
            ): android.webkit.WebResourceResponse? {
                if (RequestBlockPolicy.isBlocked(request.url?.toString())) {
                    return android.webkit.WebResourceResponse("text/plain", "utf-8", null)
                }
                // Sniffer (1.0.16): remember direct .mp4 fetches from
                // TikTok's own CDNs, newest first, at most 8. The bridge
                // stays the source of truth; these are only a fallback
                // when the bridge reports no playable URL.
                recordSnifferMediaUrl(request.url?.toString())
                // Light pages (1.0.15): a GIF <img> becomes a 1x1 transparent
                // pixel. Video segments are told apart by the Accept header
                // (media fetches ask for */*, <img> fetches ask for image/*).
                if (LightPagesPolicy.shouldReplaceGif(
                        request.url?.toString(),
                        request.requestHeaders?.get("Accept"),
                    )
                ) {
                    return android.webkit.WebResourceResponse(
                        "image/gif",
                        null,
                        java.io.ByteArrayInputStream(LightPagesPolicy.placeholderGif()),
                    )
                }
                return null
            }

            override fun onPageCommitVisible(view: WebView, url: String?) {
                // Startup deferral (1.0.15): the first paint is the signal
                // that the page is actually visible; flush the deferred
                // normalizer install, if one is waiting.
                firstPaintSeen = true
                if (pendingNormalizerInstall) {
                    pendingNormalizerInstall = false
                    if (audioNormalizerEnabled) {
                        view.evaluateJavascript(TikTokPageAutomation.audioNormalizerScript(true), null)
                    }
                }
            }

            override fun onPageFinished(view: WebView, url: String?) {
                // Grid (1.0.17): halaman explore dibiarkan apa adanya —
                // otomasi feed (minimal prune dsb.) tidak dipasang di
                // sini, supaya tidak memangkas ubin grid. Otomasi
                // dipasang lagi saat video dibuka (halaman /video/).
                // Safe mode: halaman dimuat polos, tanpa otomasi.
                if (site == Site.TIKTOK && isTikTokUrl(url) && !NavigationPolicy.isExploreUrl(url) && !safeMode) {
                    evaluateAutomation(TikTokPageAutomation.KEEP_ACTIVE_VIDEO_UNMUTED)
                    // Only hook Web Audio when enabled: a video routed through it stays routed
                    // until the page reloads, so "off" must mean "never attached".
                    // Startup deferral (1.0.15): the normalizer is non-critical
                    // for the first paint, so it waits for onPageCommitVisible
                    // instead of loading with the page.
                    if (audioNormalizerEnabled) {
                        if (firstPaintSeen) {
                            view.evaluateJavascript(TikTokPageAutomation.audioNormalizerScript(true), null)
                        } else {
                            pendingNormalizerInstall = true
                        }
                    }
                    // The automation reports per-feature install health
                    // (the 1.0.7 review: silent JS death was invisible).
                    // Queued after the installs, so it reads their result.
                    view.evaluateJavascript(
                        "(window.__xvideotvHealth ? JSON.stringify(window.__xvideotvHealth) : 'missing');",
                    ) { result ->
                        android.util.Log.i("ScrollingHealth", result ?: "null")
                    }
                    // Crash recovery (1.0.16): the previous process left
                    // a position behind — seek the active video there.
                    // Best-effort only: after a reload the feed's first
                    // item may not be the same video.
                    val restore = pendingSessionRestore
                    if (restore != null && restore.positionMs > 1_000L) {
                        pendingSessionRestore = null
                        view.evaluateJavascript(
                            TikTokPageAutomation.seekAndPlayActiveVideoScript(restore.positionMs),
                            null,
                        )
                    } else {
                        pendingSessionRestore = null
                    }
                }
                if (loadFailure == null && !remoteControlsVisible) view.requestFocus()
            }

            override fun onPageStarted(view: WebView, url: String?, favicon: android.graphics.Bitmap?) {
                loadFailure = null
                externalLinkBlocked = false
                firstPaintSeen = false
                pendingNormalizerInstall = false
            }

            // A dead renderer must not take the whole app down (or leave a half-alive
            // WebView that keeps producing audio). Rebuild the activity and its WebView,
            // but cap the rebuilds: a renderer that keeps dying (e.g. the device is out
            // of memory) would otherwise restart the app forever. Past the cap, enter
            // safe mode (1.0.18): no more recreates — the next start is a plain WebView
            // with no native player and no JS automation, plus Retry + "back to normal".
            // The WebView lives in the :webview process (1.0.16), so a
            // renderer crash restarts only that process's activity —
            // the app itself stays alive. The last-known position is
            // persisted first, so the reload resumes where the user was.
            override fun onRenderProcessGone(
                view: WebView,
                detail: android.webkit.RenderProcessGoneDetail,
            ): Boolean {
                saveNativeSession()
                if (!destroyed) {
                    hostActivity.runOnUiThread {
                        if (destroyed) return@runOnUiThread
                        // Already in safe mode: a dead renderer changes
                        // nothing — no recreate, the overlay is already up.
                        if (safeMode) return@runOnUiThread
                        val now = SystemClock.uptimeMillis()
                        renderProcessGoneTimes.removeAll { now - it > RENDER_GONE_WINDOW_MILLIS }
                        if (renderProcessGoneTimes.size >= MAX_RENDER_GONE_RECREATES) {
                            enterSafeMode()
                        } else {
                            renderProcessGoneTimes.add(now)
                            hostActivity.recreate()
                        }
                    }
                }
                return true
            }

            override fun onReceivedError(
                view: WebView,
                request: WebResourceRequest,
                error: WebResourceError,
            ) {
                if (request.isForMainFrame) {
                    loadFailure = BrowserLoadFailure(
                        host = request.url.host ?: "unknown",
                        errorCode = error.errorCode,
                    )
                }
            }
        }
        webView.webChromeClient = object : WebChromeClient() {
            override fun onShowCustomView(view: View, callback: CustomViewCallback) {
                showFullscreenVideo(view, callback)
            }

            override fun onHideCustomView() {
                endFullscreenVideo(notifyWebView = false)
            }
        }

        addView(
            webView,
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT),
        )
        // Native player sits over the WebView, under the pointer overlay.
        addView(
            nativePlayerContainer,
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT),
        )
        pointerOverlay.visibility = View.GONE
        addView(
            pointerOverlay,
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT),
        )
        // First-load help (1.0.8, from the review): a document-start
        // script tags every video preload='none' the moment it is
        // inserted, before TikTok starts fetching its neighbours. The
        // main automation later promotes the active video to 'auto'.
        // Without the WebView feature, the onPageFinished policy stays
        // as the (later, weaker) fallback.
        // Safe mode: tidak ada guard document-start — WebView polos.
        if (!safeMode && androidx.webkit.WebViewFeature.isFeatureSupported(
                androidx.webkit.WebViewFeature.DOCUMENT_START_SCRIPT,
            )
        ) {
            try {
                androidx.webkit.WebViewCompat.addDocumentStartJavaScript(
                    webView,
                    TikTokPageAutomation.PRELOAD_GUARD,
                    setOf("*"),
                )
            } catch (error: Exception) {
                // Fall back to the onPageFinished preload policy.
            }
            // Light pages + GPU saver (1.0.15): best-effort only, the page
            // still works without it.
            try {
                androidx.webkit.WebViewCompat.addDocumentStartJavaScript(
                    webView,
                    TikTokPageAutomation.LIGHT_PAGES_GUARD,
                    setOf("*"),
                )
            } catch (error: Exception) {
                // No light-pages guard; the onPageFinished policy still runs.
            }
        }
        // Remote selector config (1.0.18): unduh di background saat
        // start; gagal/offline = cache, lalu bawaan di JS. Berlaku
        // untuk halaman yang dimuat sesudah unduhan selesai.
        Thread {
            val refreshed = selectorConfigStore.refresh()
            if (refreshed != null) selectorConfig = refreshed
        }.apply { isDaemon = true }.start()
        webView.loadUrl(initialDestination.url)
    }

    fun canGoBack(): Boolean = webView.canGoBack()

    // Memory budget (1.0.15): under pressure, drop the WebView's in-memory
    // cache and ask it to release free memory. The disk cache is kept, so
    // the next load does not re-download everything.
    fun trimMemory() {
        if (destroyed) return
        webView.clearCache(false)
        @Suppress("DEPRECATION")
        webView.freeMemory()
    }

    fun retry() {
        loadFailure = null
        // A manual retry starts a fresh navigation session: the external-link
        // warning and the Google Play notice may be shown again.
        resetExternalLinkSession()
        webView.reload()
    }

    // Safe mode (1.0.18): matikan player native, simpan flag, lalu
    // start ulang Activity SATU kali ke mode aman (WebView baru tanpa
    // guard document-start, tanpa otomasi, tanpa native). Bukan loop:
    // instance mode aman tidak pernah me-recreate (lihat
    // onRenderProcessGone).
    private fun enterSafeMode() {
        if (destroyed || safeMode) return
        saveNativeSession()
        if (isNativeVideoActive) exitNativeVideoSilent()
        nativePlayer?.release()
        nativePlayer = null
        safeModeStore.enterSafeMode()
        renderProcessGoneTimes.clear()
        hostActivity.recreate()
    }

    // Keluar dari mode aman: bersihkan flag + riwayat crash, lalu
    // start ulang Activity supaya WebView + native dibangun normal.
    fun exitSafeMode() {
        if (!safeMode) return
        safeModeStore.exitSafeMode()
        hostActivity.recreate()
    }

    // Config selektor disuntik SEBELUM otomasi utama, supaya JS
    // membaca sel() dari sana; tanpa config, default hardcode di JS.
    private fun selectorInjectionScript(): String? {
        val config = selectorConfig ?: return null
        return "window.__scrollingSelectors = ${config.toJson()};"
    }

    private fun evaluateAutomation(script: String) {
        val injection = selectorInjectionScript()
        if (injection != null) webView.evaluateJavascript(injection, null)
        webView.evaluateJavascript(script, null)
    }

    // ---- Native video (1.0.16) ----

    private var nativeCurrentSrc: String? = null
    private var lastFailedSrc: String? = null

    private val nativePlayerListener = object : NativeVideoPlayer.Listener {
        override fun onReady() = Unit

        override fun onEnded() {
            // The item finished: let the page advance to the next one.
            // The bridge reports the new item and native re-engages.
            // Laporan itu dikonsultasikan ke sesi (skip bila perlu).
            exitNativeVideoSilent()
            feedAdvancePending = true
            webView.evaluateJavascript(TikTokPageAutomation.ADVANCE_FEED, null)
        }

        override fun onFailed(positionMs: Long) {
            onNativeFailed(positionMs)
        }
    }

    private inner class NativeVideoBridge {
        @JavascriptInterface
        fun onActiveVideo(json: String) {
            // JavascriptInterface calls arrive off the UI thread.
            hostActivity.runOnUiThread { handleActiveVideoReport(json) }
        }
    }

    private fun handleActiveVideoReport(json: String) {
        if (destroyed) return
        val parsed = runCatching { JSONObject(json) }.getOrNull() ?: return
        val srcs = mutableListOf<String>()
        val array = parsed.optJSONArray("srcs") ?: return
        for (i in 0 until array.length()) {
            val src = array.optString(i).orEmpty()
            if (src.startsWith("https://")) srcs.add(src)
        }
        val timeMs = (parsed.optDouble("time", 0.0) * 1000).toLong().coerceAtLeast(0L)
        val firstSrc = srcs.firstOrNull()
        // Mesin sesi (1.0.17): identitas dari bridge; tanpa ID/author,
        // src URL jadi ID fallback (dedup jalan, cap kreator mati).
        // Lane dari halaman: video yang dibuka dari grid = FRESH.
        val feedItem = firstSrc?.let {
            FeedItem(
                id = parsed.optString("id").trim().takeIf { it.isNotEmpty() } ?: it,
                author = parsed.optString("author").trim(),
                src = it,
                lane = if (currentDestination == BrowserDestination.TIKTOK_EXPLORE) {
                    FeedLane.FRESH
                } else {
                    FeedLane.TRENDING
                },
            )
        }
        if (feedItem != null && feedAdvancePending) {
            feedAdvancePending = false
            feedSession.offer(listOf(feedItem))
            if (feedSession.next() == null) {
                // Model menolak (sudah tayang / kreator over-cap):
                // advance lagi, halaman yang bergerak.
                feedAdvancePending = true
                webView.evaluateJavascript(TikTokPageAutomation.ADVANCE_FEED, null)
                return
            }
        } else if (feedItem != null) {
            // Navigasi manual / laporan biasa: catat saja, tanpa memaksa.
            feedSession.observe(feedItem)
        }
        // Remember the position of the item that just left the screen.
        val previousSrc = lastKnownSrc
        if (previousSrc != null && previousSrc != firstSrc) {
            savedPositions[previousSrc] = lastKnownPositionMs
        }
        if (firstSrc != null) {
            lastKnownSrc = firstSrc
            lastKnownPositionMs = timeMs
            nativeSessionStore.save(firstSrc, timeMs)
        }
        if (!nativeModeEnabled || nativeVideoError != null || safeMode) return
        if (firstSrc == null) {
            // No playable URL from the page (blob: src): try the
            // sniffer's most recent direct .mp4, best-effort only.
            val sniffed = synchronized(snifferMediaUrls) { snifferMediaUrls.firstOrNull() }
            if (sniffed != null) engageNativeVideo(listOf(sniffed), timeMs)
            return
        }
        if (firstSrc in pageOnlySrcs) return
        if (isNativeVideoActive && nativeCurrentSrc == firstSrc) return
        val startAt = savedPositions[firstSrc] ?: timeMs
        engageNativeVideo(srcs, startAt)
    }

    private fun recordSnifferMediaUrl(url: String?) {
        if (url.isNullOrBlank() || !url.startsWith("https://")) return
        val uri = runCatching { android.net.Uri.parse(url) }.getOrNull() ?: return
        val host = uri.host?.lowercase() ?: return
        if (host != "tiktok.com" && !host.endsWith(".tiktok.com") &&
            host != "tiktokcdn.com" && !host.endsWith(".tiktokcdn.com") &&
            host != "tiktokv.com" && !host.endsWith(".tiktokv.com")
        ) return
        if (uri.path?.lowercase()?.endsWith(".mp4") != true) return
        synchronized(snifferMediaUrls) {
            snifferMediaUrls.remove(url)
            snifferMediaUrls.addFirst(url)
            while (snifferMediaUrls.size > 8) snifferMediaUrls.removeLast()
        }
    }

    private fun saveNativeSession() {
        val src = lastKnownSrc ?: return
        nativeSessionStore.save(
            src,
            nativePlayer?.currentPositionMs() ?: lastKnownPositionMs,
        )
    }

    private fun ensureNativePlayer(): NativeVideoPlayer {
        val existing = nativePlayer
        if (existing != null) return existing
        val created = NativeVideoPlayer(
            hostActivity,
            webView.settings.userAgentString,
            nativePlayerListener,
        )
        created.attachToPlayerView(nativePlayerView)
        nativePlayer = created
        return created
    }

    private fun engageNativeVideo(candidates: List<String>, positionMs: Long) {
        if (destroyed || safeMode) return
        val player = ensureNativePlayer()
        nativeCurrentSrc = candidates.firstOrNull()
        // The page video stops: one soundtrack at a time.
        webView.evaluateJavascript(TikTokPageAutomation.PAUSE_ACTIVE_VIDEO, null)
        player.play(candidates, positionMs)
        nativePlayerContainer.visibility = View.VISIBLE
        isNativeVideoActive = true
        nativePlayerView.requestFocus()
    }

    fun exitNativeVideo() {
        if (!isNativeVideoActive) return
        val positionMs = nativePlayer?.currentPositionMs() ?: lastKnownPositionMs
        nativeCurrentSrc?.let { savedPositions[it] = positionMs }
        exitNativeVideoSilent()
        resumePageVideoAt(positionMs)
        restoreRemoteInputFocusIfNeeded()
    }

    private fun exitNativeVideoSilent() {
        nativePlayer?.stop()
        nativePlayerContainer.visibility = View.GONE
        isNativeVideoActive = false
        nativeCurrentSrc = null
    }

    private fun advanceNativeFeed() {
        if (!isNativeVideoActive) return
        val positionMs = nativePlayer?.currentPositionMs() ?: lastKnownPositionMs
        nativeCurrentSrc?.let { savedPositions[it] = positionMs }
        exitNativeVideoSilent()
        // Laporan bridge berikutnya dikonsultasikan ke sesi.
        feedAdvancePending = true
        webView.evaluateJavascript(TikTokPageAutomation.ADVANCE_FEED, null)
    }

    private fun onNativeFailed(positionMs: Long) {
        if (destroyed) return
        val src = nativeCurrentSrc
        if (src != null) {
            savedPositions[src] = positionMs
            pageOnlySrcs.add(src)
            lastFailedSrc = src
        }
        val canRetry = nativePlayer?.canRetryRound() == true
        exitNativeVideoSilent()
        // pageOnly fallback: the video keeps playing in the page, from
        // the position native playback reached — never a dead feed.
        resumePageVideoAt(positionMs)
        nativeRetryAvailable = canRetry
        nativeVideoError = NativeVideoError(positionMs)
    }

    fun retryNativeVideo() {
        if (nativeVideoError == null) return
        nativeVideoError = null
        nativeRetryAvailable = false
        val src = lastFailedSrc ?: return
        pageOnlySrcs.remove(src)
        val player = nativePlayer ?: return
        // Retry = recreate the player, then replay the same candidates.
        if (!player.retryFromRecreate()) return
        nativeCurrentSrc = src
        webView.evaluateJavascript(TikTokPageAutomation.PAUSE_ACTIVE_VIDEO, null)
        nativePlayerContainer.visibility = View.VISIBLE
        isNativeVideoActive = true
        nativePlayerView.requestFocus()
    }

    fun dismissNativeVideoError() {
        nativeVideoError = null
        nativeRetryAvailable = false
    }

    fun toggleNativeMode() {
        if (safeMode) return
        nativeModeEnabled = !nativeModeEnabled
        if (!nativeModeEnabled && isNativeVideoActive) {
            exitNativeVideo()
        } else if (nativeModeEnabled && !NavigationPolicy.isExploreUrl(webView.url)) {
            // Re-run the controller so the bridge reports at once.
            // Di halaman explore tidak dipasang (grid dibiarkan utuh).
            evaluateAutomation(TikTokPageAutomation.KEEP_ACTIVE_VIDEO_UNMUTED)
        }
    }

    // Grid (1.0.17): Grid (explore) default; For You (auto-scroll
    // vertikal) jadi opsi. Ganti halaman, bukan overlay — satu
    // WebView, satu histori Back.
    fun toggleGridMode() {
        if (destroyed) return
        gridModeEnabled = !gridModeEnabled
        val destination = if (gridModeEnabled) {
            BrowserDestination.TIKTOK_EXPLORE
        } else {
            BrowserDestination.TIKTOK_FOR_YOU
        }
        currentDestination = destination
        webView.loadUrl(destination.url)
    }

    fun toggleNativePlayback() {
        if (!isNativeVideoActive) return
        nativePlayer?.togglePlayback()
    }

    private fun resumePageVideoAt(positionMs: Long) {
        webView.evaluateJavascript(
            TikTokPageAutomation.seekAndPlayActiveVideoScript(positionMs),
            null,
        )
    }

    fun continueInWeb() {
        externalNavigationSession.continueInWeb()
        externalLinkBlocked = false
        webView.requestFocus()
    }

    fun resetExternalLinkSession() {
        externalNavigationSession.reset()
        googlePlayNoticeSession.reset()
        externalLinkBlocked = false
        googlePlayNoticeVisible = false
    }

    fun dismissGooglePlayNotice() {
        googlePlayNoticeVisible = false
    }

    fun handleRemoteKeyEvent(event: KeyEvent): Boolean {
        // While the native player owns the screen, Down advances the
        // feed and Up drops back to the page player. Menu still opens
        // the controls through the policy below.
        if (isNativeVideoActive && event.action == KeyEvent.ACTION_DOWN &&
            event.repeatCount == 0
        ) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_DPAD_DOWN -> {
                    advanceNativeFeed()
                    return true
                }
                KeyEvent.KEYCODE_DPAD_UP -> {
                    exitNativeVideo()
                    return true
                }
            }
        }

        val action = BrowserRemotePolicy.actionFor(
            keyCode = event.keyCode,
            virtualPointerEnabled = virtualPointerEnabled && !isShowingFullscreenVideo,
            controlsVisible = remoteControlsVisible,
        ) ?: return false

        if (event.action == KeyEvent.ACTION_DOWN) {
            when (action) {
                BrowserRemoteAction.TOGGLE_CONTROLS -> {
                    if (event.repeatCount == 0) remoteControlsVisible = !remoteControlsVisible
                }
                BrowserRemoteAction.POINTER_UP,
                BrowserRemoteAction.POINTER_DOWN,
                BrowserRemoteAction.POINTER_LEFT,
                BrowserRemoteAction.POINTER_RIGHT,
                -> moveVirtualPointer(action)
                BrowserRemoteAction.POINTER_CLICK -> {
                    if (event.repeatCount == 0) clickVirtualPointer()
                }
            }
        }
        return true
    }

    fun canUseOkLongPressPointerToggle(): Boolean =
        !remoteControlsVisible && !isShowingFullscreenVideo

    // Fullscreen is where videos are actually watched, so it must not disable the
    // long-press Like/Comments shortcuts; the fullscreen view does not need
    // Left/Right for itself (Back still exits fullscreen first).
    fun canUseDirectionalLongPress(): Boolean =
        !remoteControlsVisible && !virtualPointerEnabled && !destroyed

    fun toggleVirtualPointer() {
        virtualPointerEnabled = !virtualPointerEnabled
        pointerOverlay.visibility = if (virtualPointerEnabled) View.VISIBLE else View.GONE
        if (virtualPointerEnabled) {
            post {
                pointerX = (webView.width.takeIf { it > 0 } ?: width) / 2f
                pointerY = (webView.height.takeIf { it > 0 } ?: height) / 2f
                pointerOverlay.invalidate()
            }
        }
    }

    // Auto scroll (1.0.9, his correction): hold-Right clicks TikTok's
    // OWN Auto scroll switch on the player's bottom bar. No home-made
    // engine, no app-side marker — TikTok advances and remembers.
    fun toggleAutoScroll() {
        if (destroyed) return
        webView.evaluateJavascript(TikTokPageAutomation.TOGGLE_TIKTOK_AUTO_SCROLL) { result ->
            android.util.Log.i("ScrollingAutoScroll", result ?: "null")
        }
    }

    fun toggleAudioNormalizer() {
        if (destroyed) return
        audioNormalizerEnabled = !audioNormalizerEnabled
        // Reload so videos already routed through Web Audio return to the plain pipeline.
        loadFailure = null
        webView.reload()
    }

    fun toggleVideoPlayback() {
        if (destroyed) return
        if (isNativeVideoActive) {
            toggleNativePlayback()
            return
        }
        webView.evaluateJavascript(
            """(() => {
                const videos = Array.from(document.querySelectorAll('video'));
                const video = videos.find(item => !item.paused && !item.ended) || videos[0];
                if (!video) return;
                if (video.paused || video.ended) {
                    const playRequest = video.play();
                    if (playRequest && typeof playRequest.catch === 'function') {
                        playRequest.catch(() => {});
                    }
                } else {
                    video.pause();
                }
            })();""".trimIndent(),
            null,
        )
    }

    fun likeCurrentVideo() {
        runTikTokPublicAction(TikTokPageAutomation.LIKE_CURRENT_VIDEO)
    }

    fun openComments() {
        runTikTokPublicAction(TikTokPageAutomation.OPEN_COMMENTS)
    }

    fun restoreWebViewFocus() {
        webView.post {
            restoreRemoteInputFocusIfNeeded()
        }
    }

    fun restoreRemoteInputFocusIfNeeded(): Boolean {
        if (destroyed || remoteControlsVisible || loadFailure != null || externalLinkBlocked ||
            googlePlayNoticeVisible
        ) {
            return false
        }
        val target = customView
            ?: if (isNativeVideoActive) nativePlayerView else webView
        if (target.hasFocus()) return false
        target.isFocusable = true
        target.isFocusableInTouchMode = true
        return target.requestFocus()
    }

    fun closeRemoteControls() {
        remoteControlsVisible = false
    }

    fun goBack() {
        if (webView.canGoBack()) webView.goBack()
    }

    fun resumeBrowser() {
        if (!destroyed) {
            webView.onResume()
            webView.resumeTimers()
            if (isNativeVideoActive) {
                nativePlayer?.resume()
                pausedByLifecycle = false
                restoreRemoteInputFocusIfNeeded()
                return
            }
            if (pausedByLifecycle) {
                pausedByLifecycle = false
                // Only restart playback that was actually running when the app
                // was paused; a video the user paused by hand stays paused.
                if (wasPlayingWhenPaused) {
                    webView.evaluateJavascript(TikTokPageAutomation.RESUME_ACTIVE_VIDEO, null)
                }
            }
            restoreRemoteInputFocusIfNeeded()
        }
    }

    fun pauseBrowser() {
        if (destroyed) return
        if (isNativeVideoActive) {
            // The page video is already paused; only the native player
            // needs pausing (it remembers whether it was playing).
            // Its position is saved for resume and crash recovery.
            nativePlayer?.pause()
            saveNativeSession()
            pausedByLifecycle = true
            CookieManager.getInstance().flush()
            webView.onPause()
            webView.pauseTimers()
            return
        }
        // Silence playback when the app leaves the foreground, otherwise audio keeps
        // running (and overlaps with a freshly launched instance) after pressing Home.
        // The script also reports whether anything was playing, for resumeBrowser().
        webView.evaluateJavascript(
            "(() => { let playing = false; " +
                "document.querySelectorAll('video').forEach(v => { " +
                "if (!v.paused && !v.ended) playing = true; " +
                "try { v.pause(); } catch (e) {} }); " +
                "return playing ? '1' : '0'; })();",
        ) { result -> wasPlayingWhenPaused = result == "\"1\"" }
        pausedByLifecycle = true
        // Persist cookies (the login session) to disk while the process is
        // still guaranteed alive; without a flush they can be lost when the
        // system kills a backgrounded process.
        CookieManager.getInstance().flush()
        webView.onPause()
        webView.pauseTimers()
    }

    fun destroy() {
        if (destroyed) return
        hideFullscreenVideo()
        if (isNativeVideoActive) exitNativeVideoSilent()
        nativePlayer?.release()
        nativePlayer = null
        destroyed = true
        webView.stopLoading()
        (webView.parent as? ViewGroup)?.removeView(webView)
        webView.destroy()
    }

    private fun handleNavigationRequest(url: String, isForMainFrame: Boolean): Boolean {
        if (gridModeEnabled && isForMainFrame && NavigationPolicy.isVideoUrl(url)) {
            // Klik item grid: dicegat — video dibuka di WebView yang
            // sama; player native fullscreen mengambil alih lewat bridge
            // begitu halaman video dimuat. Back kembali ke grid.
            webView.loadUrl(url)
            return true
        }
        when (NavigationPolicy.classifyUrl(url, isForMainFrame)) {
            UrlNavigationDecision.LOAD_IN_WEBVIEW -> return false
            UrlNavigationDecision.LOAD_IN_WEBVIEW_WITH_NOTICE -> {
                if (isForMainFrame && googlePlayNoticeSession.markShownIfFirstVisit()) {
                    googlePlayNoticeVisible = true
                }
                return false
            }
            UrlNavigationDecision.BLOCK_NON_WEB_SCHEME -> Unit
        }
        if (isForMainFrame) {
            externalLinkBlocked = externalNavigationSession
                .shouldShowWarningForBlockedTopLevelNavigation()
        }
        return true
    }

    private fun runTikTokPublicAction(script: String) {
        if (destroyed || site != Site.TIKTOK || !isTikTokUrl(webView.url)) return
        webView.evaluateJavascript(script, null)
    }

    private fun isTikTokUrl(url: String?): Boolean {
        val host = url?.let {
            runCatching { android.net.Uri.parse(it).host?.lowercase() }.getOrNull()
        }
        return host == "tiktok.com" || host?.endsWith(".tiktok.com") == true
    }

    private fun moveVirtualPointer(action: BrowserRemoteAction) {
        if (width <= 0 || height <= 0) return
        if (pointerX == 0f && pointerY == 0f) {
            pointerX = width / 2f
            pointerY = height / 2f
        }
        val oldX = pointerX
        val oldY = pointerY
        val position = VirtualPointerMotion.move(
            x = pointerX,
            y = pointerY,
            action = action,
            width = width,
            height = height,
            density = resources.displayMetrics.density,
        )
        pointerX = position.x
        pointerY = position.y
        // Redraw only the area the pointer left and entered; a full-screen
        // invalidate on every key repeat makes the TV redraw the transparent
        // overlay over the playing video for nothing.
        val margin = (16f * resources.displayMetrics.density).toInt() + 4
        pointerOverlay.invalidate(
            (minOf(oldX, pointerX) - margin).toInt().coerceAtLeast(0),
            (minOf(oldY, pointerY) - margin).toInt().coerceAtLeast(0),
            (maxOf(oldX, pointerX) + margin).toInt().coerceAtMost(width),
            (maxOf(oldY, pointerY) + margin).toInt().coerceAtMost(height),
        )
    }

    fun clickVirtualPointer() {
        if (!canDispatchPointerTouch()) return
        val downTime = SystemClock.uptimeMillis()
        dispatchPointerTap(pointerX, pointerY, downTime)
    }

    private fun canDispatchPointerTouch(): Boolean =
        virtualPointerEnabled && !isShowingFullscreenVideo && !destroyed && width > 0 && height > 0

    private fun dispatchPointerTap(x: Float, y: Float, downTime: Long) {
        dispatchPointerTouch(MotionEvent.ACTION_DOWN, downTime, downTime, x, y)
        // A 1 ms tap is rejected as a click by some web controls; ~50 ms is
        // still instant to the user but reads as a real press.
        webView.postDelayed({
            if (!destroyed) {
                dispatchPointerTouch(MotionEvent.ACTION_UP, downTime, downTime + 50, x, y)
            }
        }, 50)
    }

    private fun dispatchPointerTouch(action: Int, downTime: Long, eventTime: Long, x: Float, y: Float) {
        val event = MotionEvent.obtain(downTime, eventTime, action, x, y, 0).apply {
            source = InputDevice.SOURCE_TOUCHSCREEN
        }
        webView.dispatchTouchEvent(event)
        event.recycle()
    }

    fun hideFullscreenVideo() {
        if (isShowingFullscreenVideo) endFullscreenVideo(notifyWebView = true)
    }

    private fun showFullscreenVideo(view: View, callback: WebChromeClient.CustomViewCallback) {
        if (customView != null) {
            callback.onCustomViewHidden()
            return
        }

        (view.parent as? ViewGroup)?.removeView(view)
        customView = view
        customViewCallback = callback
        view.isFocusable = true
        view.isFocusableInTouchMode = true
        webView.visibility = View.GONE
        addView(view, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        setImmersiveSystemUi(enabled = true)
        isShowingFullscreenVideo = true
        view.requestFocus()
    }

    private fun endFullscreenVideo(notifyWebView: Boolean) {
        val oldView = customView ?: return
        val oldCallback = customViewCallback
        customView = null
        customViewCallback = null
        removeView(oldView)
        webView.visibility = View.VISIBLE
        setImmersiveSystemUi(enabled = false)
        isShowingFullscreenVideo = false
        if (notifyWebView) oldCallback?.onCustomViewHidden()
    }

    private fun setImmersiveSystemUi(enabled: Boolean) {
        val window = hostActivity.window
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            val controller = window.insetsController ?: return
            if (enabled) {
                controller.hide(
                    android.view.WindowInsets.Type.statusBars() or
                        android.view.WindowInsets.Type.navigationBars(),
                )
                controller.systemBarsBehavior =
                    android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            } else {
                controller.show(
                    android.view.WindowInsets.Type.statusBars() or
                        android.view.WindowInsets.Type.navigationBars(),
                )
            }
            return
        }
        @Suppress("DEPRECATION")
        val decorView = window.decorView
        if (enabled) {
            previousSystemUiVisibility = decorView.systemUiVisibility
            @Suppress("DEPRECATION")
            decorView.systemUiVisibility = (
                View.SYSTEM_UI_FLAG_FULLSCREEN or
                    View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                    View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                    View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                    View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
                    View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                )
        } else {
            @Suppress("DEPRECATION")
            decorView.systemUiVisibility = previousSystemUiVisibility
        }
    }

    private inner class VirtualPointerOverlay(context: Context) : View(context) {
        private val density = resources.displayMetrics.density
        private val outlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.BLACK
            style = Paint.Style.STROKE
            strokeWidth = 3f * density
        }
        private val pointerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.WHITE
            style = Paint.Style.FILL
        }
        private val centerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.BLACK
            style = Paint.Style.FILL
        }

        init {
            isFocusable = false
            isClickable = false
            isSaveEnabled = false
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            if (!virtualPointerEnabled) return
            val radius = 12f * density
            canvas.drawCircle(pointerX, pointerY, radius, outlinePaint)
            canvas.drawCircle(pointerX, pointerY, radius - outlinePaint.strokeWidth, pointerPaint)
            canvas.drawCircle(pointerX, pointerY, 3f * density, centerPaint)
        }
    }

    private companion object WebViewSettings {
        const val LOAD_DEFAULT = android.webkit.WebSettings.LOAD_DEFAULT
        const val RENDER_GONE_WINDOW_MILLIS = 60_000L
        const val MAX_RENDER_GONE_RECREATES = 3
    }
}
