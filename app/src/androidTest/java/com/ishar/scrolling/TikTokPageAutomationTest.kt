package com.ishar.scrolling

import android.os.SystemClock
import android.view.KeyEvent
import android.view.ViewConfiguration
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicReference

@RunWith(AndroidJUnit4::class)
class TikTokPageAutomationTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun sidebarAndSeekBarAreHiddenWhileFeedReflowsAndOtherControlsStayVisible() {
        val frame = composeRule.activity.activeBrowserFrame ?: error("WebView belum aktif")
        loadLocalPage(frame, feedLayoutFixture())

        composeRule.waitUntil(5_000) {
            evaluateJavascript("getComputedStyle(document.getElementById('sidebar')).display === 'none'") == "true"
        }
        assertEquals(
            "true",
            evaluateJavascript(
                """(() => {
                    const feed = document.getElementById('main-content-homepage_hot');
                    const visible = ['toolbar', 'pause', 'speed', 'subtitles', 'volume', 'like',
                        'comments', 'share', 'next', 'progress-slot', 'volume-slider', 'decoy-progress']
                        .every(id => document.getElementById(id).getBoundingClientRect().width > 0);
                    return visible && feed.getBoundingClientRect().width >= 799 &&
                        getComputedStyle(document.getElementById('seek')).display === 'none' &&
                        getComputedStyle(document.getElementById('caption')).display === 'none' &&
                        !document.getElementById('video').muted;
                })()""".trimIndent(),
            ),
        )
    }

    @Test
    fun unknownSidebarStructuresAndNonFlexLayoutsAreNotChanged() {
        val frame = composeRule.activity.activeBrowserFrame ?: error("WebView belum aktif")
        for (html in listOf(
            feedLayoutFixture().replace("display:flex", "display:block"),
            feedLayoutFixture().replace("--DivSideNavContainer", "--DivSideNavContainerExtra"),
            feedLayoutFixture().replace("--DivSideNavPlaceholderContainer", "--DivSideNavPlaceholderContainerExtra"),
            feedLayoutFixture().replace("<main id=", "<aside>unrelated</aside><main id="),
        )) {
            loadLocalPage(frame, html)
            assertEquals(
                "true",
                evaluateJavascript(
                    """getComputedStyle(document.getElementById('sidebar')).display !== 'none' &&
                        !document.querySelector('[data-xvideotv-feed]')""".trimIndent(),
                ),
            )
        }
    }

    @Test
    fun lateFeedStructureIsHandledAndRepeatedAutomationDoesNotDuplicateStyles() {
        val frame = composeRule.activity.activeBrowserFrame ?: error("WebView belum aktif")
        loadLocalPage(frame, feedLayoutFixture().replace("test--BaseBodyContainer", "unrecognized"))
        evaluateJavascript(
            """(() => {
                const old = document.getElementById('layout');
                const replacement = old.cloneNode(true);
                replacement.className = 'newhash--BaseBodyContainer';
                old.replaceWith(replacement);
                window.__xvideotvAudioUnmute();
                return true;
            })()""".trimIndent(),
        )
        composeRule.waitUntil(5_000) {
            evaluateJavascript("document.getElementById('main-content-homepage_hot').dataset.xvideotvFeed === 'expanded'") == "true"
        }
        composeRule.runOnIdle {
            frame.webView.evaluateJavascript(TikTokPageAutomation.KEEP_ACTIVE_VIDEO_UNMUTED, null)
        }
        assertEquals("1", evaluateJavascript("document.querySelectorAll('#__xvideotvFeedLayout').length"))
        evaluateJavascript(
            """(() => {
                const spacer = document.createElement('aside');
                document.getElementById('sidebar').after(spacer);
                return true;
            })()""".trimIndent(),
        )
        composeRule.waitUntil(5_000) {
            evaluateJavascript("document.querySelector('[data-xvideotv-feed]') === null") == "true"
        }
    }

    @Test
    fun layoutClassAndStyleChangesRestoreSidebarUntilStructureIsValidAgain() {
        val frame = composeRule.activity.activeBrowserFrame ?: error("WebView belum aktif")
        loadLocalPage(frame, feedLayoutFixture())
        assertEquals("true", evaluateJavascript("document.querySelector('[data-xvideotv-feed]') !== null"))

        evaluateJavascript("document.getElementById('layout').className = 'changed-layout'")
        composeRule.waitUntil(5_000) {
            evaluateJavascript(
                """getComputedStyle(document.getElementById('sidebar')).display !== 'none' &&
                    !document.querySelector('[data-xvideotv-feed]')""".trimIndent(),
            ) == "true"
        }

        evaluateJavascript(
            """(() => {
                const layout = document.getElementById('layout');
                layout.className = 'newhash--BaseBodyContainer';
                layout.style.display = 'block';
                return true;
            })()""".trimIndent(),
        )
        composeRule.waitUntil(5_000) {
            evaluateJavascript("document.querySelector('[data-xvideotv-feed]') === null") == "true"
        }

        evaluateJavascript("document.getElementById('layout').style.cssText = 'display:flex;flex-direction:column;width:800px'")
        composeRule.waitUntil(5_000) {
            evaluateJavascript("document.querySelector('[data-xvideotv-feed]') === null") == "true"
        }

        evaluateJavascript("document.getElementById('layout').style.flexDirection = 'row'")
        composeRule.waitUntil(5_000) {
            evaluateJavascript("document.querySelector('[data-xvideotv-feed]') !== null") == "true"
        }
    }

    private fun feedLayoutFixture(): String = """
        <html><body style="margin:0">
          <div id="layout" class="test--BaseBodyContainer" style="display:flex;width:800px">
            <div id="sidebar" class="test--DivSideNavPlaceholderContainer" style="width:240px;flex-shrink:0">
              <div class="test--DivSideNavContainer">sidebar</div>
            </div>
            <main id="main-content-homepage_hot" style="width:560px;flex-shrink:0">
              <video id="video" muted style="width:100px;height:100px"></video>
              <div id="caption" data-e2e="video-desc">caption</div>
              <div id="progress-slot"><div id="seek" data-e2e="anchoring-progress-bar">
                <div role="slider" aria-label="Progres video">track</div>
              </div><span>slot retained</span></div>
              <div id="toolbar" role="toolbar">
                <button id="pause">Pause</button><button id="speed">Speed</button>
                <button id="subtitles">Subtitles</button><button id="volume">Volume</button>
                <div id="volume-slider" role="slider" aria-label="Volume">volume track</div>
              </div>
              <button id="like">Like</button><button id="comments">Comments</button>
              <button id="share">Share</button><button id="next">Next</button>
            </main>
          </div>
          <div id="decoy-progress" data-e2e="anchoring-progress-bar">not a feed seek bar</div>
        </body></html>
    """.trimIndent()

    @Test
    fun feedVideoDescriptionsAreHiddenWithoutHidingAccountOrControlsAndApplyToNewVideos() {
        val frame = composeRule.activity.activeBrowserFrame ?: error("WebView belum aktif")
        loadLocalPage(
            frame,
            """
                <html><body>
                  <div id="video-one">
                    <div id="account" data-e2e="browse-username">creator</div>
                    <div id="caption" data-e2e="video-desc">caption satu</div>
                    <button id="like">Like</button>
                  </div>
                  <video id="first" muted style="width:100vw;height:100vh"></video>
                </body></html>
            """.trimIndent(),
        )

        composeRule.waitUntil(5_000) {
            evaluateJavascript(
                """getComputedStyle(document.getElementById('caption')).display === 'none'""",
            ) == "true"
        }
        evaluateJavascript(
            """(() => {
                const nextVideo = document.createElement('div');
                nextVideo.id = 'video-two';
                nextVideo.innerHTML = '<div id="next-caption" data-e2e="browse-video-desc">caption dua</div>';
                document.body.append(nextVideo);
                return true;
            })()""".trimIndent(),
        )

        assertEquals(
            "true",
            evaluateJavascript(
                """(() => {
                    const hidden = ['caption', 'next-caption'].every((id) =>
                        getComputedStyle(document.getElementById(id)).display === 'none'
                    );
                    const visible = ['account', 'like'].every((id) =>
                        getComputedStyle(document.getElementById(id)).display !== 'none'
                    );
                    return hidden && visible;
                })()""".trimIndent(),
            ),
        )
    }

    @Test
    fun activeFeedVideoAndNewlyPlayingVideoAreUnmuted() {
        val frame = composeRule.activity.activeBrowserFrame ?: error("WebView belum aktif")
        loadLocalPage(
            frame,
            """
                <html><body>
                  <video id="first" muted style="width:100px;height:100px"></video>
                </body></html>
            """.trimIndent(),
        )

        assertEquals("false", evaluateJavascript("document.getElementById('first').muted"))
        assertEquals(
            "false",
            evaluateJavascript(
                """(() => {
                    const next = document.createElement('video');
                    next.id = 'next';
                    next.muted = true;
                    next.style.cssText = 'width:100vw;height:100vh';
                    document.body.append(next);
                    next.dispatchEvent(new Event('play'));
                    return next.muted;
                })()""".trimIndent(),
            ),
        )
    }

    @Test
    fun videoAddedToActiveVideoContainerIsUnmuted() {
        val frame = composeRule.activity.activeBrowserFrame ?: error("WebView belum aktif")
        loadLocalPage(
            frame,
            """
                <html><body>
                  <video id="first" muted style="width:10px;height:10px"></video>
                </body></html>
            """.trimIndent(),
        )

        evaluateJavascript(
            """(() => {
                const next = document.createElement('video');
                next.id = 'next';
                next.muted = true;
                next.style.cssText = 'width:100vw;height:100vh';
                document.body.append(next);
                return true;
            })()""".trimIndent(),
        )
        composeRule.waitUntil(5_000) {
            evaluateJavascript("document.getElementById('next').muted") == "false"
        }
    }

    @Test
    fun activeVideoSelectionMeasuresEachCandidateGeometryOnce() {
        val frame = composeRule.activity.activeBrowserFrame ?: error("WebView belum aktif")
        loadLocalPage(
            frame,
            """
                <html><body>
                  <video id="first" muted style="width:100vw;height:100vh"></video>
                  <video id="second" muted style="width:50vw;height:50vh"></video>
                </body></html>
            """.trimIndent(),
        )

        assertEquals(
            "2",
            evaluateJavascript(
                """(() => {
                    const original = Element.prototype.getBoundingClientRect;
                    let measurements = 0;
                    Element.prototype.getBoundingClientRect = function() {
                        if (this instanceof HTMLVideoElement) measurements++;
                        return original.call(this);
                    };
                    try {
                        window.__xvideotvAudioUnmute();
                    } finally {
                        Element.prototype.getBoundingClientRect = original;
                    }
                    return measurements;
                })()""".trimIndent(),
            ),
        )
    }

    @Test
    fun remoteLongPressShortcutsReachLikeAndCommentsThroughActivityDispatch() {
        val frame = composeRule.activity.activeBrowserFrame ?: error("WebView belum aktif")
        loadLocalPage(
            frame,
            """
                <html><body>
                  <button id="like" aria-label="Like video" onclick="this.dataset.count = '1'">Like</button>
                  <button id="comments" aria-label="Comments" onclick="this.dataset.count = '1'">Comments</button>
                </body></html>
            """.trimIndent(),
        )

        val longPressTimeout = ViewConfiguration.getLongPressTimeout().toLong()
        val leftDownTime = SystemClock.uptimeMillis()
        val rightDownTime = leftDownTime + longPressTimeout + 3L
        composeRule.runOnIdle {
            val activity = composeRule.activity
            assertTrue(
                activity.dispatchKeyEvent(
                    KeyEvent(leftDownTime, leftDownTime, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, 0),
                ),
            )
            assertTrue(
                activity.dispatchKeyEvent(
                    KeyEvent(
                        leftDownTime,
                        leftDownTime + longPressTimeout + 1L,
                        KeyEvent.ACTION_DOWN,
                        KeyEvent.KEYCODE_DPAD_LEFT,
                        1,
                    ),
                ),
            )
            assertTrue(
                activity.dispatchKeyEvent(
                    KeyEvent(
                        leftDownTime,
                        leftDownTime + longPressTimeout + 2L,
                        KeyEvent.ACTION_UP,
                        KeyEvent.KEYCODE_DPAD_LEFT,
                        0,
                    ),
                ),
            )
            assertTrue(
                activity.dispatchKeyEvent(
                    KeyEvent(rightDownTime, rightDownTime, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT, 0),
                ),
            )
            assertTrue(
                activity.dispatchKeyEvent(
                    KeyEvent(
                        rightDownTime,
                        rightDownTime + longPressTimeout + 1L,
                        KeyEvent.ACTION_UP,
                        KeyEvent.KEYCODE_DPAD_RIGHT,
                        0,
                    ),
                ),
            )
        }

        assertEquals(
            "1:1",
            evaluateJavascript(
                """(() => [
                    document.getElementById('like').dataset.count,
                    document.getElementById('comments').dataset.count
                ].join(':'))()""".trimIndent(),
            ).removeSurrounding("\""),
        )
    }

    @Test
    fun shortcutsClickVisiblePublicLikeAndCommentsLabels() {
        val frame = composeRule.activity.activeBrowserFrame ?: error("WebView belum aktif")
        loadLocalPage(
            frame,
            """
                <html><body>
                  <button id="like" aria-label="Like video" onclick="this.dataset.count = '1'">Like</button>
                  <button id="comments" aria-label="Comments" onclick="this.dataset.count = '1'">Comments</button>
                  <button id="already-liked" aria-label="Unlike video" onclick="this.dataset.count = '1'">Unlike</button>
                </body></html>
            """.trimIndent(),
        )

        composeRule.runOnIdle {
            frame.likeCurrentVideo()
            frame.openComments()
        }
        assertEquals(
            "1:1:null",
            evaluateJavascript(
                """(() => [
                    document.getElementById('like').dataset.count,
                    document.getElementById('comments').dataset.count,
                    document.getElementById('already-liked').dataset.count || null
                ].join(':'))()""".trimIndent(),
            ).removeSurrounding("\""),
        )
    }

    private fun loadLocalPage(frame: BrowserFrame, html: String) {
        composeRule.runOnIdle {
            frame.webView.loadDataWithBaseURL(
                "https://www.tiktok.com/",
                html,
                "text/html",
                "UTF-8",
                null,
            )
        }
        composeRule.waitUntil(10_000) { frame.webView.progress == 100 }
        composeRule.waitForIdle()
    }

    private fun evaluateJavascript(script: String): String {
        val result = AtomicReference<String?>(null)
        val frame = composeRule.activity.activeBrowserFrame ?: error("WebView belum aktif")
        composeRule.runOnIdle {
            frame.webView.evaluateJavascript(script) { value -> result.set(value) }
        }
        composeRule.waitUntil(5_000) { result.get() != null }
        return result.get() ?: error("JavaScript evaluation tidak menghasilkan nilai")
    }
}
