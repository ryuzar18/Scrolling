package com.ishar.scrolling

import android.view.KeyEvent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MainActivityTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun launcherLabelIsScrolling() {
        assertEquals("Scrolling", composeRule.activity.getString(R.string.app_name))
    }

    @Test
    fun appStartsDirectlyOnTheTikTokForYouFeed() {
        // 1.0.19: grid dihapus — aplikasi langsung buka feed.
        composeRule.onNodeWithTag("webview_tiktok").assertIsDisplayed()
        composeRule.waitUntil(5_000) {
            composeRule.activity.browserFrames[Site.TIKTOK]?.currentDestination ==
                BrowserDestination.TIKTOK_FOR_YOU
        }
        composeRule.runOnIdle {
            assertEquals("https://www.tiktok.com/", BrowserDestination.TIKTOK_FOR_YOU.url)
            assertTrue(composeRule.activity.activeBrowserFrame?.webView != null)
        }
    }

    @Test
    fun nextRemoteKeyRestoresWebViewFocusIfAndroidFocusWasLost() {
        val browserFrame = composeRule.activity.activeBrowserFrame ?: error("WebView belum aktif")
        composeRule.runOnIdle {
            browserFrame.webView.loadDataWithBaseURL(
                "https://www.tiktok.com/",
                "<html><body><button id='next'>Next video</button></body></html>",
                "text/html",
                "UTF-8",
                null,
            )
        }
        composeRule.waitUntil(5_000) {
            browserFrame.webView.progress == 100 && browserFrame.loadFailure == null
        }

        composeRule.runOnIdle {
            browserFrame.webView.clearFocus()
            assertFalse(browserFrame.webView.hasFocus())
            composeRule.activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT))
            assertTrue(browserFrame.webView.hasFocus())
        }
    }

    @Test
    fun blockedExternalLinkCanContinueInWebAndRestoresWebViewFocus() {
        val browserFrame = composeRule.activity.activeBrowserFrame ?: error("WebView belum aktif")
        composeRule.runOnIdle {
            browserFrame.webView.loadDataWithBaseURL(
                "https://www.tiktok.com/",
                "<html><body><a id='blocked' href='snssdk1128://aweme/detail/123'>Open app</a></body></html>",
                "text/html",
                "UTF-8",
                null,
            )
        }
        composeRule.waitUntil(5_000) {
            browserFrame.webView.progress == 100 && browserFrame.loadFailure == null
        }
        composeRule.runOnIdle {
            browserFrame.webView.evaluateJavascript("document.getElementById('blocked').click();", null)
        }
        composeRule.waitUntil(5_000) { browserFrame.externalLinkBlocked }
        composeRule.onNodeWithTag("continue_in_web").assertIsDisplayed()
        composeRule.onNodeWithTag("continue_in_web").performClick()
        composeRule.runOnIdle {
            assertFalse(browserFrame.externalLinkBlocked)
            assertTrue(browserFrame.webView.hasFocus())
        }
    }
}
