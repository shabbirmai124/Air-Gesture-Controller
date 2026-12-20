package com.airgesture.controller

import com.airgesture.controller.core.AppMode
import com.airgesture.controller.core.GestureConfig
import com.airgesture.controller.core.GestureEvent
import com.airgesture.controller.core.MonotonicClock
import com.airgesture.controller.fixtures.LandmarkFixtures
import com.airgesture.controller.gestures.GestureStateMachine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Covers QA-12 (Tracking loss releases held Game inputs) and monotonic timestamp guard.
 */
class ResilienceAndDropoutTest {

    @Test
    fun qa12_trackingLossImmediatelyReleasesHeldGameAction() {
        val sm = GestureStateMachine()
        val config = GestureConfig(gamePinchDebounceMs = 20L)

        sm.processFrame(LandmarkFixtures.feature(0L, pinchRatio = 0.18f), AppMode.GAME, 50, false, config)
        val pressed = sm.processFrame(LandmarkFixtures.feature(30L, pinchRatio = 0.18f), AppMode.GAME, 50, false, config)
        assertTrue(pressed.events.any { it is GestureEvent.GameAction && it.pressed })

        // Tracking loss MUST emit GameAction(pressed = false)
        val lost = sm.onTrackingLost(timestampMs = 80L, config = config)
        assertTrue(lost.events.any { it is GestureEvent.GameAction && !it.pressed })

        // Subsequent loss emits no duplicate release
        val secondLost = sm.onTrackingLost(timestampMs = 120L, config = config)
        assertTrue(secondLost.events.none { it is GestureEvent.GameAction })
    }

    @Test
    fun monotonicClockAlwaysStrictlyIncreases() {
        var fakeTime = 1000L
        val clock = MonotonicClock { fakeTime }
        val t1 = clock.nowMs()
        val t2 = clock.nowMs() // identical source time
        fakeTime = 500L // backward jump
        val t3 = clock.nowMs()

        assertEquals(1000L, t1)
        assertTrue(t2 > t1)
        assertTrue(t3 > t2)
    }
}
