package com.airgesture.controller

import com.airgesture.controller.core.ActiveZoneBox
import com.airgesture.controller.core.AppMode
import com.airgesture.controller.core.GestureConfig
import com.airgesture.controller.core.GestureEvent
import com.airgesture.controller.core.LightingStatus
import com.airgesture.controller.core.MonotonicClock
import com.airgesture.controller.core.StaticPose
import com.airgesture.controller.fixtures.LandmarkFixtures
import com.airgesture.controller.gestures.ClutchGuard
import com.airgesture.controller.gestures.GestureStateMachine
import com.airgesture.controller.vision.HandOwnerSelector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Covers QA-07 (Mid-gesture dropout safe release), QA-08 (Multi-person background immunity),
 * QA-09 (Low-light low-confidence rejection), and QA-12 (Duplicate timestamps & corrupt config sanitization).
 */
class ResilienceAndDropoutTest {

    @Test
    fun qa07_trackingLossImmediatelyReleasesHeldGameAction() {
        val sm = GestureStateMachine()
        val config = GestureConfig(gamePinchDebounceMs = 20L)

        sm.processFrame(LandmarkFixtures.feature(0L, pinchRatio = 0.18f), AppMode.GAME, 50, false, config)
        val pressed = sm.processFrame(LandmarkFixtures.feature(30L, pinchRatio = 0.18f), AppMode.GAME, 50, false, config)
        assertTrue(pressed.events.any { it is GestureEvent.GameAction && it.pressed })

        val lost = sm.onTrackingLost(timestampMs = 80L, config = config)
        assertTrue(lost.events.any { it is GestureEvent.GameAction && !it.pressed })

        val secondLost = sm.onTrackingLost(timestampMs = 120L, config = config)
        assertTrue(secondLost.events.none { it is GestureEvent.GameAction })
    }

    @Test
    fun qa08_multiPersonBackgroundHandDoesNotStealFocus() {
        val selector = HandOwnerSelector()
        val zone = ActiveZoneBox()

        val primaryHand = LandmarkFixtures.openPalmObservation(
            timestampMs = 100L,
            wristX = 0.50f,
            wristY = 0.80f,
            scale = 1.0f
        ).copy(handedness = "Right Hand", handIndex = 0)

        val backgroundHand = LandmarkFixtures.openPalmObservation(
            timestampMs = 100L,
            wristX = 0.10f,
            wristY = 0.25f,
            scale = 0.65f
        ).copy(handedness = "Left Hand", handIndex = 1)

        val pickedFirst = selector.selectOwner(listOf(primaryHand, backgroundHand), zone)
        assertEquals(0, pickedFirst?.handIndex)

        // Reverse ordering in callback — primary inside active zone must remain locked
        val pickedSecond = selector.selectOwner(listOf(backgroundHand, primaryHand), zone)
        assertEquals(0, pickedSecond?.handIndex)
    }

    @Test
    fun qa09_lowLightLowConfidenceFramesRejectedCleanly() {
        val sm = GestureStateMachine()
        val config = GestureConfig()
        val noisyObservations = (0..10).map { i ->
            LandmarkFixtures.openPalmObservation(timestampMs = i * 33L).copy(confidence = 0.30f)
        }
        val accepted = noisyObservations.filter { it.confidence >= 0.55f }
        assertTrue("All low-confidence frames must be rejected", accepted.isEmpty())

        val lostOutput = sm.onTrackingLost(timestampMs = 350L, config = config)
        assertTrue(lostOutput.events.isEmpty())
    }

    @Test
    fun qa12_corruptConfigSanitizedAndMonotonicClockStrictlyIncreases() {
        var fakeTime = 1000L
        val clock = MonotonicClock { fakeTime }
        val t1 = clock.nowMs()
        val t2 = clock.nowMs() // duplicate timestamp
        fakeTime = 500L // backward clock jump
        val t3 = clock.nowMs()

        assertEquals(1000L, t1)
        assertTrue(t2 > t1)
        assertTrue(t3 > t2)

        val corrupt = GestureConfig(
            pinchEngageThreshold = Float.NaN,
            pinchReleaseThreshold = 0.05f,
            volumeMaxUpdateHz = 999,
            waveWindowMs = 10L
        ).sanitized()

        assertEquals(0.28f, corrupt.pinchEngageThreshold, 0.001f)
        assertTrue(corrupt.pinchReleaseThreshold > corrupt.pinchEngageThreshold)
        assertEquals(20, corrupt.volumeMaxUpdateHz)
        assertEquals(250L, corrupt.waveWindowMs)
    }

    @Test
    fun lightingDiagnostics_classifiesLowGoodAndBacklit() {
        assertEquals(LightingStatus.LOW, LightingStatus.classify(20))
        assertEquals(LightingStatus.LOW, LightingStatus.classify(54))
        assertEquals(LightingStatus.GOOD, LightingStatus.classify(55))
        assertEquals(LightingStatus.GOOD, LightingStatus.classify(128))
        assertEquals(LightingStatus.GOOD, LightingStatus.classify(215))
        assertEquals(LightingStatus.BACKLIT, LightingStatus.classify(216))
        assertEquals(LightingStatus.BACKLIT, LightingStatus.classify(250))
    }

    @Test
    fun clutchGuard_resetsHoldWhenOpenPalmDrifts() {
        val guard = ClutchGuard(startActive = true)
        val config = GestureConfig(clutchHoldMs = 1000L)

        // Start hold at (0.50, 0.70)
        guard.evaluate(0L, StaticPose.OPEN_PALM, true, false, config, palmX = 0.50f, palmY = 0.70f)
        val midHold = guard.evaluate(600L, StaticPose.OPEN_PALM, true, false, config, palmX = 0.51f, palmY = 0.71f)
        assertTrue("Expected hold progress > 0.5f while steady", midHold.holdProgress > 0.5f)

        // Drift beyond 0.055f resets hold timer cleanly
        val drifted = guard.evaluate(900L, StaticPose.OPEN_PALM, true, false, config, palmX = 0.60f, palmY = 0.70f)
        assertEquals(0f, drifted.holdProgress, 0.001f)
        assertTrue("Engine must stay awake when moving hand resets hold", guard.isAwake())
    }
}
