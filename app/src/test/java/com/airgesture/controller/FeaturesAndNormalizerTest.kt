package com.airgesture.controller

import com.airgesture.controller.core.GestureConfig
import com.airgesture.controller.fixtures.LandmarkFixtures
import com.airgesture.controller.processing.FeatureExtractor
import com.airgesture.controller.processing.LandmarkNormalizer
import com.airgesture.controller.processing.OneEuroFilterBank
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Covers QA-01 (Aspect-ratio correction & palm-span normalization invariance)
 * and QA-11 (One Euro Filter dropout reset).
 */
class FeaturesAndNormalizerTest {

    @Test
    fun qa01_palmNormalizationIsScaleAndAspectRatioInvariant() {
        val nearHand = LandmarkFixtures.openPalmObservation(
            timestampMs = 100L,
            scale = 1.4f,
            frameWidth = 640,
            frameHeight = 480
        )
        val farHand = LandmarkFixtures.openPalmObservation(
            timestampMs = 133L,
            scale = 0.7f,
            frameWidth = 1280,
            frameHeight = 720
        )

        val normNear = LandmarkNormalizer.normalize(nearHand)
        val normFar = LandmarkNormalizer.normalize(farHand)
        assertNotNull(normNear)
        assertNotNull(normFar)

        val nearSpanRatio = normNear!!.palmSpan / 1.4f
        val farSpanRatio = normFar!!.palmSpan / 0.7f
        assertEquals(nearSpanRatio, farSpanRatio, 0.01f)

        val extractorNear = FeatureExtractor()
        val extractorFar = FeatureExtractor()
        val config = GestureConfig()
        val fNear = extractorNear.extract(nearHand, config)!!
        val fFar = extractorFar.extract(farHand, config)!!
        // Both hands represent identical poses at different distances and aspect ratios
        assertTrue(kotlin.math.abs(fNear.pinchRatio - fFar.pinchRatio) < 0.25f)
    }

    @Test
    fun qa11_oneEuroFilterResetsCleanlyAfterDropoutFrames() {
        val bank = OneEuroFilterBank(maxMissedFramesBeforeReset = 4)
        val extractor = FeatureExtractor(filterBank = bank)
        val config = GestureConfig()

        val obs1 = LandmarkFixtures.openPalmObservation(timestampMs = 100L, wristX = 0.25f)
        extractor.extract(obs1, config)

        // 5 missed frames MUST trigger reset
        repeat(5) { extractor.onTrackingMissed() }
        assertTrue("Expected filter reset after >4 dropped frames", bank.resetCount >= 1)

        // Reappearing far away should NOT produce ghost velocity spike
        val obs2 = LandmarkFixtures.openPalmObservation(timestampMs = 300L, wristX = 0.78f)
        val extracted = extractor.extract(obs2, config)!!
        assertEquals(0f, extracted.palmVelocityX, 0.0001f)
    }
}
