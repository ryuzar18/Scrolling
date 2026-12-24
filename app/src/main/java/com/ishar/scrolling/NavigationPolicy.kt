package com.ishar.scrolling

import android.view.KeyEvent
import java.net.URI

enum class Site(val id: String, val title: String) {
    TIKTOK(id = "tiktok", title = "TikTok");
}

enum class BrowserDestination(
    val id: String,
    val title: String,
    val site: Site,
    val url: String,
) {
    TIKTOK_FOR_YOU("tiktok_for_you", "For You", Site.TIKTOK, "https://www.tiktok.com/");
}

internal enum class BackAction {
    HIDE_FULLSCREEN,
    GO_BACK,
    EXIT_APP,
}

internal enum class UrlNavigationDecision {
    LOAD_IN_WEBVIEW,
    LOAD_IN_WEBVIEW_WITH_NOTICE,
    BLOCK_NON_WEB_SCHEME,
}

internal class ExternalNavigationSession {
    private var userChoseContinue = false

    fun shouldShowWarningForBlockedTopLevelNavigation(): Boolean = !userChoseContinue

    fun continueInWeb() {
        userChoseContinue = true
    }

    fun reset() {
        userChoseContinue = false
    }
}

internal class GooglePlayNoticeSession {
    private var hasShownNotice = false

    fun markShownIfFirstVisit(): Boolean {
        if (hasShownNotice) return false
        hasShownNotice = true
        return true
    }

    fun reset() {
        hasShownNotice = false
    }
}

internal object NavigationPolicy {
    fun resolveBack(isFullscreen: Boolean, webViewCanGoBack: Boolean): BackAction = when {
        isFullscreen -> BackAction.HIDE_FULLSCREEN
        webViewCanGoBack -> BackAction.GO_BACK
        else -> BackAction.EXIT_APP
    }

    fun classifyUrl(url: String?, isForMainFrame: Boolean = true): UrlNavigationDecision {
        val separator = url?.indexOf(':') ?: -1
        val scheme = if (separator > 0) url!!.substring(0, separator).lowercase() else ""
        if (scheme != "http" && scheme != "https") {
            return UrlNavigationDecision.BLOCK_NON_WEB_SCHEME
        }
        if (!isForMainFrame) {
            // Subframe navigations belong to the page itself (login and captcha
            // iframes live on other hosts); the host allowlist below guards only
            // the top-level page the user actually sees and trusts.
            return UrlNavigationDecision.LOAD_IN_WEBVIEW
        }
        // Plain HTTP can never load (the manifest disables cleartext traffic),
        // so it is reported as blocked instead of failing with a raw error.
        if (scheme != "https") {
            return UrlNavigationDecision.BLOCK_NON_WEB_SCHEME
        }
        if (isGooglePlayHttpsUrl(url)) {
            return UrlNavigationDecision.LOAD_IN_WEBVIEW_WITH_NOTICE
        }
        // This app is a TikTok viewer, not a general browser: a top-level page
        // the user is sent to must be TikTok itself, not an arbitrary host
        // that could imitate a login screen inside the trusted WebView.
        if (isTikTokHttpsUrl(url)) {
            return UrlNavigationDecision.LOAD_IN_WEBVIEW
        }
        return UrlNavigationDecision.BLOCK_NON_WEB_SCHEME
    }

    private fun isGooglePlayHttpsUrl(url: String?): Boolean {
        val uri = runCatching { URI(url) }.getOrNull() ?: return false
        val host = uri.host?.lowercase() ?: return false
        return uri.scheme.equals("https", ignoreCase = true) &&
            host in setOf("play.google.com", "www.play.google.com")
    }

    private fun isTikTokHttpsUrl(url: String?): Boolean {
        val uri = runCatching { URI(url) }.getOrNull() ?: return false
        val host = uri.host?.lowercase() ?: return false
        return uri.scheme.equals("https", ignoreCase = true) &&
            (host == "tiktok.com" || host.endsWith(".tiktok.com"))
    }

}

internal object BrowserUserAgentPolicy {
    fun forTv(defaultUserAgent: String): String = defaultUserAgent
        .replace(Regex("\\(Linux; Android [^)]*\\)"), "(Windows NT 10.0; Win64; x64)")
        .replace(Regex("\\s+Mobile(?=\\s+Safari/)"), "")
}

internal enum class BrowserRemoteAction {
    TOGGLE_CONTROLS,
    POINTER_UP,
    POINTER_DOWN,
    POINTER_LEFT,
    POINTER_RIGHT,
    POINTER_CLICK,
}

internal object RequestBlockPolicy {
    // Third-party tracker and ad hosts that TikTok's desktop page pulls in
    // but the TV viewing experience never needs. The list is deliberately
    // short and external: TikTok's own hosts (tiktok.com, tiktokv.com,
    // tiktokcdn.com and friends) carry the feed, the media and the login
    // APIs, so they are never blocked, and neither is anything else.
    // A small sorted set (1.0.15): O(log n) lookup, no duplicates, and the
    // order stays stable when the list grows.
    private val BLOCKED_HOST_SUFFIXES = sortedSetOf(
        "google-analytics.com",
        "googletagmanager.com",
        "doubleclick.net",
        "googlesyndication.com",
        "scorecardresearch.com",
        "amazon-adsystem.com",
        "ads.yahoo.com",
        "moatads.com",
    )

    // Font files are NOT blocked: TikTok draws its icons from an icon font,
    // and blocking .woff/.ttf in 1.0.5 broke the icons on Ishar's TV. That
    // experiment (item G) was reverted in 1.0.6.
    fun isBlocked(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val uri = runCatching { URI(url) }.getOrNull() ?: return false
        val host = uri.host?.lowercase().orEmpty()
        return host.isNotEmpty() && BLOCKED_HOST_SUFFIXES.any { suffix ->
            host == suffix || host.endsWith(".$suffix")
        }
    }
}

internal object LightPagesPolicy {
    // A 1x1 transparent GIF, the standard placeholder.
    private val PLACEHOLDER_GIF_BYTES = android.util.Base64.decode(
        "R0lGODlhAQABAIAAAAAAAP///yH5BAEAAAAALAAAAAABAAEAAAIBRAA7",
        android.util.Base64.DEFAULT,
    )

    // Light pages (1.0.15): a GIF <img> is replaced with the 1x1 placeholder.
    // Video segments are told apart by the Accept header: an <img> fetch asks
    // for image/*, a media-element fetch asks for */*.
    fun shouldReplaceGif(url: String?, acceptHeader: String?): Boolean {
        if (url.isNullOrBlank() || acceptHeader.isNullOrBlank()) return false
        if (!acceptHeader.contains("image/")) return false
        val path = runCatching { URI(url).path }.getOrNull() ?: url
        return path.lowercase().endsWith(".gif")
    }

    fun placeholderGif(): ByteArray = PLACEHOLDER_GIF_BYTES.copyOf()
}

// Repeat gate (1.0.15): a held D-pad key repeats far faster than the feed
// can usefully advance, so repeats inside 400 ms of the last accepted DOWN
// for the same key are dropped. First presses always pass.
internal class RepeatKeyGate {
    private val lastAcceptedDownMillis = mutableMapOf<Int, Long>()

    fun shouldDrop(keyCode: Int, action: Int, repeatCount: Int, eventTimeMillis: Long): Boolean {
        if (keyCode != KeyEvent.KEYCODE_DPAD_UP && keyCode != KeyEvent.KEYCODE_DPAD_DOWN &&
            keyCode != KeyEvent.KEYCODE_DPAD_LEFT && keyCode != KeyEvent.KEYCODE_DPAD_RIGHT
        ) {
            return false
        }
        if (action == KeyEvent.ACTION_UP) {
            lastAcceptedDownMillis.remove(keyCode)
            return false
        }
        if (action != KeyEvent.ACTION_DOWN) return false
        if (repeatCount == 0) {
            lastAcceptedDownMillis[keyCode] = eventTimeMillis
            return false
        }
        val last = lastAcceptedDownMillis[keyCode] ?: return false
        if (eventTimeMillis - last < REPEAT_GATE_MILLIS) return true
        lastAcceptedDownMillis[keyCode] = eventTimeMillis
        return false
    }

    private companion object {
        const val REPEAT_GATE_MILLIS = 400L
    }
}

internal object BrowserRemotePolicy {
    fun actionFor(
        keyCode: Int,
        virtualPointerEnabled: Boolean,
        controlsVisible: Boolean,
    ): BrowserRemoteAction? {
        if (keyCode == KeyEvent.KEYCODE_MENU) return BrowserRemoteAction.TOGGLE_CONTROLS
        if (controlsVisible || !virtualPointerEnabled) return null
        return when (keyCode) {
            KeyEvent.KEYCODE_DPAD_UP -> BrowserRemoteAction.POINTER_UP
            KeyEvent.KEYCODE_DPAD_DOWN -> BrowserRemoteAction.POINTER_DOWN
            KeyEvent.KEYCODE_DPAD_LEFT -> BrowserRemoteAction.POINTER_LEFT
            KeyEvent.KEYCODE_DPAD_RIGHT -> BrowserRemoteAction.POINTER_RIGHT
            KeyEvent.KEYCODE_DPAD_CENTER,
            KeyEvent.KEYCODE_ENTER,
            -> BrowserRemoteAction.POINTER_CLICK
            else -> null
        }
    }
}

internal enum class TvDirectionalKeyAction {
    PASS_THROUGH,
    BUFFER_DOWN,
    LIKE_CURRENT_VIDEO,
    OPEN_COMMENTS,
    TOGGLE_AUTO_SCROLL,
    TOGGLE_POINTER,
    REPLAY_NATIVE,
    CONSUME,
}

// Double-Right pointer toggle (1.0.19): two SHORT Right presses
// toggle the virtual pointer on/off. Shared by both paths — the
// D-pad gesture machine (pointer off) and BrowserFrame's remote
// handling (pointer on) — so one window governs both directions.
internal class DoubleRightPointerToggle {
    private var firstTapMillis: Long = 0L

    // Returns true when this short Right press completes a double:
    // the second press lands 350 ms..2 s after the first. The 2 s
    // window is the generous one Ishar chose for Doom's double-OK,
    // because he cannot press twice fast. Presses closer than
    // 350 ms are burst noise from a held key (some TV remotes report
    // a hold as rapid DOWN/UP pairs): they reset the tracker instead
    // of arming a toggle. A press after the window starts a new
    // pair. Times are KeyEvent.eventTime, so no clock is needed and
    // unit tests pass fake times.
    fun onShortPress(eventTimeMillis: Long): Boolean {
        val first = firstTapMillis
        if (first <= 0L) {
            firstTapMillis = eventTimeMillis
            return false
        }
        val gap = eventTimeMillis - first
        if (gap <= BURST_GAP_MILLIS) {
            firstTapMillis = 0L
            return false
        }
        firstTapMillis = 0L
        if (gap > WINDOW_MILLIS) {
            firstTapMillis = eventTimeMillis
            return false
        }
        return true
    }

    fun reset() {
        firstTapMillis = 0L
    }

    private companion object {
        const val WINDOW_MILLIS = 2_000L
        const val BURST_GAP_MILLIS = 350L
    }
}

// The pointer-on Right decision (1.0.19): a second short Right
// within 2 s turns the pointer off; the first Right still moves
// it, and a held Right (repeats) never toggles. Pure apart from
// the toggle's own state, so unit tests drive it with a fresh
// toggle and fake times — this is the only coverage of the
// pointer-on path, which BrowserFrame.handleRemoteKeyEvent owns
// and a JVM test cannot instantiate.
internal enum class PointerRightAction {
    MOVE,
    TOGGLE_POINTER,
}

internal fun pointerRightActionFor(
    repeatCount: Int,
    eventTimeMillis: Long,
    toggle: DoubleRightPointerToggle,
): PointerRightAction =
    if (repeatCount == 0 && toggle.onShortPress(eventTimeMillis)) {
        PointerRightAction.TOGGLE_POINTER
    } else {
        PointerRightAction.MOVE
    }

internal class TvDirectionalKeyGesture(
    private val doubleRight: DoubleRightPointerToggle = DoubleRightPointerToggle(),
) {
    private var pendingKeyCode: Int? = null
    private var consumedLongPressKeyCode: Int? = null

    // Some TV and CEC remotes report a held button as a burst of short DOWN/UP
    // pairs instead of one DOWN with key repeats. Each pair's own hold time stays
    // near zero and its downTime resets, so neither the repeat path nor the
    // delayed-release path ever reaches the long-press timeout and every pair is
    // replayed to the page as navigation. The burst tracker below measures the
    // hold across consecutive pairs of the same key instead.
    private var burstKeyCode: Int? = null
    private var burstStartMillis: Long = 0L
    private var burstLastEventMillis: Long = 0L
    private var burstLongPressFired: Boolean = false

    fun actionFor(
        action: Int,
        keyCode: Int,
        repeatCount: Int,
        isLongPress: Boolean,
        isCanceled: Boolean,
        captureEnabled: Boolean,
        holdDurationMillis: Long,
        longPressTimeoutMillis: Long,
        eventTimeMillis: Long = 0L,
    ): TvDirectionalKeyAction {
        if (consumedLongPressKeyCode == keyCode) {
            if (action == KeyEvent.ACTION_UP) consumedLongPressKeyCode = null
            return TvDirectionalKeyAction.CONSUME
        }

        if (burstLongPressFired && burstKeyCode == keyCode) {
            val burstExpired = eventTimeMillis > 0L && burstLastEventMillis > 0L &&
                eventTimeMillis - burstLastEventMillis > BURST_GAP_MILLIS
            if (!burstExpired) {
                if (eventTimeMillis > 0L) burstLastEventMillis = eventTimeMillis
                if (pendingKeyCode == keyCode) pendingKeyCode = null
                return TvDirectionalKeyAction.CONSUME
            }
            clearBurst()
        }

        if (action == KeyEvent.ACTION_UP && pendingKeyCode == keyCode) {
            pendingKeyCode = null
            if (!captureEnabled || isCanceled) return TvDirectionalKeyAction.CONSUME
            return if (isLongPress || holdDurationMillis >= longPressTimeoutMillis) {
                clearBurst()
                actionForLongPress(keyCode)
            } else {
                if (eventTimeMillis > 0L) burstLastEventMillis = eventTimeMillis
                // Double-Right (1.0.19): the second short Right tap
                // toggles the pointer instead of replaying. Only
                // consulted on a completed short tap, so a held key
                // never arms it; without an event time there is
                // nothing to measure, so it replays as before.
                if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT && eventTimeMillis > 0L &&
                    doubleRight.onShortPress(eventTimeMillis)
                ) {
                    TvDirectionalKeyAction.TOGGLE_POINTER
                } else {
                    TvDirectionalKeyAction.REPLAY_NATIVE
                }
            }
        }

        // A Left press between two Right taps is navigation, not a
        // double-Right: forget the first Right tap.
        if (action == KeyEvent.ACTION_DOWN && keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
            doubleRight.reset()
        }

        // Left and Right each carry a long-press shortcut: Left = Like,
        // Right = Auto scroll toggle (his 1.0.8 ask). Right's old shortcut
        // (Comments) stays dead — TikTok answers that panel with a CAPTCHA.
        if (action != KeyEvent.ACTION_DOWN ||
            (keyCode != KeyEvent.KEYCODE_DPAD_LEFT &&
                keyCode != KeyEvent.KEYCODE_DPAD_RIGHT)
        ) {
            return TvDirectionalKeyAction.PASS_THROUGH
        }

        if (!captureEnabled) {
            if (pendingKeyCode == keyCode) {
                pendingKeyCode = null
                consumedLongPressKeyCode = keyCode
                return TvDirectionalKeyAction.CONSUME
            }
            return TvDirectionalKeyAction.PASS_THROUGH
        }

        if (eventTimeMillis > 0L && repeatCount == 0) {
            val burstContinues = burstKeyCode == keyCode && burstStartMillis > 0L &&
                eventTimeMillis - burstLastEventMillis <= BURST_GAP_MILLIS
            if (burstContinues) {
                burstLastEventMillis = eventTimeMillis
                if (eventTimeMillis - burstStartMillis >= longPressTimeoutMillis) {
                    burstLongPressFired = true
                    pendingKeyCode = null
                    return actionForLongPress(keyCode)
                }
            } else {
                burstKeyCode = keyCode
                burstStartMillis = eventTimeMillis
                burstLastEventMillis = eventTimeMillis
                burstLongPressFired = false
            }
        }

        if (pendingKeyCode == keyCode) {
            if (repeatCount > 0 || isLongPress) {
                pendingKeyCode = null
                consumedLongPressKeyCode = keyCode
                clearBurst()
                return actionForLongPress(keyCode)
            }
            return TvDirectionalKeyAction.CONSUME
        }

        if (pendingKeyCode != null) return TvDirectionalKeyAction.PASS_THROUGH

        if (isLongPress) {
            consumedLongPressKeyCode = keyCode
            clearBurst()
            return actionForLongPress(keyCode)
        }
        if (repeatCount == 0) {
            pendingKeyCode = keyCode
            return TvDirectionalKeyAction.BUFFER_DOWN
        }
        return TvDirectionalKeyAction.PASS_THROUGH
    }

    private fun clearBurst() {
        burstKeyCode = null
        burstStartMillis = 0L
        burstLastEventMillis = 0L
        burstLongPressFired = false
    }

    // The action is keyed per button (the 1.0.7 review trap): this used
    // to ignore keyCode and always return LIKE, so admitting Right into
    // the machine would have made hold-Right like the video.
    private fun actionForLongPress(keyCode: Int): TvDirectionalKeyAction {
        // A held key is not a double-tap: forget any armed first tap.
        doubleRight.reset()
        return when (keyCode) {
            KeyEvent.KEYCODE_DPAD_RIGHT -> TvDirectionalKeyAction.TOGGLE_AUTO_SCROLL
            else -> TvDirectionalKeyAction.LIKE_CURRENT_VIDEO
        }
    }

    private companion object {
        const val BURST_GAP_MILLIS = 350L
    }
}

internal data class PointerPosition(val x: Float, val y: Float)

internal object VirtualPointerMotion {
    const val HORIZONTAL_STEP_DP = 20f
    const val VERTICAL_STEP_DP = 36f

    fun move(
        x: Float,
        y: Float,
        action: BrowserRemoteAction,
        width: Int,
        height: Int,
        density: Float,
    ): PointerPosition {
        if (width <= 0 || height <= 0 || density <= 0f) return PointerPosition(x, y)
        val horizontalStep = HORIZONTAL_STEP_DP * density
        val verticalStep = VERTICAL_STEP_DP * density
        val next = when (action) {
            BrowserRemoteAction.POINTER_UP -> PointerPosition(x, y - verticalStep)
            BrowserRemoteAction.POINTER_DOWN -> PointerPosition(x, y + verticalStep)
            BrowserRemoteAction.POINTER_LEFT -> PointerPosition(x - horizontalStep, y)
            BrowserRemoteAction.POINTER_RIGHT -> PointerPosition(x + horizontalStep, y)
            else -> return PointerPosition(x, y)
        }
        return PointerPosition(
            x = next.x.coerceIn(0f, (width - 1).coerceAtLeast(0).toFloat()),
            y = next.y.coerceIn(0f, (height - 1).coerceAtLeast(0).toFloat()),
        )
    }
}

internal enum class TvOkKeyAction {
    PASS_THROUGH,
    BUFFER_DOWN,
    TOGGLE_POINTER,
    POINTER_CLICK,
    REPLAY_NATIVE,
    CONSUME,
}

internal class TvOkKeyGesture {
    private var pendingKeyCode: Int? = null
    private var longPressKeyCode: Int? = null

    fun actionFor(
        action: Int,
        keyCode: Int,
        repeatCount: Int,
        isLongPress: Boolean,
        isCanceled: Boolean,
        captureEnabled: Boolean,
        pointerEnabled: Boolean,
    ): TvOkKeyAction {
        if (keyCode != KeyEvent.KEYCODE_DPAD_CENTER && keyCode != KeyEvent.KEYCODE_ENTER) {
            return TvOkKeyAction.PASS_THROUGH
        }

        if (longPressKeyCode == keyCode) {
            if (action == KeyEvent.ACTION_UP) longPressKeyCode = null
            return TvOkKeyAction.CONSUME
        }

        if (action == KeyEvent.ACTION_UP && pendingKeyCode == keyCode) {
            pendingKeyCode = null
            if (isCanceled) return TvOkKeyAction.CONSUME
            return if (pointerEnabled) TvOkKeyAction.POINTER_CLICK else TvOkKeyAction.REPLAY_NATIVE
        }

        if (action != KeyEvent.ACTION_DOWN) return TvOkKeyAction.PASS_THROUGH

        val pendingKeyMatches = pendingKeyCode == keyCode
        if (pendingKeyMatches && (repeatCount > 0 || isLongPress)) {
            pendingKeyCode = null
            longPressKeyCode = keyCode
            return TvOkKeyAction.TOGGLE_POINTER
        }
        if (!captureEnabled) return TvOkKeyAction.PASS_THROUGH
        if (repeatCount == 0 && !isLongPress) {
            if (pendingKeyCode == null) {
                pendingKeyCode = keyCode
                return TvOkKeyAction.BUFFER_DOWN
            }
            return TvOkKeyAction.PASS_THROUGH
        }
        if (isLongPress) {
            pendingKeyCode = null
            longPressKeyCode = keyCode
            return TvOkKeyAction.TOGGLE_POINTER
        }
        return TvOkKeyAction.PASS_THROUGH
    }
}
