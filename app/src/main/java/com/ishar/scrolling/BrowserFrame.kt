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
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

internal data class BrowserLoadFailure(val host: String, val errorCode: Int)

internal class BrowserFrame(
    private val hostActivity: Activity,
    initialDestination: BrowserDestination,
    private val doubleRightToggle: DoubleRightPointerToggle = DoubleRightPointerToggle(),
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
    // mematikan otomasi JS. WebView polos tetap jalan.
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
                // Otomasi feed dipasang di semua halaman TikTok (hanya
                // feed yang ada sekarang). Safe mode: halaman dimuat
                // polos, tanpa otomasi.
                if (site == Site.TIKTOK && isTikTokUrl(url) && !safeMode) {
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
            // with no JS automation, plus Retry + "back to normal".
            // The WebView lives in the :webview process (1.0.16), so a
            // renderer crash restarts only that process's activity —
            // the app itself stays alive.
            override fun onRenderProcessGone(
                view: WebView,
                detail: android.webkit.RenderProcessGoneDetail,
            ): Boolean {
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

    // Safe mode (1.0.18): matikan otomasi JS, simpan flag, lalu
    // start ulang Activity SATU kali ke mode aman (WebView baru tanpa
    // guard document-start, tanpa otomasi). Bukan loop:
    // instance mode aman tidak pernah me-recreate (lihat
    // onRenderProcessGone).
    private fun enterSafeMode() {
        if (destroyed || safeMode) return
        safeModeStore.enterSafeMode()
        renderProcessGoneTimes.clear()
        hostActivity.recreate()
    }

    // Keluar dari mode aman: bersihkan flag + riwayat crash, lalu
    // start ulang Activity supaya WebView dibangun normal.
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
                -> moveVirtualPointer(action)
                BrowserRemoteAction.POINTER_RIGHT -> {
                    // Double-Right (1.0.19): the pointer-on decision
                    // is pointerRightActionFor (unit-tested); a second
                    // short Right within 2 s turns the pointer off.
                    // The first Right still moves it, and a held Right
                    // (repeats) never toggles.
                    when (pointerRightActionFor(event.repeatCount, event.eventTime, doubleRightToggle)) {
                        PointerRightAction.TOGGLE_POINTER -> toggleVirtualPointer()
                        PointerRightAction.MOVE -> moveVirtualPointer(action)
                    }
                }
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
        // A stale armed first Right tap must not survive a pointer
        // change made another way (long-press OK, overlay button,
        // the other path's double-Right): every toggle funnels
        // through here, so reset the shared double-Right tracker.
        doubleRightToggle.reset()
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
        val target = customView ?: webView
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
        destroyed = true
        webView.stopLoading()
        (webView.parent as? ViewGroup)?.removeView(webView)
        webView.destroy()
    }

    private fun handleNavigationRequest(url: String, isForMainFrame: Boolean): Boolean {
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
