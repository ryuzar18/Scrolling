package com.ishar.scrolling

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.ui.PlayerView

// Native video (1.0.16): one ExoPlayer (Media3, not mpv) reused across
// feed items, fullscreen over the WebView. The feed stays a WebView:
// the page only hands over the active video's direct URL(s) through
// the JS bridge, and the page player stays the fallback (pageOnly)
// whenever native playback cannot start.

// Stream fallback (pola Nuvio STREAM_FALLBACK): up to 3 candidate
// sources, 15 s per attempt, position kept across attempts. A second
// round (after the player is recreated) is allowed once; after that
// the caller falls back to the page player for this item.
internal class StreamFallback(candidates: List<String>) {
    val candidates: List<String> = candidates
        .map { it.trim() }
        .filter { it.startsWith("https://") }
        .distinct()
        .take(MAX_CANDIDATES)

    // Rounds started so far (1 = the first pass). A retry round only
    // starts through retryRound(), which is the recreate-player path.
    var roundsUsed: Int = 1
        private set
    var attemptIndex: Int = 0
        private set

    val currentCandidate: String?
        get() = candidates.getOrNull(attemptIndex)

    val isEmpty: Boolean
        get() = candidates.isEmpty()

    // True when another candidate remains in this round.
    fun advance(): Boolean {
        if (attemptIndex + 1 < candidates.size) {
            attemptIndex++
            return true
        }
        return false
    }

    fun canRetryRound(): Boolean = roundsUsed < MAX_ROUNDS

    // Start the one retry round from the first candidate again.
    // Returns false when no retry round is left.
    fun retryRound(): Boolean {
        if (!canRetryRound()) return false
        roundsUsed++
        attemptIndex = 0
        return true
    }

    companion object {
        const val MAX_CANDIDATES = 3
        // 1.0.19: 15 s -> 8 s per attempt. A hanging stream no longer
        // holds a black fullscreen for up to 45 s; a failed attempt
        // falls back to the page player sooner instead.
        const val ATTEMPT_TIMEOUT_MILLIS = 8_000L
        const val MAX_ROUNDS = 2
    }
}

internal data class NativeVideoSession(val src: String, val positionMs: Long)

// Last-known video position, persisted so a dead WebView process (or
// a renderer crash) can resume where the user was after the reload.
// Written by the JS bridge reports; only the :webview process touches it.
internal class NativeVideoSessionStore(context: Context) {
    private val prefs = context.getSharedPreferences(
        "scrolling_native_session",
        Context.MODE_PRIVATE,
    )

    fun save(src: String, positionMs: Long) {
        prefs.edit()
            .putString(KEY_SRC, src)
            .putLong(KEY_POSITION_MS, positionMs)
            .apply()
    }

    fun load(): NativeVideoSession? {
        val src = prefs.getString(KEY_SRC, null).orEmpty()
        if (src.isBlank()) return null
        return NativeVideoSession(src, prefs.getLong(KEY_POSITION_MS, 0L))
    }

    fun clear() {
        prefs.edit().clear().apply()
    }

    private companion object {
        const val KEY_SRC = "src"
        const val KEY_POSITION_MS = "position_ms"
    }
}

internal class NativeVideoPlayer(
    context: Context,
    private val userAgent: String,
    private val listener: Listener,
) {
    interface Listener {
        fun onReady()
        fun onEnded()
        fun onFailed(positionMs: Long)
    }

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private var playerView: PlayerView? = null
    private var player: ExoPlayer? = null
    private var fallback: StreamFallback? = null
    private var savedPositionMs: Long = 0L
    private var attemptSettled: Boolean = false
    private var wasPlayingWhenPaused: Boolean = false
    private var released: Boolean = false

    private val timeoutRunnable = Runnable {
        if (!attemptSettled) onAttemptFailed()
    }

    private val playerListener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            when (playbackState) {
                Player.STATE_READY -> {
                    if (!attemptSettled) {
                        attemptSettled = true
                        mainHandler.removeCallbacks(timeoutRunnable)
                        listener.onReady()
                    }
                }
                Player.STATE_ENDED -> listener.onEnded()
                else -> Unit
            }
        }

        override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
            if (!attemptSettled) onAttemptFailed()
        }
    }

    fun attachToPlayerView(view: PlayerView) {
        playerView = view
        view.player = player
    }

    val isPlaying: Boolean
        get() = player?.isPlaying == true

    fun currentPositionMs(): Long = player?.currentPosition ?: savedPositionMs

    fun canRetryRound(): Boolean = fallback?.canRetryRound() == true

    // One player, reused across items: a new item only swaps the media.
    fun play(candidates: List<String>, positionMs: Long) {
        if (released) return
        fallback = StreamFallback(candidates)
        savedPositionMs = positionMs
        ensurePlayer()
        startCurrentCandidate()
    }

    // Retry = recreate the player, then replay the same candidates from
    // the saved position. Returns false when no retry round is left.
    fun retryFromRecreate(): Boolean {
        if (released) return false
        val current = fallback ?: return false
        if (!current.retryRound()) return false
        // Keep the last real position: a player that never started
        // reports 0, which must not overwrite where playback began.
        val positionNow = currentPositionMs()
        if (positionNow > 0L) savedPositionMs = positionNow
        recreatePlayer()
        startCurrentCandidate()
        return true
    }

    fun pause() {
        val current = player ?: return
        wasPlayingWhenPaused = current.isPlaying
        savedPositionMs = current.currentPosition
        current.pause()
    }

    fun resume() {
        val current = player ?: return
        if (wasPlayingWhenPaused) current.play()
    }

    fun togglePlayback() {
        val current = player ?: return
        if (current.isPlaying) {
            savedPositionMs = current.currentPosition
            current.pause()
        } else {
            current.play()
        }
    }

    fun stop() {
        mainHandler.removeCallbacks(timeoutRunnable)
        savedPositionMs = currentPositionMs()
        player?.stop()
    }

    fun release() {
        if (released) return
        released = true
        mainHandler.removeCallbacks(timeoutRunnable)
        playerView?.player = null
        playerView = null
        releasePlayer()
    }

    private fun ensurePlayer() {
        if (player == null) buildPlayer()
    }

    private fun recreatePlayer() {
        releasePlayer()
        buildPlayer()
    }

    private fun releasePlayer() {
        mainHandler.removeCallbacks(timeoutRunnable)
        player?.removeListener(playerListener)
        player?.release()
        player = null
    }

    private fun buildPlayer() {
        // Hardware decoders only: no software fallback, no extension
        // (FFmpeg) renderers. If the TV has no hardware decoder for a
        // stream, playback fails into the page fallback instead of
        // stuttering through software decode.
        val renderersFactory = DefaultRenderersFactory(appContext).apply {
            setEnableDecoderFallback(false)
            setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_OFF)
        }
        // Safe cap (no TV probe exists to read): H.264 1080p. Anything
        // larger falls back to a lower track, never to a bigger decode.
        val trackSelector = DefaultTrackSelector(appContext).apply {
            setParameters(buildUponParameters().setMaxVideoSize(1920, 1080).build())
        }
        val httpFactory = DefaultHttpDataSource.Factory()
            .setUserAgent(userAgent)
            .setDefaultRequestProperties(
                mapOf("Referer" to "https://www.tiktok.com/"),
            )
        val mediaSourceFactory = DefaultMediaSourceFactory(appContext)
            .setDataSourceFactory(httpFactory)
        player = ExoPlayer.Builder(appContext, renderersFactory)
            .setMediaSourceFactory(mediaSourceFactory)
            .setTrackSelector(trackSelector)
            .build()
            .also {
                it.addListener(playerListener)
                playerView?.player = it
            }
    }

    private fun startCurrentCandidate() {
        val current = fallback ?: return
        val url = current.currentCandidate
        val currentPlayer = player
        if (url == null || currentPlayer == null) {
            listener.onFailed(savedPositionMs)
            return
        }
        attemptSettled = false
        currentPlayer.setMediaItem(MediaItem.fromUri(url))
        currentPlayer.prepare()
        currentPlayer.seekTo(savedPositionMs)
        currentPlayer.play()
        mainHandler.removeCallbacks(timeoutRunnable)
        mainHandler.postDelayed(
            timeoutRunnable,
            StreamFallback.ATTEMPT_TIMEOUT_MILLIS,
        )
    }

    private fun onAttemptFailed() {
        attemptSettled = true
        mainHandler.removeCallbacks(timeoutRunnable)
        // Same guard as retryFromRecreate: a failed start reports 0.
        val positionNow = currentPositionMs()
        if (positionNow > 0L) savedPositionMs = positionNow
        val current = fallback
        if (current != null && current.advance()) {
            startCurrentCandidate()
            return
        }
        listener.onFailed(savedPositionMs)
    }
}
