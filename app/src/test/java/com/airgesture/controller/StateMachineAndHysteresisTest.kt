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
import kotlin.math.sin

/**
 * Covers QA-03 (Hysteresis hover), QA-05 (60s conversational hand talking),
 * QA-06 (Pinch-slide volume deadband + 15-20 Hz cap), QA-10 (Out-of-zone reach),
 * QA-11 (Short fist vs sustained 800-1000ms mute hold), and Open-Palm clutch/auto-sleep.
 */
class StateMachineAndHysteresisTest {

    @Test
    fun qa03_hysteresisBoundaryHoverTriggersAtMostOnce() {
        val sm = GestureStateMachine()
        val config = GestureConfig(pinchEngageThreshold = 0.28f, pinchReleaseThreshold = 0.38f, pinchArmingMs = 140L)

        var triggerCount = 0
        // 3 seconds of noise hovering across 0.26..0.35 (never crossing release >= 0.38)
        for (i in 0..90) {
            val ts = i * 33L
            val noisyRatio = if (i < 10) 0.25f else 0.31f + (sin(i * 0.9f) * 0.045f)
            val out = sm.processFrame(LandmarkFixtures.feature(ts, pinchRatio = noisyRatio), AppMode.MUSIC, 50, false, config)
            triggerCount += out.events.count { it is GestureEvent.PlayPause }
        }
        assertEquals("Hovering inside hysteresis band must not chatter or fire early", 0, triggerCount)

        // Crossing >= 0.38 cleanly releases and fires PlayPause exactly once
        val release = sm.processFrame(LandmarkFixtures.feature(3100L, pinchRatio = 0.44f), AppMode.MUSIC, 50, false, config)
        assertEquals(1, release.events.count { it is GestureEvent.PlayPause })
    }

    @Test
    fun qa05_conversationalHandTalkingProducesZeroTriggers() {
        val sm = GestureStateMachine()
        val config = GestureConfig()
        var totalTriggers = 0

        // Simulate 60 seconds at ~15 FPS of expressive talking motion with micro-pinches and gentle drift
        for (i in 0..900) {
            val ts = i * 66L
            val x = 0.48f + (sin(i * 0.14f) * 0.08f)
            val y = 0.65f + (sin(i * 0.21f) * 0.06f)
            val briefPinch = if (i % 45 == 0) 0.24f else 0.68f // < 140 ms transient
            val out = sm.processFrame(
                LandmarkFixtures.feature(ts, pinchRatio = briefPinch, palmX = x, palmY = y, wristX = x, wristY = y + 0.14f),
                AppMode.MUSIC,
                50,
                false,
                config
            )
            totalTriggers += out.events.count { it !is GestureEvent.GameSteer && it !is GestureEvent.LaserPointer }
        }
        assertEquals("Expected zero accidental triggers during 60s talking", 0, totalTriggers)
    }

    @Test
    fun qa06_pinchSlideVolumeAppliesDeadbandAndCapsRate() {
        val sm = GestureStateMachine()
        val config = GestureConfig(volumeDeadbandPercent = 2.5f, volumeMaxUpdateHz = 18)

        sm.processFrame(LandmarkFixtures.feature(0L, pinchRatio = 0.20f, pinchMidpointY = 0.60f), AppMode.MUSIC, 50, false, config)
        sm.processFrame(LandmarkFixtures.feature(160L, pinchRatio = 0.20f, pinchMidpointY = 0.60f), AppMode.MUSIC, 50, false, config)

        // Sub-deadband movement emits nothing
        val tiny = sm.processFrame(LandmarkFixtures.feature(220L, pinchRatio = 0.20f, pinchMidpointY = 0.59f), AppMode.MUSIC, 50, false, config)
        assertTrue(tiny.events.none { it is GestureEvent.SetVolumePercent })

        // Smooth upward slide over 600 ms
        var emitted = 0
        var prevVol = 50
        var monotonic = true
        for (i in 1..40) {
            val ts = 240L + i * 15L
            val y = 0.54f - (i * 0.006f)
            val out = sm.processFrame(LandmarkFixtures.feature(ts, pinchRatio = 0.20f, pinchMidpointY = y), AppMode.MUSIC, prevVol, false, config)
            out.events.filterIsInstance<GestureEvent.SetVolumePercent>().forEach { ev ->
                if (ev.percent < prevVol) monotonic = false
                prevVol = ev.percent
                emitted += 1
            }
        }
        // Release must NOT emit PlayPause or swipe
        val release = sm.processFrame(LandmarkFixtures.feature(900L, pinchRatio = 0.65f, pinchMidpointY = 0.30f), AppMode.MUSIC, prevVol, false, config)
        assertTrue(emitted > 0)
        assertTrue("Expected monotonic upward volume", monotonic)
        assertTrue("Volume update rate must stay capped <= 12 events in 600ms, got $emitted", emitted <= 12)
        assertTrue(release.events.none { it is GestureEvent.PlayPause || it is GestureEvent.NextTrack || it is GestureEvent.PreviousTrack })
    }

    @Test
    fun qa10_outOfZoneReachTriggersZeroActions() {
        val sm = GestureStateMachine()
        val config = GestureConfig(activeZoneGateEnabled = true)

        // Pinch tap & wave completely outside the active zone
        sm.processFrame(LandmarkFixtures.feature(0L, pinchRatio = 0.18f, inZone = false), AppMode.MUSIC, 50, false, config)
        sm.processFrame(LandmarkFixtures.feature(200L, pinchRatio = 0.18f, inZone = false), AppMode.MUSIC, 50, false, config)
        val out = sm.processFrame(LandmarkFixtures.feature(260L, pinchRatio = 0.60f, inZone = false), AppMode.MUSIC, 50, false, config)
        assertTrue(out.events.isEmpty())
        assertEquals(EngineStatus.SLEEPING, out.status)
    }

    @Test
    fun qa11_shortFistResetsAndSustainedFistTriggersMuteOnce() {
        val sm = GestureStateMachine()
        val config = GestureConfig(fistHoldMs = 800L)

        // 250 ms short fist -> resets cleanly to Idle
        sm.processFrame(LandmarkFixtures.feature(0L, indexExt = false, middleExt = false, ringExt = false, pinkyExt = false), AppMode.MUSIC, 50, false, config)
        val short = sm.processFrame(LandmarkFixtures.feature(250L, indexExt = false, middleExt = false, ringExt = false, pinkyExt = false), AppMode.MUSIC, 50, false, config)
        assertTrue(short.events.none { it is GestureEvent.ToggleMute })
        sm.processFrame(LandmarkFixtures.feature(320L), AppMode.MUSIC, 50, false, config)

        // 1,000 ms sustained fist -> fires ToggleMute exactly once
        sm.processFrame(LandmarkFixtures.feature(1000L, indexExt = false, middleExt = false, ringExt = false, pinkyExt = false), AppMode.MUSIC, 50, false, config)
        val fired = sm.processFrame(LandmarkFixtures.feature(2000L, indexExt = false, middleExt = false, ringExt = false, pinkyExt = false), AppMode.MUSIC, 50, false, config)
        assertEquals(1, fired.events.count { it is GestureEvent.ToggleMute })
        val latched = sm.processFrame(LandmarkFixtures.feature(2200L, indexExt = false, middleExt = false, ringExt = false, pinkyExt = false), AppMode.MUSIC, 50, false, config)
        assertTrue(latched.events.none { it is GestureEvent.ToggleMute })
    }

    @Test
    fun openPalmClutchTogglesAndAutoSleepsAfter15s() {
        val sm = GestureStateMachine()
        val config = GestureConfig(clutchHoldMs = 1000L, autoSleepIdleMs = 15_000L)

        assertTrue(sm.clutchGuard.isAwake())
        sm.processFrame(LandmarkFixtures.feature(0L), AppMode.SLIDES, 50, false, config)
        val sleepOut = sm.processFrame(LandmarkFixtures.feature(1050L), AppMode.SLIDES, 50, false, config)
        assertTrue(sleepOut.events.any { it is GestureEvent.ToggleClutch })
        assertFalse(sm.clutchGuard.isAwake())

        sm.processFrame(LandmarkFixtures.feature(1200L, indexExt = false, middleExt = false, ringExt = false, pinkyExt = false), AppMode.SLIDES, 50, false, config)
        sm.processFrame(LandmarkFixtures.feature(1300L), AppMode.SLIDES, 50, false, config)
        val wakeOut = sm.processFrame(LandmarkFixtures.feature(2350L), AppMode.SLIDES, 50, false, config)
        assertTrue(wakeOut.events.any { it is GestureEvent.ToggleClutch })
        assertTrue(sm.clutchGuard.isAwake())

        val autoSleep = sm.processFrame(LandmarkFixtures.feature(20_000L, inZone = false), AppMode.SLIDES, 50, false, config)
        assertFalse(sm.clutchGuard.isAwake())
        assertEquals(EngineStatus.SLEEPING, autoSleep.status)
    }
}
