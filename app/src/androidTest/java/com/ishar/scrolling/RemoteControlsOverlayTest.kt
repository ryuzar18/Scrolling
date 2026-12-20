package com.ishar.scrolling

import android.os.SystemClock
import android.view.KeyEvent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RemoteControlsOverlayTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun menuOpensControlsAndClosingThemRestoresWebViewFocus() {
        val browserFrame = composeRule.activity.activeBrowserFrame ?: error("WebView belum aktif")

        pressMenuKey()
        composeRule.onNodeWithTag("remote_controls_overlay").assertIsDisplayed()
        composeRule.onNodeWithTag("remote_pointer_toggle").assertIsDisplayed().assertIsFocused()

        pressMenuKey()
        composeRule.waitUntil(5_000) { !browserFrame.remoteControlsVisible }
        composeRule.waitUntil(5_000) { browserFrame.webView.hasFocus() }
    }

    @Test
    fun pointerToggleRemainsMappedAtTheActivityEvenAfterWebFocusChanges() {
        val browserFrame = composeRule.activity.activeBrowserFrame ?: error("WebView belum aktif")
        pressLongOk()
        composeRule.runOnIdle {
            assertTrue(browserFrame.virtualPointerEnabled)
            assertFalse(browserFrame.remoteControlsVisible)
            browserFrame.webView.clearFocus()
            assertTrue(
                composeRule.activity.dispatchKeyEvent(
                    KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT),
                ),
            )
            assertTrue(browserFrame.webView.hasFocus())
        }
    }

    @Test
    fun longPressOkTogglesPointerOnAndOffWithoutOpeningThePanel() {
        val browserFrame = composeRule.activity.activeBrowserFrame ?: error("WebView belum aktif")

        pressLongOk()
        composeRule.runOnIdle {
            assertTrue(browserFrame.virtualPointerEnabled)
            assertFalse(browserFrame.remoteControlsVisible)
        }

        pressLongOk()
        composeRule.runOnIdle {
            assertFalse(browserFrame.virtualPointerEnabled)
            assertFalse(browserFrame.remoteControlsVisible)
        }
    }

    private fun pressMenuKey() {
        composeRule.runOnIdle {
            composeRule.activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MENU))
            composeRule.activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MENU))
        }
        composeRule.waitForIdle()
    }

    private fun pressLongOk() {
        val downTime = SystemClock.uptimeMillis()
        composeRule.runOnIdle {
            assertTrue(
                composeRule.activity.dispatchKeyEvent(
                    KeyEvent(downTime, downTime, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER, 0),
                ),
            )
            assertTrue(
                composeRule.activity.dispatchKeyEvent(
                    KeyEvent(downTime, downTime + 1, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER, 1),
                ),
            )
            assertTrue(
                composeRule.activity.dispatchKeyEvent(
                    KeyEvent(downTime, downTime + 2, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER, 0),
                ),
            )
        }
        composeRule.waitForIdle()
    }
}
