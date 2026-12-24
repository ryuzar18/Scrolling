package com.ishar.scrolling

import android.annotation.SuppressLint
import android.os.Bundle
import android.view.KeyEvent
import android.view.ViewConfiguration
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView

open class MainActivity : ComponentActivity() {
    // Destinasi awal (1.0.19): feed langsung — grid dihapus, tidak
    // ada lagi opsi Grid/Feed. TvActivity mewarisi ini.
    // internal (bukan protected): dibaca composable TikTokApp juga.
    internal open val initialDestination: BrowserDestination =
        BrowserDestination.TIKTOK_FOR_YOU
    // Double-Right (1.0.19): satu detector dipakai bersama oleh
    // gesture D-pad (pointer mati) dan BrowserFrame (pointer hidup).
    internal val doubleRightToggle = DoubleRightPointerToggle()
    internal val browserFrames = mutableMapOf<Site, BrowserFrame>()
    internal var activeBrowserFrame: BrowserFrame? = null
    private val tvOkKeyGesture = TvOkKeyGesture()
    private var pendingOkDownEvent: KeyEvent? = null
    private val tvDirectionalKeyGesture = TvDirectionalKeyGesture(doubleRightToggle)
    private var pendingDirectionalDownEvent: KeyEvent? = null
    private val repeatKeyGate = RepeatKeyGate()

    @SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val frame = activeBrowserFrame
        // Repeat gate (1.0.15): a held D-pad key repeats faster than the feed
        // can use, so repeats inside 400 ms are dropped — except while the
        // virtual pointer is on, where repeats are how the pointer moves.
        if (frame?.virtualPointerEnabled != true &&
            repeatKeyGate.shouldDrop(event.keyCode, event.action, event.repeatCount, event.eventTime)
        ) {
            return true
        }

        when (
            tvOkKeyGesture.actionFor(
                action = event.action,
                keyCode = event.keyCode,
                repeatCount = event.repeatCount,
                isLongPress = event.isLongPress,
                isCanceled = event.isCanceled,
                captureEnabled = frame?.canUseOkLongPressPointerToggle() == true,
                pointerEnabled = frame?.virtualPointerEnabled == true,
            )
        ) {
            TvOkKeyAction.BUFFER_DOWN -> {
                pendingOkDownEvent = KeyEvent(event)
                return true
            }
            TvOkKeyAction.TOGGLE_POINTER -> {
                pendingOkDownEvent = null
                frame?.toggleVirtualPointer()
                return true
            }
            TvOkKeyAction.POINTER_CLICK -> {
                pendingOkDownEvent = null
                frame?.clickVirtualPointer()
                return true
            }
            TvOkKeyAction.REPLAY_NATIVE -> {
                val originalDown = pendingOkDownEvent
                pendingOkDownEvent = null
                if (originalDown != null) {
                    frame?.restoreRemoteInputFocusIfNeeded()
                    val downHandled = super.dispatchKeyEvent(originalDown)
                    val upHandled = super.dispatchKeyEvent(event)
                    return downHandled || upHandled
                }
                return super.dispatchKeyEvent(event)
            }
            TvOkKeyAction.CONSUME -> {
                // Match the directional branch below: never leave a buffered
                // DOWN event behind for a later, unrelated UP to replay.
                pendingOkDownEvent = null
                return true
            }
            TvOkKeyAction.PASS_THROUGH -> Unit
        }

        when (
            tvDirectionalKeyGesture.actionFor(
                action = event.action,
                keyCode = event.keyCode,
                repeatCount = event.repeatCount,
                isLongPress = event.isLongPress,
                isCanceled = event.isCanceled,
                captureEnabled = frame?.canUseDirectionalLongPress() == true,
                holdDurationMillis = (event.eventTime - event.downTime).coerceAtLeast(0L),
                longPressTimeoutMillis = ViewConfiguration.getLongPressTimeout().toLong(),
                eventTimeMillis = event.eventTime,
            )
        ) {
            TvDirectionalKeyAction.BUFFER_DOWN -> {
                pendingDirectionalDownEvent = KeyEvent(event)
                return true
            }
            TvDirectionalKeyAction.LIKE_CURRENT_VIDEO -> {
                pendingDirectionalDownEvent = null
                frame?.likeCurrentVideo()
                return true
            }
            TvDirectionalKeyAction.OPEN_COMMENTS -> {
                pendingDirectionalDownEvent = null
                frame?.openComments()
                return true
            }
            TvDirectionalKeyAction.TOGGLE_AUTO_SCROLL -> {
                pendingDirectionalDownEvent = null
                frame?.toggleAutoScroll()
                return true
            }
            TvDirectionalKeyAction.TOGGLE_POINTER -> {
                pendingDirectionalDownEvent = null
                frame?.toggleVirtualPointer()
                return true
            }
            TvDirectionalKeyAction.REPLAY_NATIVE -> {
                val originalDown = pendingDirectionalDownEvent
                pendingDirectionalDownEvent = null
                if (originalDown != null) {
                    frame?.restoreRemoteInputFocusIfNeeded()
                    val downHandled = super.dispatchKeyEvent(originalDown)
                    val upHandled = super.dispatchKeyEvent(event)
                    return downHandled || upHandled
                }
                return super.dispatchKeyEvent(event)
            }
            TvDirectionalKeyAction.CONSUME -> {
                if (event.action == KeyEvent.ACTION_UP) pendingDirectionalDownEvent = null
                return true
            }
            TvDirectionalKeyAction.PASS_THROUGH -> Unit
        }

        if (frame?.handleRemoteKeyEvent(event) == true) return true
        frame?.restoreRemoteInputFocusIfNeeded()
        return super.dispatchKeyEvent(event)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            ScrollingTheme {
                TikTokApp(activity = this)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        activeBrowserFrame?.resumeBrowser()
    }

    // Memory budget (1.0.15): under pressure, drop the WebView's in-memory
    // cache. RUNNING_LOW covers critical/background/complete too.
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= TRIM_MEMORY_RUNNING_LOW) {
            activeBrowserFrame?.trimMemory()
        }
    }

    override fun onPause() {
        activeBrowserFrame?.pauseBrowser()
        super.onPause()
    }

    override fun onDestroy() {
        activeBrowserFrame = null
        browserFrames.values.toList().forEach { it.destroy() }
        browserFrames.clear()
        super.onDestroy()
    }
}

@Composable
private fun ScrollingTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Color(0xFF78D8FF),
            onPrimary = Color(0xFF001F2A),
            secondary = Color(0xFFFF6B9A),
            background = Color(0xFF070D16),
            surface = Color(0xFF111B29),
            onSurface = Color(0xFFF1F5F9),
        ),
        content = content,
    )
}

@Composable
private fun TikTokApp(activity: MainActivity) {
    val browserFrame = remember(activity) {
        BrowserFrame(activity, activity.initialDestination, activity.doubleRightToggle).also {
            activity.browserFrames[Site.TIKTOK] = it
        }
    }

    DisposableEffect(activity, browserFrame) {
        activity.activeBrowserFrame = browserFrame
        browserFrame.resumeBrowser()
        onDispose {
            if (activity.activeBrowserFrame === browserFrame) activity.activeBrowserFrame = null
            browserFrame.pauseBrowser()
        }
    }

    fun performBackNavigation() {
        when (
            NavigationPolicy.resolveBack(
                isFullscreen = browserFrame.isShowingFullscreenVideo,
                webViewCanGoBack = browserFrame.canGoBack(),
            )
        ) {
            BackAction.HIDE_FULLSCREEN -> browserFrame.hideFullscreenVideo()
            BackAction.GO_BACK -> browserFrame.goBack()
            BackAction.EXIT_APP -> activity.finish()
        }
    }

    BackHandler {
        if (browserFrame.remoteControlsVisible && !browserFrame.isShowingFullscreenVideo) {
            browserFrame.closeRemoteControls()
        } else {
            performBackNavigation()
        }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = Color.Black) {
        androidx.compose.foundation.layout.Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .testTag("browser_surface_tiktok"),
        ) {
            AndroidView(
                factory = { browserFrame },
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("webview_tiktok"),
                update = {},
            )
            browserFrame.loadFailure?.let { failure ->
                BrowserLoadFailureOverlay(
                    failure = failure,
                    onRetry = browserFrame::retry,
                )
            }
            if (browserFrame.externalLinkBlocked) {
                ExternalLinkBlockedOverlay(
                    site = Site.TIKTOK,
                    onContinue = browserFrame::continueInWeb,
                )
            }
            if (browserFrame.googlePlayNoticeVisible) {
                GooglePlayNoticeOverlay(onDismiss = browserFrame::dismissGooglePlayNotice)
            }
            if (browserFrame.remoteControlsVisible) {
                RemoteControlsOverlay(
                    browserFrame = browserFrame,
                    onBack = {
                        browserFrame.closeRemoteControls()
                        performBackNavigation()
                    },
                )
            }
        }
    }
}

@Composable
private fun BrowserLoadFailureOverlay(
    failure: BrowserLoadFailure,
    onRetry: () -> Unit,
) {
    val retryRequester = remember { FocusRequester() }

    androidx.compose.runtime.LaunchedEffect(failure) {
        retryRequester.requestFocus()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(32.dp)
            .testTag("browser_load_failure"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = "Halaman tidak dapat dimuat",
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(16.dp))
        Text(
            text = "Host: ${failure.host}",
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = 18.sp,
            textAlign = TextAlign.Center,
        )
        Text(
            text = "Kode error: ${failure.errorCode}",
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = 18.sp,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(24.dp))
        Button(
            onClick = onRetry,
            modifier = Modifier
                .focusRequester(retryRequester)
                .testTag("browser_retry"),
        ) {
            Text("Coba lagi")
        }
    }
}

@Composable
private fun ExternalLinkBlockedOverlay(
    site: Site,
    onContinue: () -> Unit,
) {
    val continueRequester = remember { FocusRequester() }

    androidx.compose.runtime.LaunchedEffect(site) {
        continueRequester.requestFocus()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(32.dp)
            .testTag("external_link_blocked"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = "Tautan ini mencoba membuka aplikasi lain.",
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(16.dp))
        Text(
            text = "Anda tetap bisa melanjutkan di ${site.title} Web.",
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = 18.sp,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(24.dp))
        Button(
            onClick = onContinue,
            modifier = Modifier
                .focusRequester(continueRequester)
                .testTag("continue_in_web"),
        ) {
            Text("Lanjutkan di ${site.title} Web")
        }
    }
}

@Composable
private fun GooglePlayNoticeOverlay(onDismiss: () -> Unit) {
    val dismissRequester = remember { FocusRequester() }

    androidx.compose.runtime.LaunchedEffect(Unit) {
        dismissRequester.requestFocus()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(32.dp)
            .testTag("google_play_notice"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = "Google Play dibuka di dalam aplikasi",
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(16.dp))
        Text(
            text = "Halaman Play Store dimuat di TikTok Web. Tautan HTTPS lainnya tetap terbuka seperti biasa.",
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = 18.sp,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(24.dp))
        Button(
            onClick = onDismiss,
            modifier = Modifier
                .focusRequester(dismissRequester)
                .testTag("dismiss_google_play_notice"),
        ) {
            Text("Mengerti")
        }
    }
}
