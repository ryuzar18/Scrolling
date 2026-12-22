package com.ishar.scrolling

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowserRemotePolicyTest {
    @Test
    fun menuKeyTogglesControlsWhileOtherKeysPassThroughWhenPointerIsOff() {
        assertEquals(
            BrowserRemoteAction.TOGGLE_CONTROLS,
            remoteAction(KeyEvent.KEYCODE_MENU),
        )
        assertNull(remoteAction(KeyEvent.KEYCODE_DPAD_UP))
        assertNull(remoteAction(KeyEvent.KEYCODE_DPAD_DOWN))
        assertNull(remoteAction(KeyEvent.KEYCODE_DPAD_LEFT))
        assertNull(remoteAction(KeyEvent.KEYCODE_DPAD_RIGHT))
        assertNull(remoteAction(KeyEvent.KEYCODE_DPAD_CENTER))
    }

    @Test
    fun directionalAndSelectKeysMapToTheVirtualPointerOnlyWhenItIsEnabled() {
        assertEquals(BrowserRemoteAction.POINTER_UP, remoteAction(KeyEvent.KEYCODE_DPAD_UP, pointerEnabled = true))
        assertEquals(BrowserRemoteAction.POINTER_DOWN, remoteAction(KeyEvent.KEYCODE_DPAD_DOWN, pointerEnabled = true))
        assertEquals(BrowserRemoteAction.POINTER_LEFT, remoteAction(KeyEvent.KEYCODE_DPAD_LEFT, pointerEnabled = true))
        assertEquals(BrowserRemoteAction.POINTER_RIGHT, remoteAction(KeyEvent.KEYCODE_DPAD_RIGHT, pointerEnabled = true))
        assertEquals(BrowserRemoteAction.POINTER_CLICK, remoteAction(KeyEvent.KEYCODE_DPAD_CENTER, pointerEnabled = true))
        assertEquals(BrowserRemoteAction.POINTER_CLICK, remoteAction(KeyEvent.KEYCODE_ENTER, pointerEnabled = true))
    }

    @Test
    fun controlsPanelKeepsDirectionKeysForComposeControls() {
        assertNull(remoteAction(KeyEvent.KEYCODE_DPAD_RIGHT, pointerEnabled = true, controlsVisible = true))
        assertEquals(
            BrowserRemoteAction.TOGGLE_CONTROLS,
            remoteAction(KeyEvent.KEYCODE_MENU, pointerEnabled = true, controlsVisible = true),
        )
    }

    @Test
    fun horizontalPointerStepIsTwentyDpAndVerticalStepRemainsThirtySixDp() {
        val start = PointerPosition(x = 100f, y = 100f)

        assertEquals(
            PointerPosition(x = 150f, y = 100f),
            VirtualPointerMotion.move(
                x = start.x,
                y = start.y,
                action = BrowserRemoteAction.POINTER_RIGHT,
                width = 1_000,
                height = 1_000,
                density = 2.5f,
            ),
        )
        assertEquals(
            PointerPosition(x = 50f, y = 100f),
            VirtualPointerMotion.move(
                x = start.x,
                y = start.y,
                action = BrowserRemoteAction.POINTER_LEFT,
                width = 1_000,
                height = 1_000,
                density = 2.5f,
            ),
        )
        assertEquals(
            PointerPosition(x = 100f, y = 190f),
            VirtualPointerMotion.move(
                x = start.x,
                y = start.y,
                action = BrowserRemoteAction.POINTER_DOWN,
                width = 1_000,
                height = 1_000,
                density = 2.5f,
            ),
        )
    }

    @Test
    fun pointerMotionStaysWithinScreenBounds() {
        assertEquals(
            PointerPosition(x = 99f, y = 5f),
            VirtualPointerMotion.move(
                x = 99f,
                y = 5f,
                action = BrowserRemoteAction.POINTER_RIGHT,
                width = 100,
                height = 100,
                density = 1f,
            ),
        )
        assertEquals(
            PointerPosition(x = 99f, y = 0f),
            VirtualPointerMotion.move(
                x = 99f,
                y = 5f,
                action = BrowserRemoteAction.POINTER_UP,
                width = 100,
                height = 100,
                density = 1f,
            ),
        )
    }

    @Test
    fun shortOkReplaysNativeActivationWhenPointerIsOff() {
        val gesture = TvOkKeyGesture()

        assertEquals(TvOkKeyAction.BUFFER_DOWN, okAction(gesture, KeyEvent.ACTION_DOWN))
        assertEquals(TvOkKeyAction.REPLAY_NATIVE, okAction(gesture, KeyEvent.ACTION_UP))
    }

    @Test
    fun shortOkClicksThePointerWhenPointerIsOn() {
        val gesture = TvOkKeyGesture()

        assertEquals(TvOkKeyAction.BUFFER_DOWN, okAction(gesture, KeyEvent.ACTION_DOWN))
        assertEquals(
            TvOkKeyAction.POINTER_CLICK,
            okAction(gesture, KeyEvent.ACTION_UP, pointerEnabled = true),
        )
    }

    @Test
    fun longPressOkTogglesPointerAndConsumesTheRelease() {
        listOf(false, true).forEach { pointerEnabled ->
            val gesture = TvOkKeyGesture()

            assertEquals(
                TvOkKeyAction.BUFFER_DOWN,
                okAction(gesture, KeyEvent.ACTION_DOWN, pointerEnabled = pointerEnabled),
            )
            assertEquals(
                TvOkKeyAction.TOGGLE_POINTER,
                okAction(gesture, KeyEvent.ACTION_DOWN, repeatCount = 1, pointerEnabled = pointerEnabled),
            )
            assertEquals(
                TvOkKeyAction.CONSUME,
                okAction(gesture, KeyEvent.ACTION_UP, pointerEnabled = !pointerEnabled),
            )
        }
    }

    @Test
    fun okIsNotBufferedWhenTheTvGestureIsDisabled() {
        val gesture = TvOkKeyGesture()

        assertEquals(
            TvOkKeyAction.PASS_THROUGH,
            okAction(gesture, KeyEvent.ACTION_DOWN, captureEnabled = false),
        )
        assertEquals(
            TvOkKeyAction.PASS_THROUGH,
            okAction(gesture, KeyEvent.ACTION_UP, captureEnabled = false),
        )
    }

    @Test
    fun shortLeftAndRightPressesAreReplayedToTheSite() {
        val leftGesture = TvDirectionalKeyGesture()
        assertEquals(
            TvDirectionalKeyAction.BUFFER_DOWN,
            directionalAction(leftGesture, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_LEFT),
        )
        assertEquals(
            TvDirectionalKeyAction.REPLAY_NATIVE,
            directionalAction(
                leftGesture,
                KeyEvent.ACTION_UP,
                KeyEvent.KEYCODE_DPAD_LEFT,
                holdDurationMillis = 499L,
            ),
        )

        // A short Right press is plain navigation too: buffered, then
        // replayed to the page exactly like Left (1.0.8).
        val rightGesture = TvDirectionalKeyGesture()
        assertEquals(
            TvDirectionalKeyAction.BUFFER_DOWN,
            directionalAction(rightGesture, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT),
        )
        assertEquals(
            TvDirectionalKeyAction.REPLAY_NATIVE,
            directionalAction(
                rightGesture,
                KeyEvent.ACTION_UP,
                KeyEvent.KEYCODE_DPAD_RIGHT,
                holdDurationMillis = 499L,
            ),
        )
    }

    @Test
    fun doubleRightPointerToggleFiresOnlyInsideTheWindow() {
        val toggle = DoubleRightPointerToggle()

        // First tap arms, does not fire.
        assertFalse(toggle.onShortPress(1_000L))
        // Second tap inside 2 s fires.
        assertTrue(toggle.onShortPress(1_500L))
        // A third tap starts a new pair.
        assertFalse(toggle.onShortPress(1_900L))
        // Too late: after the window it arms again instead of firing.
        assertFalse(toggle.onShortPress(4_000L))
        assertTrue(toggle.onShortPress(4_500L))
    }

    @Test
    fun doubleRightPointerToggleIgnoresBurstNoiseAndResets() {
        val toggle = DoubleRightPointerToggle()

        assertFalse(toggle.onShortPress(1_000L))
        // 200 ms later: burst noise from a held key, not a second tap.
        assertFalse(toggle.onShortPress(1_200L))
        // The burst reset the tracker, so this tap arms a new pair.
        assertFalse(toggle.onShortPress(1_800L))
        assertTrue(toggle.onShortPress(2_300L))
        toggle.reset()
        assertFalse(toggle.onShortPress(3_000L))
    }

    @Test
    fun doubleShortRightTogglesPointerWhileSingleRightReplays() {
        val gesture = TvDirectionalKeyGesture()

        // First short Right: plain navigation, replayed instantly.
        assertEquals(
            TvDirectionalKeyAction.BUFFER_DOWN,
            directionalAction(gesture, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT, eventTimeMillis = 1_000L),
        )
        assertEquals(
            TvDirectionalKeyAction.REPLAY_NATIVE,
            directionalAction(
                gesture,
                KeyEvent.ACTION_UP,
                KeyEvent.KEYCODE_DPAD_RIGHT,
                holdDurationMillis = 40L,
                eventTimeMillis = 1_040L,
            ),
        )
        // Second short Right inside 2 s: pointer toggle, no replay.
        assertEquals(
            TvDirectionalKeyAction.BUFFER_DOWN,
            directionalAction(gesture, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT, eventTimeMillis = 1_800L),
        )
        assertEquals(
            TvDirectionalKeyAction.TOGGLE_POINTER,
            directionalAction(
                gesture,
                KeyEvent.ACTION_UP,
                KeyEvent.KEYCODE_DPAD_RIGHT,
                holdDurationMillis = 40L,
                eventTimeMillis = 1_840L,
            ),
        )
    }

    @Test
    fun burstRightPairsNeverToggleThePointer() {
        val gesture = TvDirectionalKeyGesture()

        // Two short pairs 200 ms apart: a held key reported as bursts,
        // not two deliberate taps.
        assertEquals(
            TvDirectionalKeyAction.BUFFER_DOWN,
            directionalAction(gesture, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT, eventTimeMillis = 1_000L),
        )
        assertEquals(
            TvDirectionalKeyAction.REPLAY_NATIVE,
            directionalAction(gesture, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_RIGHT, holdDurationMillis = 40L, eventTimeMillis = 1_040L),
        )
        assertEquals(
            TvDirectionalKeyAction.BUFFER_DOWN,
            directionalAction(gesture, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT, eventTimeMillis = 1_200L),
        )
        assertEquals(
            TvDirectionalKeyAction.REPLAY_NATIVE,
            directionalAction(gesture, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_RIGHT, holdDurationMillis = 40L, eventTimeMillis = 1_240L),
        )
    }

    @Test
    fun leftPressBetweenRightTapsCancelsTheDouble() {
        val gesture = TvDirectionalKeyGesture()

        assertEquals(
            TvDirectionalKeyAction.BUFFER_DOWN,
            directionalAction(gesture, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT, eventTimeMillis = 1_000L),
        )
        assertEquals(
            TvDirectionalKeyAction.REPLAY_NATIVE,
            directionalAction(gesture, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_RIGHT, holdDurationMillis = 40L, eventTimeMillis = 1_040L),
        )
        assertEquals(
            TvDirectionalKeyAction.BUFFER_DOWN,
            directionalAction(gesture, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, eventTimeMillis = 1_200L),
        )
        assertEquals(
            TvDirectionalKeyAction.REPLAY_NATIVE,
            directionalAction(gesture, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_LEFT, holdDurationMillis = 40L, eventTimeMillis = 1_240L),
        )
        // The Right tap after the Left press is a fresh first tap.
        assertEquals(
            TvDirectionalKeyAction.BUFFER_DOWN,
            directionalAction(gesture, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT, eventTimeMillis = 1_800L),
        )
        assertEquals(
            TvDirectionalKeyAction.REPLAY_NATIVE,
            directionalAction(gesture, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_RIGHT, holdDurationMillis = 40L, eventTimeMillis = 1_840L),
        )
    }

    @Test
    fun longPressRightStillTogglesAutoScrollAfterArmedFirstTap() {
        val gesture = TvDirectionalKeyGesture()

        assertEquals(
            TvDirectionalKeyAction.BUFFER_DOWN,
            directionalAction(gesture, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT, eventTimeMillis = 1_000L),
        )
        assertEquals(
            TvDirectionalKeyAction.REPLAY_NATIVE,
            directionalAction(gesture, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_RIGHT, holdDurationMillis = 40L, eventTimeMillis = 1_040L),
        )
        // A hold afterwards is auto scroll, not a pointer toggle —
        // the long-press resets the armed first tap.
        assertEquals(
            TvDirectionalKeyAction.BUFFER_DOWN,
            directionalAction(gesture, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT, eventTimeMillis = 1_800L),
        )
        assertEquals(
            TvDirectionalKeyAction.TOGGLE_AUTO_SCROLL,
            directionalAction(gesture, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT, repeatCount = 1, eventTimeMillis = 1_850L),
        )
    }

    @Test
    fun longPressLeftLikesOnceAndConsumesTheRemainingGesture() {
        val gesture = TvDirectionalKeyGesture()

        assertEquals(
            TvDirectionalKeyAction.BUFFER_DOWN,
            directionalAction(gesture, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_LEFT),
        )
        assertEquals(
            TvDirectionalKeyAction.LIKE_CURRENT_VIDEO,
            directionalAction(gesture, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, repeatCount = 1),
        )
        assertEquals(
            TvDirectionalKeyAction.CONSUME,
            directionalAction(gesture, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, repeatCount = 2),
        )
        assertEquals(
            TvDirectionalKeyAction.CONSUME,
            directionalAction(gesture, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_LEFT),
        )
    }

    @Test
    fun longPressRightTogglesAutoScrollAndPointerModeDoesNotCaptureDirectionKeys() {
        val gesture = TvDirectionalKeyGesture()

        assertEquals(
            TvDirectionalKeyAction.BUFFER_DOWN,
            directionalAction(gesture, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT),
        )
        // The long-press action is keyed per button: Right toggles Auto
        // scroll, it must never fall through to Like (the review trap).
        assertEquals(
            TvDirectionalKeyAction.TOGGLE_AUTO_SCROLL,
            directionalAction(gesture, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT, repeatCount = 1),
        )
        assertEquals(
            TvDirectionalKeyAction.PASS_THROUGH,
            directionalAction(
                TvDirectionalKeyGesture(),
                KeyEvent.ACTION_DOWN,
                KeyEvent.KEYCODE_DPAD_LEFT,
                captureEnabled = false,
            ),
        )
    }

    @Test
    fun longPressLeftIsRecognizedFromDelayedReleaseWithoutRepeats() {
        val gesture = TvDirectionalKeyGesture()

        assertEquals(
            TvDirectionalKeyAction.BUFFER_DOWN,
            directionalAction(gesture, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_LEFT),
        )
        assertEquals(
            TvDirectionalKeyAction.LIKE_CURRENT_VIDEO,
            directionalAction(
                gesture,
                KeyEvent.ACTION_UP,
                KeyEvent.KEYCODE_DPAD_LEFT,
                holdDurationMillis = 500L,
            ),
        )

        // The same delayed release on Right toggles Auto scroll (1.0.8).
        val rightGesture = TvDirectionalKeyGesture()
        assertEquals(
            TvDirectionalKeyAction.BUFFER_DOWN,
            directionalAction(rightGesture, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT),
        )
        assertEquals(
            TvDirectionalKeyAction.TOGGLE_AUTO_SCROLL,
            directionalAction(
                rightGesture,
                KeyEvent.ACTION_UP,
                KeyEvent.KEYCODE_DPAD_RIGHT,
                holdDurationMillis = 500L,
            ),
        )
    }

    @Test
    fun canceledOrNoLongerEligibleShortPressDoesNotReplayToTheSite() {
        val canceledGesture = TvDirectionalKeyGesture()
        directionalAction(canceledGesture, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_LEFT)
        assertEquals(
            TvDirectionalKeyAction.CONSUME,
            directionalAction(canceledGesture, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_LEFT, isCanceled = true),
        )

        val disabledGesture = TvDirectionalKeyGesture()
        directionalAction(disabledGesture, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_LEFT)
        assertEquals(
            TvDirectionalKeyAction.CONSUME,
            directionalAction(
                disabledGesture,
                KeyEvent.ACTION_UP,
                KeyEvent.KEYCODE_DPAD_LEFT,
                captureEnabled = false,
            ),
        )

        val canceledLongPress = TvDirectionalKeyGesture()
        directionalAction(canceledLongPress, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_LEFT)
        assertEquals(
            TvDirectionalKeyAction.CONSUME,
            directionalAction(
                canceledLongPress,
                KeyEvent.ACTION_UP,
                KeyEvent.KEYCODE_DPAD_LEFT,
                isCanceled = true,
                holdDurationMillis = 600L,
            ),
        )
    }

    @Test
    fun heldLeftAsRepeatedShortDownUpPairsLikesOnceAndConsumesTheRestOfTheBurst() {
        // TV/CEC remotes that emit a hold as repeated short DOWN/UP pairs:
        // each pair alone is a short press, but the burst spans the timeout.
        val gesture = TvDirectionalKeyGesture()
        val keyCode = KeyEvent.KEYCODE_DPAD_LEFT

        fun pair(downAt: Long, expectedDown: TvDirectionalKeyAction, expectedUp: TvDirectionalKeyAction) {
            assertEquals(
                expectedDown,
                directionalAction(gesture, KeyEvent.ACTION_DOWN, keyCode, eventTimeMillis = downAt),
            )
            assertEquals(
                expectedUp,
                directionalAction(
                    gesture, KeyEvent.ACTION_UP, keyCode,
                    holdDurationMillis = 40L, eventTimeMillis = downAt + 40L,
                ),
            )
        }

        pair(1_000L, TvDirectionalKeyAction.BUFFER_DOWN, TvDirectionalKeyAction.REPLAY_NATIVE)
        pair(1_150L, TvDirectionalKeyAction.BUFFER_DOWN, TvDirectionalKeyAction.REPLAY_NATIVE)
        pair(1_300L, TvDirectionalKeyAction.BUFFER_DOWN, TvDirectionalKeyAction.REPLAY_NATIVE)
        pair(1_450L, TvDirectionalKeyAction.BUFFER_DOWN, TvDirectionalKeyAction.REPLAY_NATIVE)
        // 600 ms after the first pair started: the hold becomes a long press.
        pair(1_600L, TvDirectionalKeyAction.LIKE_CURRENT_VIDEO, TvDirectionalKeyAction.CONSUME)
        // The rest of the same hold stays swallowed, it must not navigate.
        pair(1_750L, TvDirectionalKeyAction.CONSUME, TvDirectionalKeyAction.CONSUME)
        // A later, separate press behaves normally again.
        pair(3_000L, TvDirectionalKeyAction.BUFFER_DOWN, TvDirectionalKeyAction.REPLAY_NATIVE)
    }

    @Test
    fun heldRightAsRepeatedShortDownUpPairsTogglesAutoScrollOnceAndConsumesTheRestOfTheBurst() {
        // The burst pattern on Right (1.0.8): pairs replay as navigation
        // until the burst spans the long-press timeout, then Auto scroll
        // toggles once and the rest of the hold is swallowed.
        val gesture = TvDirectionalKeyGesture()
        val keyCode = KeyEvent.KEYCODE_DPAD_RIGHT

        fun pair(downAt: Long, expectedDown: TvDirectionalKeyAction, expectedUp: TvDirectionalKeyAction) {
            assertEquals(
                expectedDown,
                directionalAction(gesture, KeyEvent.ACTION_DOWN, keyCode, eventTimeMillis = downAt),
            )
            assertEquals(
                expectedUp,
                directionalAction(
                    gesture, KeyEvent.ACTION_UP, keyCode,
                    holdDurationMillis = 40L, eventTimeMillis = downAt + 40L,
                ),
            )
        }

        pair(1_000L, TvDirectionalKeyAction.BUFFER_DOWN, TvDirectionalKeyAction.REPLAY_NATIVE)
        pair(1_150L, TvDirectionalKeyAction.BUFFER_DOWN, TvDirectionalKeyAction.REPLAY_NATIVE)
        pair(1_300L, TvDirectionalKeyAction.BUFFER_DOWN, TvDirectionalKeyAction.REPLAY_NATIVE)
        pair(1_450L, TvDirectionalKeyAction.BUFFER_DOWN, TvDirectionalKeyAction.REPLAY_NATIVE)
        pair(1_600L, TvDirectionalKeyAction.TOGGLE_AUTO_SCROLL, TvDirectionalKeyAction.CONSUME)
        pair(1_750L, TvDirectionalKeyAction.CONSUME, TvDirectionalKeyAction.CONSUME)
        pair(3_000L, TvDirectionalKeyAction.BUFFER_DOWN, TvDirectionalKeyAction.REPLAY_NATIVE)
    }

    @Test
    fun twoQuickSeparateTapsDoNotTriggerTheLongPressShortcut() {
        val gesture = TvDirectionalKeyGesture()
        val keyCode = KeyEvent.KEYCODE_DPAD_LEFT

        assertEquals(
            TvDirectionalKeyAction.BUFFER_DOWN,
            directionalAction(gesture, KeyEvent.ACTION_DOWN, keyCode, eventTimeMillis = 1_000L),
        )
        assertEquals(
            TvDirectionalKeyAction.REPLAY_NATIVE,
            directionalAction(gesture, KeyEvent.ACTION_UP, keyCode, holdDurationMillis = 40L, eventTimeMillis = 1_040L),
        )
        assertEquals(
            TvDirectionalKeyAction.BUFFER_DOWN,
            directionalAction(gesture, KeyEvent.ACTION_DOWN, keyCode, eventTimeMillis = 1_200L),
        )
        assertEquals(
            TvDirectionalKeyAction.REPLAY_NATIVE,
            directionalAction(gesture, KeyEvent.ACTION_UP, keyCode, holdDurationMillis = 40L, eventTimeMillis = 1_240L),
        )
    }

    @Test
    fun burstTrackingDoesNotMixDifferentKeys() {
        val gesture = TvDirectionalKeyGesture()

        assertEquals(
            TvDirectionalKeyAction.BUFFER_DOWN,
            directionalAction(gesture, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, eventTimeMillis = 1_000L),
        )
        assertEquals(
            TvDirectionalKeyAction.REPLAY_NATIVE,
            directionalAction(gesture, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_LEFT, holdDurationMillis = 40L, eventTimeMillis = 1_040L),
        )
        // Switching keys restarts the measurement: the Right press starts
        // its own burst, so a single short pair replays as navigation and
        // does NOT inherit the Left burst's elapsed time (no toggle).
        assertEquals(
            TvDirectionalKeyAction.BUFFER_DOWN,
            directionalAction(gesture, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT, eventTimeMillis = 1_600L),
        )
        assertEquals(
            TvDirectionalKeyAction.REPLAY_NATIVE,
            directionalAction(gesture, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_RIGHT, holdDurationMillis = 40L, eventTimeMillis = 1_640L),
        )
    }

    private fun remoteAction(
        keyCode: Int,
        pointerEnabled: Boolean = false,
        controlsVisible: Boolean = false,
    ): BrowserRemoteAction? = BrowserRemotePolicy.actionFor(
        keyCode = keyCode,
        virtualPointerEnabled = pointerEnabled,
        controlsVisible = controlsVisible,
    )

    private fun directionalAction(
        gesture: TvDirectionalKeyGesture,
        action: Int,
        keyCode: Int,
        repeatCount: Int = 0,
        isLongPress: Boolean = false,
        isCanceled: Boolean = false,
        captureEnabled: Boolean = true,
        holdDurationMillis: Long = 0L,
        longPressTimeoutMillis: Long = 500L,
        eventTimeMillis: Long = 0L,
    ): TvDirectionalKeyAction = gesture.actionFor(
        action = action,
        keyCode = keyCode,
        repeatCount = repeatCount,
        isLongPress = isLongPress,
        isCanceled = isCanceled,
        captureEnabled = captureEnabled,
        holdDurationMillis = holdDurationMillis,
        longPressTimeoutMillis = longPressTimeoutMillis,
        eventTimeMillis = eventTimeMillis,
    )

    private fun okAction(
        gesture: TvOkKeyGesture,
        action: Int,
        repeatCount: Int = 0,
        captureEnabled: Boolean = true,
        pointerEnabled: Boolean = false,
    ): TvOkKeyAction = gesture.actionFor(
        action = action,
        keyCode = KeyEvent.KEYCODE_DPAD_CENTER,
        repeatCount = repeatCount,
        isLongPress = false,
        isCanceled = false,
        captureEnabled = captureEnabled,
        pointerEnabled = pointerEnabled,
    )
}
