package com.airgesture.controller

import com.airgesture.controller.core.AppMode
import com.airgesture.controller.core.EngineStatus
import com.airgesture.controller.core.GestureConfig
import com.airgesture.controller.core.GestureEvent
import com.airgesture.controller.fixtures.LandmarkFixtures
import com.airgesture.controller.gestures.GestureStateMachine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Covers QA-02 (Pinch hysteresis), QA-03 (Arming window), QA-04 (Cooldown),
 * QA-05 (Pinch-hold volume deadband + <=20 Hz cap), QA-08 (Fist hold mute),
 * and QA-09 (Open palm clutch toggle + 15s auto-sleep).
 */
class StateMachineAndHysteresisTest {

    @Test
    fun qa02_pinchHysteresisPreventsChatterBetweenThresholds() {
        val sm = GestureStateMachine()
        val config = GestureConfig()

        // Drop below engage (0.28) and hold past arming (140 ms)
        sm.processFrame(LandmarkFixtures.feature(0L, pinchRatio = 0.24f), AppMode.MUSIC, 50, false, config)
        sm.processFrame(LandmarkFixtures.feature(160L, pinchRatio = 0.33f), AppMode.MUSIC, 50, false, config)

        // Ratio oscillating at 0.33 (between 0.28 and 0.38) MUST NOT release early
        val midOut = sm.processFrame(LandmarkFixtures.feature(220L, pinchRatio = 0.35f), AppMode.MUSIC, 50, false, config)
        assertTrue(midOut.events.none { it is GestureEvent.PlayPause })

        // Crossing >= 0.38 cleanly releases and fires PlayPause once
        val relOut = sm.processFrame(LandmarkFixtures.feature(260L, pinchRatio = 0.42f), AppMode.MUSIC, 50, false, config)
        assertTrue(relOut.events.any { it is GestureEvent.PlayPause })
    }

    @Test
    fun qa03_and_qa04_armingFiltersMicroPinchAndCooldownBlocksDoubleTrigger() {
        val sm = GestureStateMachine()
        val config = GestureConfig(pinchArmingMs = 140L, pinchCooldownMs = 600L)

        // Short 60 ms micro-pinch must NOT trigger PlayPause
        sm.processFrame(LandmarkFixtures.feature(0L, pinchRatio = 0.20f), AppMode.MUSIC, 50, false, config)
        val microRelease = sm.processFrame(LandmarkFixtures.feature(60L, pinchRatio = 0.60f), AppMode.MUSIC, 50, false, config)
        assertTrue(microRelease.events.isEmpty())

        // Valid pinch tap fires once
        sm.processFrame(LandmarkFixtures.feature(200L, pinchRatio = 0.20f), AppMode.MUSIC, 50, false, config)
        sm.processFrame(LandmarkFixtures.feature(360L, pinchRatio = 0.20f), AppMode.MUSIC, 50, false, config)
        val firstTap = sm.processFrame(LandmarkFixtures.feature(400L, pinchRatio = 0.60f), AppMode.MUSIC, 50, false, config)
        assertEquals(1, firstTap.events.count { it is GestureEvent.PlayPause })

        // Second pinch tap inside 600 ms cooldown must be blocked
        sm.processFrame(LandmarkFixtures.feature(550L, pinchRatio = 0.20f), AppMode.MUSIC, 50, false, config)
        sm.processFrame(LandmarkFixtures.feature(710L, pinchRatio = 0.20f), AppMode.MUSIC, 50, false, config)
        val secondTap = sm.processFrame(LandmarkFixtures.feature(740L, pinchRatio = 0.60f), AppMode.MUSIC, 50, false, config)
        assertTrue(secondTap.events.none { it is GestureEvent.PlayPause })
    }

    @Test
    fun qa05_volumeSlideAppliesDeadbandAndCapsUpdateRate() {
        val sm = GestureStateMachine()
        val config = GestureConfig(volumeDeadbandPercent = 2.5f, volumeMaxUpdateHz = 18)

        // Anchor pinch
        sm.processFrame(LandmarkFixtures.feature(0L, pinchRatio = 0.20f, pinchMidpointY = 0.60f), AppMode.MUSIC, 50, false, config)
        sm.processFrame(LandmarkFixtures.feature(160L, pinchRatio = 0.20f, pinchMidpointY = 0.60f), AppMode.MUSIC, 50, false, config)

        // Tiny movement inside deadband emits nothing
        val tiny = sm.processFrame(LandmarkFixtures.feature(220L, pinchRatio = 0.20f, pinchMidpointY = 0.59f), AppMode.MUSIC, 50, false, config)
        assertTrue(tiny.events.none { it is GestureEvent.SetVolumePercent })

        // Rapid vertical slides over 500 ms must respect <= 18 Hz cap
        var emitted = 0
        for (i in 1..40) {
            val ts = 240L + i * 15L
            val y = 0.54f - (i * 0.006f)
            val out = sm.processFrame(LandmarkFixtures.feature(ts, pinchRatio = 0.20f, pinchMidpointY = y), AppMode.MUSIC, 50, false, config)
            emitted += out.events.count { it is GestureEvent.SetVolumePercent }
        }
        assertTrue("Volume should emit updates", emitted > 0)
        assertTrue("Volume update rate must stay capped <= 12 events in 600ms, got $emitted", emitted <= 12)
    }

    @Test
    fun qa08_closedFistHoldRequires800msForMute() {
        val sm = GestureStateMachine()
        val config = GestureConfig(fistHoldMs = 800L)

        // Hold closed fist for only 600 ms -> reset cleanly, zero mute toggle
        sm.processFrame(LandmarkFixtures.feature(0L, indexExt = false, middleExt = false, ringExt = false, pinkyExt = false), AppMode.MUSIC, 50, false, config)
        val early = sm.processFrame(LandmarkFixtures.feature(600L, indexExt = false, middleExt = false, ringExt = false, pinkyExt = false), AppMode.MUSIC, 50, false, config)
        assertTrue(early.events.none { it is GestureEvent.ToggleMute })

        // Release < 700 ms resets cleanly
        sm.processFrame(LandmarkFixtures.feature(650L), AppMode.MUSIC, 50, false, config)

        // Hold >= 800 ms -> fires ToggleMute exactly once
        sm.processFrame(LandmarkFixtures.feature(1000L, indexExt = false, middleExt = false, ringExt = false, pinkyExt = false), AppMode.MUSIC, 50, false, config)
        val triggered = sm.processFrame(LandmarkFixtures.feature(1820L, indexExt = false, middleExt = false, ringExt = false, pinkyExt = false), AppMode.MUSIC, 50, false, config)
        assertEquals(1, triggered.events.count { it is GestureEvent.ToggleMute })
        val latched = sm.processFrame(LandmarkFixtures.feature(2100L, indexExt = false, middleExt = false, ringExt = false, pinkyExt = false), AppMode.MUSIC, 50, false, config)
        assertTrue(latched.events.none { it is GestureEvent.ToggleMute })
    }

    @Test
    fun qa09_openPalmClutchTogglesAndAutoSleepsAfter15sIdle() {
        val sm = GestureStateMachine()
        val config = GestureConfig(clutchHoldMs = 1000L, autoSleepIdleMs = 15_000L)

        assertTrue(sm.clutchGuard.isAwake())
        // Hold open palm for 1000 ms to sleep
        sm.processFrame(LandmarkFixtures.feature(0L), AppMode.SLIDES, 50, false, config)
        val sleepOut = sm.processFrame(LandmarkFixtures.feature(1050L), AppMode.SLIDES, 50, false, config)
        assertTrue(sleepOut.events.any { it is GestureEvent.ToggleClutch })
        assertFalse(sm.clutchGuard.isAwake())
        assertEquals(EngineStatus.SLEEPING, sleepOut.status)

        // Wake back up
        sm.processFrame(LandmarkFixtures.feature(1200L, indexExt = false, ringExt = false, pinkyExt = false, middleExt = false), AppMode.SLIDES, 50, false, config)
        sm.processFrame(LandmarkFixtures.feature(1300L), AppMode.SLIDES, 50, false, config)
        val wakeOut = sm.processFrame(LandmarkFixtures.feature(2350L), AppMode.SLIDES, 50, false, config)
        assertTrue(wakeOut.events.any { it is GestureEvent.ToggleClutch })
        assertTrue(sm.clutchGuard.isAwake())

        // Idle timeout > 15s puts engine back to sleep
        val autoSleep = sm.processFrame(LandmarkFixtures.feature(20_000L, inZone = false), AppMode.SLIDES, 50, false, config)
        assertFalse(sm.clutchGuard.isAwake())
        assertEquals(EngineStatus.SLEEPING, autoSleep.status)
    }
}
