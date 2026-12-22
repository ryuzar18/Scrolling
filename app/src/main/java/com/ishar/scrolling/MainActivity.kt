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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import java.io.File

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
    private var pendingNativeOkDown: Boolean = false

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

        // Native video (1.0.16): while ExoPlayer owns the screen, OK
        // toggles its playback. A long-press still falls through to
        // the pointer toggle in the gesture block below.
        if (event.action == KeyEvent.ACTION_UP && pendingNativeOkDown) {
            pendingNativeOkDown = false
            return true
        }
        if (frame?.isNativeVideoActive == true &&
            (event.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || event.keyCode == KeyEvent.KEYCODE_ENTER)
        ) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0 && !event.isLongPress) {
                pendingNativeOkDown = true
                frame.toggleNativePlayback()
                return true
            }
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

    // Update dalam aplikasi (1.0.18, Fase 4 item 3): cek sekali saat
    // start, bukan di mode aman. Jaringan di thread background; gagal
    // = diam (tidak ada overlay). Instal hanya lewat tombol + prompt
    // sistem — tidak pernah auto-install.
    var updateUi by remember { mutableStateOf<UpdateUiState>(UpdateUiState.Idle) }
    LaunchedEffect(activity) {
        if (browserFrame.safeMode) return@LaunchedEffect
        updateUi = UpdateUiState.Checking
        Thread {
            val current = runCatching {
                @Suppress("DEPRECATION")
                val info = activity.packageManager.getPackageInfo(activity.packageName, 0)
                info.versionName
            }.getOrNull().orEmpty()
            val info = AppUpdateChecker.fetchLatest()
            activity.runOnUiThread {
                updateUi = if (info != null && current.isNotEmpty() &&
                    AppVersion.isNewer(info.version, current)
                ) {
                    UpdateUiState.Available(info)
                } else {
                    UpdateUiState.Idle
                }
            }
        }.apply { isDaemon = true }.start()
    }

    fun startUpdateDownload(info: ReleaseInfo) {
        updateUi = UpdateUiState.Downloading(info.version)
        Thread {
            val apk = AppUpdateChecker.selectApk(info)
            var result: UpdateUiState = UpdateUiState.Failed("APK tidak ditemukan di rilis.")
            if (apk != null) {
                val checksumAsset = AppUpdateChecker.selectChecksumAsset(info, apk.name)
                val expected = checksumAsset?.let {
                    HttpFetch.getText(it.downloadUrl)?.let(AppUpdateChecker::parseChecksumFile)
                }
                if (expected != null) {
                    val dir = File(activity.cacheDir, "updates").apply { mkdirs() }
                    val dest = File(dir, apk.name)
                    val ok = AppUpdateChecker.downloadAndVerify(apk.downloadUrl, expected, dest)
                    result = if (ok) UpdateUiState.ReadyToInstall(info.version, dest)
                    else UpdateUiState.Failed("Checksum SHA-256 tidak cocok — file dihapus.")
                } else {
                    result = UpdateUiState.Failed("Checksum tidak ditemukan di rilis.")
                }
            }
            val finalResult = result
            activity.runOnUiThread { updateUi = finalResult }
        }.apply { isDaemon = true }.start()
    }

    fun installUpdate(file: File) {
        val intent = AppUpdateChecker.installIntent(activity, file)
        if (intent == null) {
            updateUi = UpdateUiState.Failed("Tidak bisa menyiapkan instalasi.")
            return
        }
        runCatching { activity.startActivity(intent) }
            .onFailure { updateUi = UpdateUiState.Failed("Instalasi tidak bisa dibuka.") }
            .onSuccess { updateUi = UpdateUiState.Idle }
    }

    fun performBackNavigation() {
        // Back exits the native player first; the page keeps its place.
        if (browserFrame.isNativeVideoActive) {
            browserFrame.exitNativeVideo()
            return
        }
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
            // Mode aman punya overlay sendiri (di bawah): jangan
            // tumpuk kartu fullscreen lain di atasnya.
            if (!browserFrame.safeMode) {
                browserFrame.loadFailure?.let { failure ->
                    BrowserLoadFailureOverlay(
                        failure = failure,
                        onRetry = browserFrame::retry,
                    )
                }
            }
            // Never stack over the load-failure overlay: one fullscreen
            // card at a time, or focus has nowhere to go.
            if (!browserFrame.safeMode && browserFrame.nativeVideoError != null && browserFrame.loadFailure == null) {
                NativeVideoErrorOverlay(
                    retryAvailable = browserFrame.nativeRetryAvailable,
                    onRetry = browserFrame::retryNativeVideo,
                    onDismiss = browserFrame::dismissNativeVideoError,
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
            if (browserFrame.safeMode) {
                SafeModeOverlay(
                    onRetry = browserFrame::retry,
                    onExitSafeMode = browserFrame::exitSafeMode,
                )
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
            if (!browserFrame.safeMode &&
                updateUi !is UpdateUiState.Idle && updateUi !is UpdateUiState.Checking
            ) {
                AppUpdateOverlay(
                    state = updateUi,
                    onDownload = { info -> startUpdateDownload(info) },
                    onInstall = { file -> installUpdate(file) },
                    onDismiss = { updateUi = UpdateUiState.Idle },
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
private fun NativeVideoErrorOverlay(
    retryAvailable: Boolean,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
) {
    val retryRequester = remember { FocusRequester() }

    androidx.compose.runtime.LaunchedEffect(Unit) {
        retryRequester.requestFocus()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(32.dp)
            .testTag("native_video_error"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = "Video native gagal",
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(16.dp))
        Text(
            text = "Video tetap jalan di halaman.",
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = 18.sp,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(24.dp))
        if (retryAvailable) {
            Button(
                onClick = onRetry,
                modifier = Modifier
                    .focusRequester(retryRequester)
                    .testTag("native_video_retry"),
            ) {
                Text("Coba lagi")
            }
            Spacer(Modifier.height(16.dp))
        }
        Button(
            onClick = onDismiss,
            modifier = Modifier
                .then(
                    if (!retryAvailable) Modifier.focusRequester(retryRequester)
                    else Modifier,
                )
                .testTag("native_video_stay_in_page"),
        ) {
            Text("Tetap di halaman")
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

@Composable
private fun SafeModeOverlay(
    onRetry: () -> Unit,
    onExitSafeMode: () -> Unit,
) {
    val retryRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        retryRequester.requestFocus()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(32.dp)
            .testTag("safe_mode"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = "Mode aman aktif",
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(16.dp))
        Text(
            text = "Aplikasi crash berulang, jadi player native dan otomasi halaman dimatikan. Halaman tetap bisa dibuka seperti biasa.",
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = 18.sp,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(24.dp))
        Button(
            onClick = onRetry,
            modifier = Modifier
                .focusRequester(retryRequester)
                .testTag("safe_mode_retry"),
        ) {
            Text("Coba lagi")
        }
        Spacer(Modifier.height(16.dp))
        Button(
            onClick = onExitSafeMode,
            modifier = Modifier.testTag("safe_mode_exit"),
        ) {
            Text("Kembali ke mode normal")
        }
    }
}

internal sealed interface UpdateUiState {
    data object Idle : UpdateUiState
    data object Checking : UpdateUiState
    data class Available(val info: ReleaseInfo) : UpdateUiState
    data class Downloading(val version: String) : UpdateUiState
    data class ReadyToInstall(val version: String, val file: File) : UpdateUiState
    data class Failed(val message: String) : UpdateUiState
}

@Composable
private fun AppUpdateOverlay(
    state: UpdateUiState,
    onDownload: (ReleaseInfo) -> Unit,
    onInstall: (File) -> Unit,
    onDismiss: () -> Unit,
) {
    val primaryRequester = remember { FocusRequester() }

    LaunchedEffect(state) {
        primaryRequester.requestFocus()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(32.dp)
            .testTag("app_update"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        when (state) {
            is UpdateUiState.Available -> {
                Text(
                    text = "Versi baru ${state.info.version} tersedia",
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(16.dp))
                Text(
                    text = "Diunduh dari GitHub Releases Scrolling dan dicek SHA-256 sebelum dipasang.",
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 18.sp,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(24.dp))
                Button(
                    onClick = { onDownload(state.info) },
                    modifier = Modifier
                        .focusRequester(primaryRequester)
                        .testTag("update_download"),
                ) {
                    Text("Unduh")
                }
                Spacer(Modifier.height(16.dp))
                Button(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("update_later"),
                ) {
                    Text("Nanti")
                }
            }

            is UpdateUiState.Downloading -> {
                Text(
                    text = "Mengunduh versi ${state.version}…",
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(16.dp))
                Text(
                    text = "Tunggu sebentar, jangan tutup aplikasi.",
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 18.sp,
                    textAlign = TextAlign.Center,
                )
            }

            is UpdateUiState.ReadyToInstall -> {
                Text(
                    text = "Versi ${state.version} siap dipasang",
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(16.dp))
                Text(
                    text = "SHA-256 cocok dengan checksum di rilis.",
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 18.sp,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(24.dp))
                Button(
                    onClick = { onInstall(state.file) },
                    modifier = Modifier
                        .focusRequester(primaryRequester)
                        .testTag("update_install"),
                ) {
                    Text("Pasang sekarang")
                }
                Spacer(Modifier.height(16.dp))
                Button(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("update_later"),
                ) {
                    Text("Nanti")
                }
            }

            is UpdateUiState.Failed -> {
                Text(
                    text = "Update gagal",
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(16.dp))
                Text(
                    text = state.message,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 18.sp,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(24.dp))
                Button(
                    onClick = onDismiss,
                    modifier = Modifier
                        .focusRequester(primaryRequester)
                        .testTag("update_close"),
                ) {
                    Text("Tutup")
                }
            }

            UpdateUiState.Idle, UpdateUiState.Checking -> Unit
        }
    }
}
