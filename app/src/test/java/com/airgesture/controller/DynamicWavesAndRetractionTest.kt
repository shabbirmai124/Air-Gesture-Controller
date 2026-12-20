package com.airgesture.controller

import com.airgesture.controller.core.AppMode
import com.airgesture.controller.core.GestureConfig
import com.airgesture.controller.core.GestureEvent
import com.airgesture.controller.fixtures.LandmarkFixtures
import com.airgesture.controller.gestures.DynamicWaveDetector
import com.airgesture.controller.gestures.GestureStateMachine
import com.airgesture.controller.gestures.WaveDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Covers QA-06 (Mutual exclusion while pinched), QA-07 (2.0x H/V ratio + opposite-direction
 * retraction lockout), and QA-10 (Two-finger upward flick boost burst + cooldown).
 */
class DynamicWavesAndRetractionTest {

    @Test
    fun qa06_swipesAreLockedOutWhilePinched() {
        val sm = GestureStateMachine()
        val config = GestureConfig()

        // Sweep horizontally while pinched
        val frames = listOf(0.25f, 0.38f, 0.52f, 0.68f, 0.80f)
        val events = mutableListOf<GestureEvent>()
        frames.forEachIndexed { idx, x ->
            val out = sm.processFrame(
                LandmarkFixtures.feature(idx * 50L, pinchRatio = 0.20f, palmX = x, wristX = x),
                AppMode.MUSIC,
                50,
                false,
                config
            )
            events.addAll(out.events)
        }
        assertTrue(events.none { it is GestureEvent.NextTrack || it is GestureEvent.PreviousTrack })
    }

    @Test
    fun qa07_waveRequiresHorizontalDominanceAndBlocksRetraction() {
        val detector = DynamicWaveDetector()
        val config = GestureConfig(waveWindowMs = 300L, waveRatioHV = 2.0f, waveCooldownMs = 800L, retractionLockoutMs = 820L)

        // Diagonal wave (dx ~= dy) MUST NOT fire
        detector.detectWave(LandmarkFixtures.feature(0L, palmX = 0.20f, palmY = 0.50f, wristX = 0.20f, wristY = 0.66f), config, false)
        detector.detectWave(LandmarkFixtures.feature(80L, palmX = 0.35f, palmY = 0.62f, wristX = 0.35f, wristY = 0.78f), config, false)
        val diagonal = detector.detectWave(LandmarkFixtures.feature(160L, palmX = 0.50f, palmY = 0.75f, wristX = 0.50f, wristY = 0.91f), config, false)
        assertEquals(WaveDirection.NONE, diagonal)

        detector.reset()

        // Clean right wave
        detector.detectWave(LandmarkFixtures.feature(0L, palmX = 0.25f, palmY = 0.65f, wristX = 0.25f, wristY = 0.81f), config, false)
        detector.detectWave(LandmarkFixtures.feature(80L, palmX = 0.40f, palmY = 0.65f, wristX = 0.40f, wristY = 0.81f), config, false)
        val rightWave = detector.detectWave(LandmarkFixtures.feature(160L, palmX = 0.55f, palmY = 0.65f, wristX = 0.55f, wristY = 0.81f), config, false)
        assertEquals(WaveDirection.RIGHT, rightWave)

        // Immediate opposite-direction retraction inside lockout MUST be ignored
        detector.detectWave(LandmarkFixtures.feature(400L, palmX = 0.55f, palmY = 0.65f, wristX = 0.55f, wristY = 0.81f), config, false)
        detector.detectWave(LandmarkFixtures.feature(480L, palmX = 0.40f, palmY = 0.65f, wristX = 0.40f, wristY = 0.81f), config, false)
        val retraction = detector.detectWave(LandmarkFixtures.feature(560L, palmX = 0.25f, palmY = 0.65f, wristX = 0.25f, wristY = 0.81f), config, false)
        assertEquals(WaveDirection.NONE, retraction)
    }

    @Test
    fun qa10_twoFingerUpwardFlickTriggersBoostWithCooldown() {
        val sm = GestureStateMachine()
        val config = GestureConfig(boostVelocityThreshold = 1.45f, boostCooldownMs = 550L)

        // Gentle upward drift must not trigger
        val drift = sm.processFrame(
            LandmarkFixtures.feature(100L, twoFingerVy = -0.6f, ringExt = false, pinkyExt = false),
            AppMode.GAME,
            50,
            false,
            config
        )
        assertTrue(drift.events.none { it is GestureEvent.GameBoost })

        // Strong upward burst triggers Boost
        val burst = sm.processFrame(
            LandmarkFixtures.feature(200L, twoFingerVy = -2.1f, ringExt = false, pinkyExt = false),
            AppMode.GAME,
            50,
            false,
            config
        )
        assertEquals(1, burst.events.count { it is GestureEvent.GameBoost })

        // Repeat inside cooldown is blocked
        val blocked = sm.processFrame(
            LandmarkFixtures.feature(400L, twoFingerVy = -2.5f, ringExt = false, pinkyExt = false),
            AppMode.GAME,
            50,
            false,
            config
        )
        assertTrue(blocked.events.none { it is GestureEvent.GameBoost })
    }
}
