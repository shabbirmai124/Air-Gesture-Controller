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
            GestureType.FINGER_GUN,
            GestureType.PEACE,
            GestureType.THREE_FINGERS,
            GestureType.FOUR_FINGERS,
            GestureType.VULCAN,
            GestureType.THUMB_UP,
            GestureType.THUMB_DOWN,
            GestureType.PINKY_UP,
            GestureType.CALL_ME,
            GestureType.ROCK_ON,
            GestureType.SPIDERMAN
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

    @Test
    fun `compact fist with thumb close to curled index classifies as FIST not PINCH`() {
        val fist = SyntheticHandPoses.poseFor(GestureType.FIST).toMutableList()
        // Force thumb tip right next to curled index tip (pinchRatio < 0.20)
        fist[4] = Vec3(fist[8].x + 0.01f, fist[8].y - 0.01f, fist[8].z)
        val classifier = GestureClassifier(GestureConfig(debounceFrames = 2, pinchEngageThreshold = 0.30f))
        val last = runStableFrames(classifier, fist, startMs = 500L, count = 6).last()
        assertEquals("Closed fist must not trigger PINCH", GestureType.FIST, last.stableGesture)
    }

    @Test
    fun `all static poses remain accurate under realistic wrist tilt rotation`() {
        fun rotatePose(points: List<Vec3>, angleDeg: Float): List<Vec3> {
            val rad = Math.toRadians(angleDeg.toDouble())
            val cosA = kotlin.math.cos(rad).toFloat()
            val sinA = kotlin.math.sin(rad).toFloat()
            val cx = 0.5f
            val cy = 0.55f
            return points.map { p ->
                val dx = p.x - cx
                val dy = p.y - cy
                Vec3(
                    x = (cx + dx * cosA - dy * sinA).coerceIn(0.02f, 0.98f),
                    y = (cy + dx * sinA + dy * cosA).coerceIn(0.02f, 0.98f),
                    z = p.z
                )
            }
        }

        val angles = listOf(-20f, 20f)
        for (angle in angles) {
            for (expected in SyntheticHandPoses.availablePoses) {
                val classifier = GestureClassifier(GestureConfig(debounceFrames = 3))
                val tilted = rotatePose(SyntheticHandPoses.poseFor(expected), angle)
                val last = runStableFrames(classifier, tilted, startMs = 1_000L, count = 7).last()
                assertEquals("Tilt ${angle}deg failed for $expected", expected, last.stableGesture)
            }
        }
    }

    @Test
    fun `brief 2-frame tracking dropout preserves pinch latch while 3 consecutive drops reset`() {
        val classifier = GestureClassifier(GestureConfig(debounceFrames = 2))
        val pinch = SyntheticHandPoses.poseFor(GestureType.PINCH)

        val engaged = runStableFrames(classifier, pinch, startMs = 100L, count = 5).last()
        assertTrue(engaged.isPinchLatched)

        // Two dropped frames should NOT break the pinch latch on the next valid frame
        classifier.processNoHand(300L, 12f, TrackingSource.CAMERA)
        classifier.processNoHand(333L, 12f, TrackingSource.CAMERA)
        val afterBriefDrop = classifier.processFrame(pinch, "Right", 366L, 12f, TrackingSource.CAMERA)
        assertTrue("Pinch should remain latched after 2 dropped frames", afterBriefDrop.isPinchLatched)

        // Three consecutive dropped frames MUST reset latch & stable gesture
        classifier.processNoHand(400L, 12f, TrackingSource.CAMERA)
        classifier.processNoHand(433L, 12f, TrackingSource.CAMERA)
        val thirdDrop = classifier.processNoHand(466L, 12f, TrackingSource.CAMERA)
        assertFalse(thirdDrop.isPinchLatched)
        assertEquals(GestureType.NONE, thirdDrop.stableGesture)
    }

    @Test
    fun `monotonic timestamp generator never duplicates or regresses`() {
        val ref = java.util.concurrent.atomic.AtomicLong(0L)
        val t1 = com.example.cv.HandTrackerEngine.nextMonotonicTimestamp(ref, 100L)
        val t2 = com.example.cv.HandTrackerEngine.nextMonotonicTimestamp(ref, 100L)
        val t3 = com.example.cv.HandTrackerEngine.nextMonotonicTimestamp(ref, 95L)
        val t4 = com.example.cv.HandTrackerEngine.nextMonotonicTimestamp(ref, 150L)
        assertTrue(t1 == 100L)
        assertTrue(t2 > t1)
        assertTrue(t3 > t2)
        assertTrue(t4 == 150L)
    }

    @Test
    fun `coordinate mapper aligns 4by3 camera buffer accurately on 9by16 portrait and 16by9 landscape`() {
        // 480x640 (3:4 portrait) inside 1080x1920 (9:16 portrait): scale = 1920/640 = 3.0 -> scaledW=1440, offsetX=-180
        val portraitFrame = FrameDimensions(width = 480, height = 640)
        val topLeft = CoordinateMapper.toCanvasOffset(Vec3(0f, 0f), 1080f, 1920f, portraitFrame, applyMirror = false)
        assertEquals(-180f, topLeft.x, 0.5f)
        assertEquals(0f, topLeft.y, 0.5f)

        // 640x480 (4:3 landscape) inside 1920x1080 (16:9 landscape): scale = 1920/640 = 3.0 -> scaledH=1440, offsetY=-180
        val landscapeFrame = FrameDimensions(width = 640, height = 480)
        val lTopLeft = CoordinateMapper.toCanvasOffset(Vec3(0f, 0f), 1920f, 1080f, landscapeFrame, applyMirror = false)
        assertEquals(0f, lTopLeft.x, 0.5f)
        assertEquals(-180f, lTopLeft.y, 0.5f)
    }

    @Test
    fun `QA-02 aspect ratio correction keeps pinch ratio isotropic across 4by3 16by9 and 9by16`() {
        val base = SyntheticHandPoses.poseFor(GestureType.PINCH, pinchGapOverride = 0.04f).toMutableList()
        val aspects = listOf(4f / 3f, 16f / 9f, 9f / 16f)
        val ratios = aspects.map { aspect ->
            // Compress x by 1/aspect to simulate raw normalized coordinates of a non-square frame
            val distorted = base.map { Vec3(0.5f + (it.x - 0.5f) / aspect, it.y, it.z) }
            val m = HandGeometry.extract(distorted, aspectRatio = aspect)
            assertNotNull(m)
            m!!.pinchRatio
        }
        val maxDiff = (ratios.maxOrNull() ?: 0f) - (ratios.minOrNull() ?: 0f)
        assertTrue("Expected isotropic pinch ratio across aspect ratios, got $ratios", maxDiff < 0.03f)
    }

    @Test
    fun `QA-04 opposite direction retraction sweep is locked out for 850ms after swipe`() {
        val classifier = GestureClassifier(
            GestureConfig(swipeVelocityThreshold = 1.6f, debounceFrames = 4, cooldownMs = 200L)
        )
        val base = SyntheticHandPoses.poseFor(GestureType.OPEN_PALM)
        val events = mutableListOf<GestureType>()
        var sawRetractionLock = false

        // Swift right swipe: 1000ms..1240ms
        for (i in 0..8) {
            val progress = i / 8f
            val shifted = SyntheticHandPoses.transform(base, offsetX = (progress - 0.5f) * 0.44f)
            val out = classifier.processFrame(shifted, "Right", 1000L + i * 30L, 6f, TrackingSource.CAMERA)
            out.committedEvent?.let { events.add(it) }
            if (out.retractionLockRemainingMs > 0L) sawRetractionLock = true
        }
        assertEquals(1, events.count { it == GestureType.SWIPE_RIGHT })
        assertTrue("Expected active retraction lock timer after swipe", sawRetractionLock)

        // Immediate opposite return sweep left (within 850ms lockout window)
        for (i in 0..8) {
            val progress = i / 8f
            val shifted = SyntheticHandPoses.transform(base, offsetX = (0.5f - progress) * 0.44f)
            val out = classifier.processFrame(shifted, "Right", 1300L + i * 30L, 6f, TrackingSource.CAMERA)
            out.committedEvent?.let { events.add(it) }
        }
        assertEquals("Opposite swipe within 850ms must be suppressed", 0, events.count { it == GestureType.SWIPE_LEFT })
    }

    @Test
    fun `QA-05 conversational rapidly alternating poses produce zero unintended commits`() {
        val classifier = GestureClassifier(GestureConfig(debounceFrames = 4, cooldownMs = 450L))
        val cycle = listOf(
            GestureType.OPEN_PALM,
            GestureType.FIST,
            GestureType.POINT,
            GestureType.THUMB_UP,
            GestureType.ROCK_ON,
            GestureType.PEACE
        )
        val commits = mutableListOf<GestureType>()
        for (i in 0 until 40) {
            val pose = SyntheticHandPoses.poseFor(cycle[i % cycle.size])
            val out = classifier.processFrame(pose, "Right", 1000L + i * 33L, 8f, TrackingSource.CAMERA)
            out.committedEvent?.let { commits.add(it) }
        }
        assertTrue("Conversational noise must produce zero commits, got $commits", commits.isEmpty())
    }

    @Test
    fun `QA-06 continuous drag deadband and rate limit constants enforce safe throttling`() {
        assertEquals(2.5f, com.example.ui.GestureViewModel.CONTINUOUS_DEADBAND_PCT, 0.001f)
        assertTrue(com.example.ui.GestureViewModel.CONTINUOUS_UPDATE_MIN_INTERVAL_MS >= 55L)
        assertEquals(15_000L, com.example.ui.GestureViewModel.IDLE_AUTO_SLEEP_MS)
    }

    @Test
    fun `QA-07 six frame tracking dropout flushes filters sets dropoutReset and prevents reentry swipe`() {
        val classifier = GestureClassifier(GestureConfig(debounceFrames = 2, swipeVelocityThreshold = 1.6f))
        val pinch = SyntheticHandPoses.poseFor(GestureType.PINCH)
        val engaged = runStableFrames(classifier, pinch, startMs = 100L, count = 5).last()
        assertTrue(engaged.isPinchLatched)

        var sawDropoutReset = false
        var lastDrop = engaged
        for (i in 0 until 6) {
            lastDrop = classifier.processNoHand(400L + i * 33L, 12f, TrackingSource.CAMERA)
            if (lastDrop.dropoutReset) sawDropoutReset = true
        }
        assertTrue("Expected dropoutReset flag to trip during 6-frame dropout", sawDropoutReset)
        assertFalse(lastDrop.isPinchLatched)
        assertEquals(com.example.engine.EngineState.IDLE, lastDrop.engineState)

        // Re-enter at opposite side of frame immediately after dropout -> must NOT trigger phantom swipe
        val shiftedReentry = SyntheticHandPoses.transform(SyntheticHandPoses.poseFor(GestureType.OPEN_PALM), offsetX = 0.30f)
        val reentry = classifier.processFrame(shiftedReentry, "Right", 650L, 10f, TrackingSource.CAMERA)
        assertNull("Re-entry after dropout must not fire a swipe", reentry.committedEvent?.takeIf { it.isDirectionalSwipe })
    }

    @Test
    fun `QA-09 low light jitter burst and intermittent drops produce zero phantom swipes`() {
        val classifier = GestureClassifier(GestureConfig(debounceFrames = 4, swipeVelocityThreshold = 1.6f))
        val base = SyntheticHandPoses.poseFor(GestureType.OPEN_PALM)
        val swipes = mutableListOf<GestureType>()
        for (i in 0 until 60) {
            val out = if (i % 9 == 0) {
                classifier.processNoHand(1000L + i * 33L, 22f, TrackingSource.CAMERA)
            } else {
                val noisy = SyntheticHandPoses.transform(base, jitterAmplitude = 0.025f)
                classifier.processFrame(noisy, "Right", 1000L + i * 33L, 22f, TrackingSource.CAMERA)
            }
            out.committedEvent?.takeIf { it.isDirectionalSwipe }?.let { swipes.add(it) }
        }
        assertTrue("Low-light jitter should not produce phantom swipes, got $swipes", swipes.isEmpty())
    }

    @Test
    fun `QA-10 out of zone upper reach is suppressed by Spatial Active Zone gate`() {
        val classifier = GestureClassifier(
            GestureConfig(activeZoneEnabled = true, activeZoneTop = 0.28f, debounceFrames = 2)
        )
        // Push palm high above activeZoneTop (0.28)
        val highHand = SyntheticHandPoses.transform(SyntheticHandPoses.poseFor(GestureType.FIST), offsetY = -0.45f)
        val frames = runStableFrames(classifier, highHand, startMs = 1000L, count = 6)
        assertTrue("High reach must be flagged outside active zone", frames.all { !it.isInActiveZone })
        assertTrue("Out-of-zone hand must produce zero commits", frames.all { it.committedEvent == null })
    }

    @Test
    fun `QA-11 short two frame fist resets cleanly while sustained fist commits once`() {
        val classifier = GestureClassifier(GestureConfig(debounceFrames = 4, cooldownMs = 500L))
        val palm = SyntheticHandPoses.poseFor(GestureType.OPEN_PALM)
        val fist = SyntheticHandPoses.poseFor(GestureType.FIST)

        runStableFrames(classifier, palm, startMs = 100L, count = 6)
        // Brief 2-frame fist blip (< debounceFrames=4)
        val blip1 = classifier.processFrame(fist, "Right", 700L, 6f, TrackingSource.CAMERA)
        val blip2 = classifier.processFrame(fist, "Right", 733L, 6f, TrackingSource.CAMERA)
        assertNull(blip1.committedEvent)
        assertNull(blip2.committedEvent)
        assertEquals(GestureType.OPEN_PALM, blip2.stableGesture)

        // Now hold fist for 6 frames -> must commit exactly once
        val sustainedCommits = runStableFrames(classifier, fist, startMs = 800L, count = 6).mapNotNull { it.committedEvent }
        assertEquals(listOf(GestureType.FIST), sustainedCommits)
    }

    @Test
    fun `QA-12 four state machine progresses cleanly from IDLE through ARMED to ACTIVE and COOLDOWN`() {
        val classifier = GestureClassifier(GestureConfig(debounceFrames = 3, cooldownMs = 450L))
        val empty = classifier.processNoHand(100L, 8f, TrackingSource.CAMERA)
        assertEquals(com.example.engine.EngineState.IDLE, empty.engineState)

        val palm = SyntheticHandPoses.poseFor(GestureType.OPEN_PALM)
        val frame1 = classifier.processFrame(palm, "Right", 200L, 8f, TrackingSource.CAMERA)
        assertEquals(com.example.engine.EngineState.ARMED, frame1.engineState)

        val frames = runStableFrames(classifier, palm, startMs = 233L, count = 6)
        assertTrue(
            "Expected ACTIVE or COOLDOWN after debounce completes, got ${frames.map { it.engineState }}",
            frames.any { it.engineState == com.example.engine.EngineState.COOLDOWN }
        )
    }

    @Test
    fun `fast default config commits gesture in two frames and preserves dual hand data`() {
        val defaultCfg = GestureConfig()
        assertEquals(2, defaultCfg.debounceFrames)
        assertEquals(220L, defaultCfg.cooldownMs)
        val classifier = GestureClassifier(defaultCfg)
        val fist = SyntheticHandPoses.poseFor(GestureType.FIST)
        val f1 = classifier.processFrame(fist, "Right", 1000L, 8f, TrackingSource.CAMERA)
        val f2 = classifier.processFrame(fist, "Right", 1033L, 8f, TrackingSource.CAMERA)
        assertNull(f1.committedEvent)
        assertEquals(GestureType.FIST, f2.committedEvent)

        val rawTwo = com.example.cv.RawHandDetection(
            landmarks = fist,
            handedness = "Right",
            frameWidth = 320,
            frameHeight = 240,
            latencyMs = 10f,
            timestampMs = 1033L,
            isFrontCamera = true,
            allHands = listOf(
                com.example.cv.DetectedHandData(fist, "Right"),
                com.example.cv.DetectedHandData(SyntheticHandPoses.poseFor(GestureType.OPEN_PALM), "Left")
            )
        )
        assertEquals(2, rawTwo.allHands.size)
        assertEquals("Left", rawTwo.allHands[1].handedness)
    }

    @Test
    fun `relaxed pinky OK sign and loose fist classify with zero pinch confusion`() {
        // 1. Loose fist: pinky slightly opened (~HALF), thumb tip tucked near index tip
        val looseFist = SyntheticHandPoses.poseFor(GestureType.FIST).toMutableList()
        looseFist[4] = Vec3(looseFist[8].x + 0.01f, looseFist[8].y - 0.01f, looseFist[8].z)
        // Relax pinky partway so it is HALF instead of strictly CURLED
        looseFist[18] = Vec3(0.66f, 0.56f, -0.02f)
        looseFist[19] = Vec3(0.68f, 0.54f, -0.03f)
        looseFist[20] = Vec3(0.69f, 0.56f, -0.04f)
        val fistClassifier = GestureClassifier(GestureConfig(debounceFrames = 2, pinchEngageThreshold = 0.30f))
        val fistOut = runStableFrames(fistClassifier, looseFist, startMs = 500L, count = 6).last()
        assertEquals("Loose fist with thumb near index must stay FIST", GestureType.FIST, fistOut.stableGesture)

        // 2. OK sign with slightly relaxed pinky (HALF) must still classify as OK_SIGN, not PINCH
        val relaxedOk = SyntheticHandPoses.poseFor(GestureType.OK_SIGN).toMutableList()
        relaxedOk[19] = Vec3(0.71f, 0.44f, -0.02f)
        relaxedOk[20] = Vec3(0.72f, 0.41f, -0.04f)
        val okClassifier = GestureClassifier(GestureConfig(debounceFrames = 2, pinchEngageThreshold = 0.32f))
        val okOut = runStableFrames(okClassifier, relaxedOk, startMs = 1000L, count = 6).last()
        assertEquals("OK sign with relaxed pinky must classify as OK_SIGN", GestureType.OK_SIGN, okOut.stableGesture)
    }

    @Test
    fun `swipe clears stale static votes so no ghost pose fires after swipe`() {
        val classifier = GestureClassifier(
            GestureConfig(swipeVelocityThreshold = 1.5f, debounceFrames = 3, cooldownMs = 200L)
        )
        val base = SyntheticHandPoses.poseFor(GestureType.OPEN_PALM)
        // Pre-seed one vote of OPEN_PALM without completing debounce
        classifier.processFrame(base, "Right", 900L, 6f, TrackingSource.CAMERA)

        // Now perform swift right swipe
        var sawSwipe = false
        var ghostCommitAfterSwipe: GestureType? = null
        for (i in 0..8) {
            val p = i / 8f
            val shifted = SyntheticHandPoses.transform(base, offsetX = (p - 0.5f) * 0.46f)
            val out = classifier.processFrame(shifted, "Right", 1000L + i * 30L, 6f, TrackingSource.CAMERA)
            if (out.committedEvent == GestureType.SWIPE_RIGHT) {
                sawSwipe = true
            } else if (sawSwipe && out.committedEvent == GestureType.OPEN_PALM) {
                ghostCommitAfterSwipe = out.committedEvent
            }
        }
        assertTrue("Expected SWIPE_RIGHT commit", sawSwipe)
        assertNull("Stale OPEN_PALM vote must not fire immediately after swipe", ghostCommitAfterSwipe)
    }

    @Test
    fun `four fingers and pinky up classify accurately with high confidence`() {
        val c4 = GestureClassifier(GestureConfig(debounceFrames = 2))
        val out4 = runStableFrames(c4, SyntheticHandPoses.poseFor(GestureType.FOUR_FINGERS), startMs = 200L, count = 6).last()
        assertEquals(GestureType.FOUR_FINGERS, out4.stableGesture)
        assertTrue("FOUR_FINGERS confidence too low: ${out4.confidence}", out4.confidence >= 0.77f)

        val cP = GestureClassifier(GestureConfig(debounceFrames = 2))
        val outP = runStableFrames(cP, SyntheticHandPoses.poseFor(GestureType.PINKY_UP), startMs = 600L, count = 6).last()
        assertEquals(GestureType.PINKY_UP, outP.stableGesture)
        assertTrue("PINKY_UP confidence too low: ${outP.confidence}", outP.confidence >= 0.78f)
    }

    @Test
    fun `all 16 static poses are pairwise orthogonal and vulcan spread exceeds neighbors`() {
        assertEquals("Expected 16 static poses", 16, SyntheticHandPoses.availablePoses.size)
        val seen = mutableSetOf<GestureType>()
        for (expected in SyntheticHandPoses.availablePoses) {
            val classifier = GestureClassifier(GestureConfig(debounceFrames = 3))
            val out = runStableFrames(classifier, SyntheticHandPoses.poseFor(expected), startMs = 1_000L, count = 8).last()
            assertEquals("Pose collision for $expected", expected, out.stableGesture)
            assertTrue("Confidence for $expected too low: ${out.confidence}", out.confidence >= 0.75f)
            assertTrue("Duplicate classification for $expected", seen.add(out.stableGesture))
        }
        val vulcanMetrics = HandGeometry.extract(SyntheticHandPoses.poseFor(GestureType.VULCAN))
        assertNotNull(vulcanMetrics)
        assertTrue(
            "Vulcan middle-ring spread (${vulcanMetrics!!.middleRingSpread}) must beat index-middle (${vulcanMetrics.indexMiddleSpread}) * 1.38",
            vulcanMetrics.middleRingSpread >= vulcanMetrics.indexMiddleSpread * 1.38f
        )
    }

    @Test
    fun `hand expand and contract detect aperture spread, palm scale zoom, and thumb-index span`() {
        // 1. Scale zoom forward -> HAND_EXPAND
        val scaleExpClassifier = GestureClassifier(GestureConfig(debounceFrames = 3))
        val basePalm = SyntheticHandPoses.poseFor(GestureType.OPEN_PALM)
        val scaleExpEvents = mutableListOf<GestureType>()
        for (i in 0..12) {
            val s = 0.78f + (i / 12f) * 0.44f // 0.78 -> 1.22 over ~400ms
            val scaled = SyntheticHandPoses.transform(basePalm, scaleFactor = s)
            scaleExpClassifier.processFrame(scaled, "Right", 1_000L + i * 33L, 8f, TrackingSource.CAMERA)
                .committedEvent?.let { scaleExpEvents.add(it) }
        }
        assertTrue("Expected HAND_EXPAND from scale zoom forward, got $scaleExpEvents", scaleExpEvents.contains(GestureType.HAND_EXPAND))

        // 2. Scale zoom back -> HAND_CONTRACT
        val scaleCtrClassifier = GestureClassifier(GestureConfig(debounceFrames = 3))
        val scaleCtrEvents = mutableListOf<GestureType>()
        for (i in 0..12) {
            val s = 1.22f - (i / 12f) * 0.44f // 1.22 -> 0.78 over ~400ms
            val scaled = SyntheticHandPoses.transform(basePalm, scaleFactor = s)
            scaleCtrClassifier.processFrame(scaled, "Right", 2_000L + i * 33L, 8f, TrackingSource.CAMERA)
                .committedEvent?.let { scaleCtrEvents.add(it) }
        }
        assertTrue("Expected HAND_CONTRACT from scale zoom back, got $scaleCtrEvents", scaleCtrEvents.contains(GestureType.HAND_CONTRACT))

        // 3. Thumb-index caliper expand -> HAND_EXPAND & contract -> HAND_CONTRACT
        fun palmWithThumbIndexRatio(targetRatio: Float): List<Vec3> {
            val pts = basePalm.toMutableList()
            val palmLen = HandGeometry.distance3D(pts[0], pts[9])
            pts[8] = Vec3(pts[4].x + palmLen * targetRatio, pts[4].y - palmLen * 0.3f, pts[4].z)
            return pts
        }
        val pinchExpClassifier = GestureClassifier(GestureConfig(debounceFrames = 3))
        val pinchExpEvents = mutableListOf<GestureType>()
        for (i in 0..12) {
            val ratio = 0.50f + (i / 12f) * 0.65f // 0.50 -> 1.15 over ~400ms
            pinchExpClassifier.processFrame(palmWithThumbIndexRatio(ratio), "Right", 3_000L + i * 33L, 8f, TrackingSource.CAMERA)
                .committedEvent?.let { pinchExpEvents.add(it) }
        }
        assertTrue("Expected HAND_EXPAND from thumb-index spread, got $pinchExpEvents", pinchExpEvents.contains(GestureType.HAND_EXPAND))

        val pinchCtrClassifier = GestureClassifier(GestureConfig(debounceFrames = 3))
        val pinchCtrEvents = mutableListOf<GestureType>()
        for (i in 0..12) {
            val ratio = 1.15f - (i / 12f) * 0.65f // 1.15 -> 0.50 over ~400ms
            pinchCtrClassifier.processFrame(palmWithThumbIndexRatio(ratio), "Right", 4_000L + i * 33L, 8f, TrackingSource.CAMERA)
                .committedEvent?.let { pinchCtrEvents.add(it) }
        }
        assertTrue("Expected HAND_CONTRACT from thumb-index contract, got $pinchCtrEvents", pinchCtrEvents.contains(GestureType.HAND_CONTRACT))

        // 4. Static hand must NEVER fire HAND_EXPAND or HAND_CONTRACT
        val staticClassifier = GestureClassifier(GestureConfig(debounceFrames = 3))
        val staticEvents = runStableFrames(staticClassifier, basePalm, startMs = 5_000L, count = 12)
            .mapNotNull { it.committedEvent }
            .filter { it == GestureType.HAND_EXPAND || it == GestureType.HAND_CONTRACT }
        assertTrue("Static palm must never fire expand/contract, got $staticEvents", staticEvents.isEmpty())
    }

    @Test
    fun `global index pointer sensitivity mapping preserves center and clamps edges`() {
        val center = com.example.ui.GestureViewModel.mapIndexTipToScreen(0.5f, 0.5f, sensitivity = 1.5f)
        assertEquals(0.5f, center.first, 0.001f)
        assertEquals(0.5f, center.second, 0.001f)

        val rightEdge = com.example.ui.GestureViewModel.mapIndexTipToScreen(0.95f, 0.05f, sensitivity = 1.8f)
        assertEquals(0.99f, rightEdge.first, 0.001f)
        assertEquals(0.01f, rightEdge.second, 0.001f)
    }
}
