package com.airgesture.controller

import com.airgesture.controller.core.GestureConfig
import com.airgesture.controller.core.LandmarkPoint
import com.airgesture.controller.fixtures.LandmarkFixtures
import com.airgesture.controller.processing.FeatureExtractor
import com.airgesture.controller.processing.LandmarkNormalizer
import com.airgesture.controller.processing.OneEuroFilterBank
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Covers QA-01 (Distance invariance 45cm/75cm/110cm), QA-02 (Aspect-ratio invariance 9:16/4:3/16:9),
 * and QA-07 filter dropout reset (>4 missed frames).
 */
class FeaturesAndNormalizerTest {

    @Test
    fun qa01_distanceInvarianceAcross45_75_110cm() {
        val config = GestureConfig()
        val scales = listOf(1.50f, 0.95f, 0.60f) // ~45 cm, ~75 cm, ~110 cm
        val pinchRatios = scales.map { scale ->
            val obs = LandmarkFixtures.openPalmObservation(
                timestampMs = 100L,
                scale = scale,
                frameWidth = 640,
                frameHeight = 480
            )
            // Bring thumb tip (4) and index tip (8) to a consistent pinch spacing relative to palm
            val pinchedPoints = obs.landmarks.toMutableList()
            val indexTip = pinchedPoints[8]
            pinchedPoints[4] = LandmarkPoint(indexTip.x - 0.028f * scale, indexTip.y + 0.01f * scale)
            val pinchedObs = obs.copy(landmarks = pinchedPoints)
            val feat = FeatureExtractor().extract(pinchedObs, config)
            assertNotNull(feat)
            feat!!.pinchRatio
        }

        // All three distances must produce nearly identical normalized pinch ratios below engage (0.28)
        pinchRatios.forEach { ratio ->
            assertTrue("Expected pinch ratio <= 0.28, got $ratio", ratio <= config.pinchEngageThreshold)
        }
        assertEquals(pinchRatios[0], pinchRatios[1], 0.015f)
        assertEquals(pinchRatios[1], pinchRatios[2], 0.015f)
    }

    @Test
    fun qa02_aspectRatioInvariancePortrait4x3And16x9() {
        val resolutions = listOf(480 to 854, 640 to 480, 1280 to 720) // 9:16, 4:3, 16:9
        val config = GestureConfig()
        val spans = resolutions.map { (w, h) ->
            val aspect = w.toFloat() / h.toFloat()
            // Build an isotropic circle pinch where physical delta-X equals physical delta-Y
            val wrist = LandmarkPoint(0.50f, 0.80f)
            val mcp9 = LandmarkPoint(0.50f, 0.60f) // palm span = 0.20 in Y
            val thumb = LandmarkPoint(0.50f, 0.50f)
            val index = LandmarkPoint(0.50f + 0.04f / aspect, 0.50f) // physical deltaX = 0.04 = 0.20 palm span
            val base = LandmarkFixtures.openPalmObservation(100L, frameWidth = w, frameHeight = h)
            val pts = base.landmarks.toMutableList()
            pts[0] = wrist
            pts[9] = mcp9
            pts[4] = thumb
            pts[8] = index
            val obs = base.copy(landmarks = pts)
            val norm = LandmarkNormalizer.normalize(obs)!!
            val ratio = FeatureExtractor().extract(obs, config)!!.pinchRatio
            norm.palmSpan to ratio
        }

        // Palm span (vertical) and aspect-corrected horizontal pinch ratio must match identically
        assertEquals(spans[0].first, spans[1].first, 0.002f)
        assertEquals(spans[1].first, spans[2].first, 0.002f)
        assertEquals(spans[0].second, spans[1].second, 0.005f)
        assertEquals(spans[1].second, spans[2].second, 0.005f)
    }

    @Test
    fun qa07_oneEuroFilterResetsCleanlyAfterDropoutFrames() {
        val bank = OneEuroFilterBank(maxMissedFramesBeforeReset = 4)
        val extractor = FeatureExtractor(filterBank = bank)
        val config = GestureConfig()

        extractor.extract(LandmarkFixtures.openPalmObservation(timestampMs = 100L, wristX = 0.25f), config)
        repeat(5) { extractor.onTrackingMissed() }
        assertTrue("Expected filter reset after >4 missed frames", bank.resetCount >= 1)

        val reentered = extractor.extract(LandmarkFixtures.openPalmObservation(timestampMs = 300L, wristX = 0.78f), config)!!
        assertEquals(0f, reentered.palmVelocityX, 0.0001f)
    }
}
