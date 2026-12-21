package com.example.engine

import kotlin.math.abs
import kotlin.math.hypot

/**
 * Full temporal gesture classification state machine:
 * - One-Euro adaptive landmark smoothing
 * - Scale-invariant geometric classification
 * - Dual-threshold pinch hysteresis (prevents chatter)
 * - Circular palm-center motion tracker for directional swipes with linearity check
 * - Majority-vote multi-frame debounce window
 * - Configurable discrete action cooldown timer
 */
class GestureClassifier(
    private var config: GestureConfig = GestureConfig()
) {
    private val smoother = HandLandmarkSmoother(
        minCutoff = config.oneEuroMinCutoff,
        beta = config.oneEuroBeta
    )

    private data class MotionSample(val x: Float, val y: Float, val tMs: Long)

    private val motionHistory = ArrayDeque<MotionSample>(18)
    private val voteWindow = ArrayDeque<GestureType>(12)

    private var pinchLatched = false
    private var stableGesture: GestureType = GestureType.NONE
    private var lastCommitTimeMs: Long = Long.MIN_VALUE / 4
    private var lastSwipeTimeMs: Long = Long.MIN_VALUE / 4
    private var lastDetectedSwipe: GestureType = GestureType.NONE

    private var lastRawIndexTip: Vec3? = null
    private var lastSmoothIndexTip: Vec3? = null
    private var lastTimestampMs: Long = 0L
    private var lastFps: Float = 0f
    private var noHandStreak: Int = 0

    fun updateConfig(newConfig: GestureConfig) {
        config = newConfig
        smoother.updateParams(newConfig.oneEuroMinCutoff, newConfig.oneEuroBeta)
    }

    fun reset() {
        smoother.reset()
        motionHistory.clear()
        voteWindow.clear()
        pinchLatched = false
        stableGesture = GestureType.NONE
        lastRawIndexTip = null
        lastSmoothIndexTip = null
        lastTimestampMs = 0L
        lastDetectedSwipe = GestureType.NONE
        noHandStreak = 0
    }

    fun processNoHand(timestampMs: Long, inferenceLatencyMs: Float, source: TrackingSource): GestureFrameOutput {
        updateFps(timestampMs)
        noHandStreak += 1
        // Grace period for 1-2 dropped frames during fast real-world motion so pinch drags don't stutter
        if (noHandStreak >= NO_HAND_RESET_FRAMES) {
            motionHistory.clear()
            voteWindow.clear()
            pinchLatched = false
            stableGesture = GestureType.NONE
            lastRawIndexTip = null
            lastSmoothIndexTip = null
        }
        val cooldownRem = (config.cooldownMs - (timestampMs - lastCommitTimeMs)).coerceAtLeast(0L)
        return GestureFrameOutput(
            timestampMs = timestampMs,
            source = source,
            handedness = "—",
            rawLandmarks = emptyList(),
            smoothedLandmarks = emptyList(),
            metrics = null,
            rawGesture = GestureType.NONE,
            stableGesture = GestureType.NONE,
            committedEvent = null,
            confidence = 0f,
            isPinchLatched = false,
            debounceProgress = 0f,
            cooldownRemainingMs = cooldownRem,
            swipe = SwipeTelemetry(lastDetectedSwipe = lastDetectedSwipe),
            inferenceLatencyMs = inferenceLatencyMs,
            fps = lastFps,
            rawTipSpeed = 0f,
            filteredTipSpeed = 0f
        )
    }

    fun processFrame(
        rawLandmarks: List<Vec3>,
        handedness: String,
        timestampMs: Long,
        inferenceLatencyMs: Float,
        source: TrackingSource
    ): GestureFrameOutput {
        if (rawLandmarks.size != 21) {
            return processNoHand(timestampMs, inferenceLatencyMs, source)
        }
        noHandStreak = 0

        val dtSec = if (lastTimestampMs > 0L) {
            ((timestampMs - lastTimestampMs).coerceIn(4L, 250L)) / 1000f
        } else {
            1f / 30f
        }
        updateFps(timestampMs)

        val smoothed = smoother.smooth(rawLandmarks, timestampMs)
        val metrics = HandGeometry.extract(smoothed)
            ?: return processNoHand(timestampMs, inferenceLatencyMs, source)

        // Raw vs smoothed index tip speed for live filter oscilloscope
        val rawSpeed = lastRawIndexTip?.let { prev ->
            HandGeometry.distance2D(rawLandmarks[8], prev) / dtSec
        } ?: 0f
        val smoothSpeed = lastSmoothIndexTip?.let { prev ->
            HandGeometry.distance2D(smoothed[8], prev) / dtSec
        } ?: 0f
        lastRawIndexTip = rawLandmarks[8]
        lastSmoothIndexTip = smoothed[8]

        // 1. Update dual-threshold hysteresis pinch state
        pinchLatched = if (pinchLatched) {
            metrics.pinchRatio < config.pinchReleaseThreshold
        } else {
            metrics.pinchRatio < config.pinchEngageThreshold
        }

        // 2. Track palm center trajectory for directional swipes
        val swipeTelemetry = detectSwipe(metrics.palmCenter, metrics.palmWidth, timestampMs)

        // 3. Static geometric classification
        val (staticGesture, staticConfidence) = classifyStaticPose(metrics, pinchLatched)

        // 4. Swipe priority check (fires discrete swipe immediately with refractory period)
        val isSwipeEvent = swipeTelemetry.lastDetectedSwipe != GestureType.NONE &&
            (timestampMs - lastSwipeTimeMs) >= 650L &&
            swipeTelemetry.speedPalmPerSec >= config.swipeVelocityThreshold &&
            swipeTelemetry.linearity >= 0.78f

        var committedEvent: GestureType? = null
        val cooldownRem: Long

        if (isSwipeEvent) {
            val swipeGesture = swipeTelemetry.lastDetectedSwipe
            lastSwipeTimeMs = timestampMs
            lastCommitTimeMs = timestampMs
            lastDetectedSwipe = swipeGesture
            committedEvent = swipeGesture
            motionHistory.clear()
            cooldownRem = config.cooldownMs
            return GestureFrameOutput(
                timestampMs = timestampMs,
                source = source,
                handedness = handedness,
                rawLandmarks = rawLandmarks,
                smoothedLandmarks = smoothed,
                metrics = metrics,
                rawGesture = swipeGesture,
                stableGesture = swipeGesture,
                committedEvent = committedEvent,
                confidence = (0.78f + (swipeTelemetry.linearity - 0.70f) * 0.65f).coerceIn(0.75f, 0.99f),
                isPinchLatched = pinchLatched,
                debounceProgress = 1f,
                cooldownRemainingMs = cooldownRem,
                swipe = swipeTelemetry,
                inferenceLatencyMs = inferenceLatencyMs,
                fps = lastFps,
                rawTipSpeed = rawSpeed,
                filteredTipSpeed = smoothSpeed
            )
        }

        // 5. Multi-frame majority-vote debounce window
        val windowSize = config.debounceFrames.coerceIn(2, 10)
        voteWindow.addLast(staticGesture)
        while (voteWindow.size > windowSize) {
            voteWindow.removeFirst()
        }

        val matchingVotes = voteWindow.count { it == staticGesture }
        val debounceProgress = (matchingVotes.toFloat() / windowSize.toFloat()).coerceIn(0f, 1f)
        val thresholdVotes = ((windowSize * 0.75f).toInt()).coerceAtLeast(2)

        cooldownRem = (config.cooldownMs - (timestampMs - lastCommitTimeMs)).coerceAtLeast(0L)

        if (matchingVotes >= thresholdVotes && staticGesture != stableGesture) {
            stableGesture = staticGesture
            if (staticGesture != GestureType.NONE && cooldownRem == 0L) {
                committedEvent = staticGesture
                lastCommitTimeMs = timestampMs
            }
        }

        val finalConfidence = (staticConfidence * (0.65f + 0.35f * debounceProgress)).coerceIn(0f, 0.99f)

        return GestureFrameOutput(
            timestampMs = timestampMs,
            source = source,
            handedness = handedness,
            rawLandmarks = rawLandmarks,
            smoothedLandmarks = smoothed,
            metrics = metrics,
            rawGesture = staticGesture,
            stableGesture = stableGesture,
            committedEvent = committedEvent,
            confidence = finalConfidence,
            isPinchLatched = pinchLatched,
            debounceProgress = debounceProgress,
            cooldownRemainingMs = (config.cooldownMs - (timestampMs - lastCommitTimeMs)).coerceAtLeast(0L),
            swipe = swipeTelemetry.copy(lastDetectedSwipe = lastDetectedSwipe),
            inferenceLatencyMs = inferenceLatencyMs,
            fps = lastFps,
            rawTipSpeed = rawSpeed,
            filteredTipSpeed = smoothSpeed
        )
    }

    /**
     * Allows the Lab Simulation bench to directly inject a discrete swipe velocity test event
     * without waiting for manual drag velocity.
     */
    fun triggerManualSwipe(gesture: GestureType, timestampMs: Long) {
        if (!gesture.isDirectionalSwipe) return
        lastSwipeTimeMs = timestampMs
        lastCommitTimeMs = timestampMs
        lastDetectedSwipe = gesture
    }

    private fun classifyStaticPose(
        m: HandGeometryMetrics,
        isPinched: Boolean
    ): Pair<GestureType, Float> {
        val thumb = m.fingers[0]
        val index = m.fingers[1]
        val middle = m.fingers[2]
        val ring = m.fingers[3]
        val pinky = m.fingers[4]

        val nonThumbExtended = listOf(index, middle, ring, pinky).count { it.isExtended }
        val nonThumbCurled = listOf(index, middle, ring, pinky).count { !it.isExtended }
        val isCompactFist = index.isCurled && middle.isCurled && ring.isCurled && pinky.isCurled

        // OK Sign: thumb & index pinched while middle, ring, pinky clearly extended
        if (isPinched && middle.isExtended && ring.isExtended && pinky.isExtended) {
            val margin = ((config.pinchReleaseThreshold - m.pinchRatio) / config.pinchReleaseThreshold).coerceIn(0.2f, 1f)
            return GestureType.OK_SIGN to (0.78f + 0.20f * margin)
        }

        // Thumb Up / Thumb Down: check before pinch so thumb resting near a curled index never steals it
        if (thumb.isExtended && nonThumbCurled == 4 && abs(m.thumbVerticalDir) > 0.50f) {
            val dirStrength = abs(m.thumbVerticalDir).coerceIn(0.50f, 1f)
            val gesture = if (m.thumbVerticalDir < 0f) GestureType.THUMB_UP else GestureType.THUMB_DOWN
            return gesture to (0.76f + 0.21f * dirStrength).coerceIn(0.76f, 0.98f)
        }

        // Standard Pinch: thumb & index tips pinched together while index is not tightly clenched in a fist
        if (isPinched && !isCompactFist) {
            val margin = ((config.pinchReleaseThreshold - m.pinchRatio) / config.pinchReleaseThreshold).coerceIn(0.25f, 1f)
            return GestureType.PINCH to (0.80f + 0.19f * margin)
        }

        // Open Palm: all 4 fingers extended + thumb open or half-open
        if (nonThumbExtended == 4 && !thumb.isCurled) {
            val avgStraight = (index.mcpPipAngleDeg + middle.mcpPipAngleDeg + ring.mcpPipAngleDeg + pinky.mcpPipAngleDeg) / 720f
            return GestureType.OPEN_PALM to (0.75f + 0.23f * avgStraight).coerceIn(0.75f, 0.99f)
        }

        // Fist: all fingers curled
        if (nonThumbCurled == 4 && !thumb.isExtended) {
            val curlAvg = (index.curlNormalized + middle.curlNormalized + ring.curlNormalized + pinky.curlNormalized) / 4f
            return GestureType.FIST to (0.78f + 0.20f * curlAvg).coerceIn(0.78f, 0.99f)
        }

        // Rock On: Index + Pinky extended, Middle + Ring curled
        if (index.isExtended && pinky.isExtended && !middle.isExtended && !ring.isExtended) {
            return GestureType.ROCK_ON to 0.92f
        }

        // Three Fingers: Index + Middle + Ring extended, Pinky curled
        if (index.isExtended && middle.isExtended && ring.isExtended && !pinky.isExtended) {
            return GestureType.THREE_FINGERS to 0.91f
        }

        // Peace / Two: Index + Middle extended, Ring + Pinky curled
        if (index.isExtended && middle.isExtended && !ring.isExtended && !pinky.isExtended) {
            return GestureType.PEACE to 0.93f
        }

        // Point: Index extended, Middle + Ring + Pinky curled
        if (index.isExtended && !middle.isExtended && !ring.isExtended && !pinky.isExtended) {
            return GestureType.POINT to 0.94f
        }

        return GestureType.NONE to 0.35f
    }

    private fun detectSwipe(palmCenter: Vec3, palmWidth: Float, timestampMs: Long): SwipeTelemetry {
        motionHistory.addLast(MotionSample(palmCenter.x, palmCenter.y, timestampMs))
        // Keep last 300ms window
        while (motionHistory.isNotEmpty() && (timestampMs - motionHistory.first().tMs) > 300L) {
            motionHistory.removeFirst()
        }

        val trail = motionHistory.map { Vec3(it.x, it.y, 0f) }
        if (motionHistory.size < 5) {
            return SwipeTelemetry(trailPoints = trail)
        }

        val oldest = motionHistory.first()
        val newest = motionHistory.last()
        val spanMs = newest.tMs - oldest.tMs
        if (spanMs < 110L) {
            return SwipeTelemetry(trailPoints = trail)
        }
        val dtSec = spanMs / 1000f

        val dx = newest.x - oldest.x
        val dy = newest.y - oldest.y
        val netDisp = hypot(dx, dy)

        var pathLen = 0f
        var prev: MotionSample? = null
        for (sample in motionHistory) {
            if (prev != null) {
                pathLen += hypot(sample.x - prev.x, sample.y - prev.y)
            }
            prev = sample
        }

        val linearity = if (pathLen > 0.01f) (netDisp / pathLen).coerceIn(0f, 1f) else 0f
        val safePalmWidth = palmWidth.coerceAtLeast(0.05f)
        val vxPalm = (dx / safePalmWidth) / dtSec
        val vyPalm = (dy / safePalmWidth) / dtSec
        val speedPalm = hypot(vxPalm, vyPalm)

        var swipe = GestureType.NONE
        if (speedPalm >= config.swipeVelocityThreshold && linearity >= 0.78f && netDisp >= safePalmWidth * 0.50f) {
            swipe = if (abs(vxPalm) >= abs(vyPalm) * 1.25f) {
                if (vxPalm > 0f) GestureType.SWIPE_RIGHT else GestureType.SWIPE_LEFT
            } else if (abs(vyPalm) >= abs(vxPalm) * 1.25f) {
                if (vyPalm < 0f) GestureType.SWIPE_UP else GestureType.SWIPE_DOWN
            } else {
                GestureType.NONE
            }
        }

        return SwipeTelemetry(
            vxPalmPerSec = vxPalm,
            vyPalmPerSec = vyPalm,
            speedPalmPerSec = speedPalm,
            linearity = linearity,
            lastDetectedSwipe = swipe,
            trailPoints = trail
        )
    }

    private fun updateFps(timestampMs: Long) {
        if (lastTimestampMs > 0L) {
            val delta = (timestampMs - lastTimestampMs).coerceAtLeast(1L)
            val instFps = (1000f / delta).coerceIn(1f, 120f)
            lastFps = if (lastFps == 0f) instFps else lastFps * 0.85f + instFps * 0.15f
        }
        lastTimestampMs = timestampMs
    }

    companion object {
        private const val NO_HAND_RESET_FRAMES = 3
    }
}
