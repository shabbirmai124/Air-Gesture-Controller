package com.example

import com.example.cv.CoordinateMapper
import com.example.cv.FrameDimensions
import com.example.engine.GestureClassifier
import com.example.engine.GestureConfig
import com.example.engine.GestureType
import com.example.engine.HandGeometry
import com.example.engine.HandLandmarkSmoother
import com.example.engine.OneEuroFilter1D
import com.example.engine.SyntheticHandPoses
import com.example.engine.TrackingSource
import com.example.engine.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.sqrt

class GestureEngineTest {

    private fun runStableFrames(
        classifier: GestureClassifier,
        landmarks: List<Vec3>,
        startMs: Long,
        count: Int = 8,
        stepMs: Long = 33L
    ) = (0 until count).map { i ->
        classifier.processFrame(
            rawLandmarks = landmarks,
            handedness = "Right",
            timestampMs = startMs + i * stepMs,
            inferenceLatencyMs = 8.0f,
            source = TrackingSource.SIMULATION
        )
    }

    @Test
    fun `all 10 synthetic static poses classify with exact accuracy and high confidence`() {
        var t = 1_000L
        for (expected in SyntheticHandPoses.availablePoses) {
            val classifier = GestureClassifier(GestureConfig(debounceFrames = 4, cooldownMs = 150L))
            val pose = SyntheticHandPoses.poseFor(expected)
            val frames = runStableFrames(classifier, pose, startMs = t, count = 8)
            val last = frames.last()
            assertEquals("Expected $expected", expected, last.stableGesture)
            assertTrue("Confidence for $expected should be >= 0.75 but was ${last.confidence}", last.confidence >= 0.75f)
            t += 1_000L
        }
    }

    @Test
    fun `scale invariance across hand distances 65pct to 135pct`() {
        val scales = listOf(0.65f, 1.0f, 1.35f)
        val posesToCheck = listOf(
            GestureType.OPEN_PALM,
            GestureType.PINCH,
            GestureType.OK_SIGN,
            GestureType.FIST,
            GestureType.POINT,
            GestureType.PEACE,
            GestureType.THREE_FINGERS,
            GestureType.THUMB_UP,
            GestureType.THUMB_DOWN,
            GestureType.ROCK_ON
        )
        for (scale in scales) {
            for (expected in posesToCheck) {
                val classifier = GestureClassifier(GestureConfig(debounceFrames = 3))
                val scaled = SyntheticHandPoses.transform(
                    landmarks = SyntheticHandPoses.poseFor(expected),
                    scaleFactor = scale
                )
                val last = runStableFrames(classifier, scaled, startMs = 1_000L, count = 7).last()
                assertEquals("Scale $scale failed for $expected", expected, last.stableGesture)
            }
        }
    }

    @Test
    fun `hand geometry joint angles and extended masks are mathematically exact`() {
        val ninety = HandGeometry.jointAngleDegrees(Vec3(0f, 1f, 0f), Vec3(0f, 0f, 0f), Vec3(1f, 0f, 0f))
        assertEquals(90f, ninety, 0.1f)

        val straight = HandGeometry.jointAngleDegrees(Vec3(0f, 0f, 0f), Vec3(0f, 1f, 0f), Vec3(0f, 2f, 0f))
        assertEquals(180f, straight, 0.1f)

        val openMetrics = HandGeometry.extract(SyntheticHandPoses.poseFor(GestureType.OPEN_PALM))
        assertNotNull(openMetrics)
        assertEquals("11111", openMetrics!!.extendedMask)
        assertEquals(5, openMetrics.extendedCount)

        val fistMetrics = HandGeometry.extract(SyntheticHandPoses.poseFor(GestureType.FIST))
        assertNotNull(fistMetrics)
        assertEquals("00000", fistMetrics!!.extendedMask)
        assertEquals(0, fistMetrics.extendedCount)
    }

    @Test
    fun `one euro filter strongly attenuates resting jitter while tracking fast steps`() {
        val filter = OneEuroFilter1D(minCutoff = 1.0f, beta = 0.04f)
        val rawSamples = mutableListOf<Float>()
        val smoothSamples = mutableListOf<Float>()

        // Alternating +/-0.04 high-frequency jitter around 0.50
        for (i in 0 until 60) {
            val raw = 0.50f + if (i % 2 == 0) 0.04f else -0.04f
            val filtered = filter.filter(raw, timestampMs = i * 33L)
            if (i >= 10) {
                rawSamples.add(raw - 0.50f)
                smoothSamples.add(filtered - 0.50f)
            }
        }
        val rawRms = sqrt(rawSamples.map { it * it }.average().toFloat())
        val smoothRms = sqrt(smoothSamples.map { it * it }.average().toFloat())
        assertTrue("Expected smooth RMS ($smoothRms) < 45% of raw RMS ($rawRms)", smoothRms < rawRms * 0.45f)

        // Fast step jump to 0.90 should converge smoothly within ~10 frames
        var latest = 0f
        for (i in 60 until 75) {
            latest = filter.filter(0.90f, timestampMs = i * 33L)
        }
        assertTrue("Expected step response near 0.90, got $latest", abs(latest - 0.90f) < 0.08f)
    }

    @Test
    fun `landmark smoother preserves 21 points and resets safely`() {
        val smoother = HandLandmarkSmoother()
        val pose = SyntheticHandPoses.poseFor(GestureType.POINT)
        val out = smoother.smooth(pose, 100L)
        assertEquals(21, out.size)
        smoother.reset()
        val out2 = smoother.smooth(pose, 200L)
        assertEquals(pose[8].x, out2[8].x, 0.0001f)
    }

    @Test
    fun `pinch hysteresis deadband prevents chatter between engage and release`() {
        val cfg = GestureConfig(
            pinchEngageThreshold = 0.30f,
            pinchReleaseThreshold = 0.44f,
            debounceFrames = 2
        )
        val classifier = GestureClassifier(cfg)

        fun poseWithExactPinchRatio(targetRatio: Float): List<Vec3> {
            val base = SyntheticHandPoses.poseFor(GestureType.PINCH, pinchGapOverride = 0.02f).toMutableList()
            val palm = HandGeometry.distance3D(base[0], base[9])
            val anchor = base[4]
            base[8] = Vec3(anchor.x + palm * targetRatio, anchor.y, anchor.z)
            return base
        }

        // Start in deadband (0.37): must remain UNLATCHED
        val deadbandOpen = runStableFrames(classifier, poseWithExactPinchRatio(0.37f), 0L, count = 6).last()
        assertFalse("Deadband from open must stay unlatched", deadbandOpen.isPinchLatched)

        // Drop below engage (0.22): must LATCH
        val engaged = runStableFrames(classifier, poseWithExactPinchRatio(0.22f), 500L, count = 6).last()
        assertTrue("Ratio 0.22 must latch pinch", engaged.isPinchLatched)

        // Return to deadband (0.37): must STAY LATCHED
        val deadbandLatched = runStableFrames(classifier, poseWithExactPinchRatio(0.37f), 1000L, count = 6).last()
        assertTrue("Deadband from latched must stay latched", deadbandLatched.isPinchLatched)

        // Rise above release (0.52): must RELEASE
        val released = runStableFrames(classifier, poseWithExactPinchRatio(0.52f), 1500L, count = 6).last()
        assertFalse("Ratio 0.52 must release pinch", released.isPinchLatched)
    }

    @Test
    fun `debounce rejects single rogue frame flicker`() {
        val classifier = GestureClassifier(GestureConfig(debounceFrames = 5, cooldownMs = 150L))
        val palm = SyntheticHandPoses.poseFor(GestureType.OPEN_PALM)
        val fist = SyntheticHandPoses.poseFor(GestureType.FIST)

        runStableFrames(classifier, palm, 0L, count = 8)
        // Single rogue fist frame must NOT flip stable gesture
        val flicker = classifier.processFrame(fist, "Right", 300L, 6f, TrackingSource.SIMULATION)
        assertEquals(GestureType.OPEN_PALM, flicker.stableGesture)
        assertNull(flicker.committedEvent)
    }

    @Test
    fun `cooldown suppresses rapid re-triggers`() {
        val classifier = GestureClassifier(GestureConfig(debounceFrames = 2, cooldownMs = 500L))
        val palm = SyntheticHandPoses.poseFor(GestureType.OPEN_PALM)
        val fist = SyntheticHandPoses.poseFor(GestureType.FIST)

        val firstCommit = runStableFrames(classifier, palm, 100L, count = 4).mapNotNull { it.committedEvent }.firstOrNull()
        assertEquals(GestureType.OPEN_PALM, firstCommit)

        // Only 100ms later: stable gesture may switch, but committedEvent MUST be suppressed by cooldown
        val duringCooldown = runStableFrames(classifier, fist, 260L, count = 3).mapNotNull { it.committedEvent }
        assertTrue("Expected no committed event during 500ms cooldown, got $duringCooldown", duringCooldown.isEmpty())
    }

    @Test
    fun `directional swipe detection fires accurately for all 4 directions and rejects zigzag`() {
        val directions = listOf(
            Triple(GestureType.SWIPE_RIGHT, 1f, 0f),
            Triple(GestureType.SWIPE_LEFT, -1f, 0f),
            Triple(GestureType.SWIPE_UP, 0f, -1f),
            Triple(GestureType.SWIPE_DOWN, 0f, 1f)
        )

        for ((expected, dxDir, dyDir) in directions) {
            val classifier = GestureClassifier(GestureConfig(swipeVelocityThreshold = 1.6f, debounceFrames = 4))
            val base = SyntheticHandPoses.poseFor(GestureType.OPEN_PALM)
            val events = mutableListOf<GestureType>()
            // Move palm swiftly over 240ms
            for (i in 0..8) {
                val progress = i / 8f
                val shifted = SyntheticHandPoses.transform(
                    landmarks = base,
                    offsetX = dxDir * (progress - 0.5f) * 0.42f,
                    offsetY = dyDir * (progress - 0.5f) * 0.42f
                )
                val out = classifier.processFrame(shifted, "Right", 1000L + i * 30L, 6f, TrackingSource.SIMULATION)
                out.committedEvent?.let { events.add(it) }
            }
            assertTrue("Expected $expected in $events", events.contains(expected))
        }

        // Low-linearity zigzag should NOT trigger any swipe
        val zigzagClassifier = GestureClassifier(GestureConfig(swipeVelocityThreshold = 1.5f))
        val base = SyntheticHandPoses.poseFor(GestureType.OPEN_PALM)
        val zigzagEvents = mutableListOf<GestureType>()
        for (i in 0..8) {
            val x = if (i % 2 == 0) -0.18f else 0.18f
            val shifted = SyntheticHandPoses.transform(base, offsetX = x)
            val out = zigzagClassifier.processFrame(shifted, "Right", 2000L + i * 30L, 6f, TrackingSource.SIMULATION)
            out.committedEvent?.let { if (it.isDirectionalSwipe) zigzagEvents.add(it) }
        }
        assertTrue("Zigzag should not fire swipe, got $zigzagEvents", zigzagEvents.isEmpty())
    }

    @Test
    fun `coordinate mapper handles fill center crop and mirroring cleanly`() {
        val frame = FrameDimensions(width = 480, height = 640, isFrontCamera = true, mirrorHorizontal = true)
        val center = CoordinateMapper.toCanvasOffset(Vec3(0.5f, 0.5f), 1080f, 1920f, frame, applyMirror = false)
        assertEquals(540f, center.x, 0.5f)
        assertEquals(960f, center.y, 0.5f)

        val leftMirrored = CoordinateMapper.toCanvasOffset(Vec3(0.2f, 0.5f), 1000f, 1000f, FrameDimensions(100, 100), applyMirror = true)
        assertEquals(800f, leftMirrored.x, 0.5f)
    }
}
