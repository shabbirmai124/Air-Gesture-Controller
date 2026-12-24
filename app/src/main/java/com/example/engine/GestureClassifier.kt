package com.example.engine

import kotlin.math.abs
import kotlin.math.hypot

/**
 * Full temporal gesture classification state machine:
 * - One-Euro adaptive landmark smoothing (63 channels)
 * - Aspect-ratio-corrected & palm-normalized geometric feature extraction
 * - Dual-threshold pinch hysteresis (prevents boundary chatter)
 * - Spatial Active Zone gate (ergonomic desk/armrest framing)
 * - Opposite-direction post-swipe retraction lockout (800ms)
 * - Explicit 4-state progression: IDLE -> ARMED -> ACTIVE -> COOLDOWN
 * - 3-frame tracking dropout reset (flushes filters & velocity buffers)
 */
class GestureClassifier(
    private var config: GestureConfig = GestureConfig()
) {
    private val smoother = HandLandmarkSmoother(
        minCutoff = config.oneEuroMinCutoff,
        beta = config.oneEuroBeta
    )

    private data class MotionSample(val x: Float, val y: Float, val tMs: Long)
    private data class ExpansionSample(val aperture: Float, val palmScale: Float, val pinchRatio: Float, val tMs: Long)

    private val motionHistory = ArrayDeque<MotionSample>(18)
    private val expansionHistory = ArrayDeque<ExpansionSample>(20)
    private val voteWindow = ArrayDeque<GestureType>(12)

    private var pinchLatched = false
    private var stableGesture: GestureType = GestureType.NONE
    private var lastCommitTimeMs: Long = Long.MIN_VALUE / 4
    private var lastSwipeTimeMs: Long = Long.MIN_VALUE / 4
    private var lastExpandTimeMs: Long = Long.MIN_VALUE / 4
    private var lastDetectedSwipe: GestureType = GestureType.NONE
    private var retractionBlockedDirection: GestureType? = null
    private var retractionLockUntilMs: Long = Long.MIN_VALUE / 4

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
        expansionHistory.clear()
        voteWindow.clear()
        pinchLatched = false
        stableGesture = GestureType.NONE
        lastRawIndexTip = null
        lastSmoothIndexTip = null
        lastTimestampMs = 0L
        lastExpandTimeMs = Long.MIN_VALUE / 4
        lastDetectedSwipe = GestureType.NONE
        retractionBlockedDirection = null
        retractionLockUntilMs = Long.MIN_VALUE / 4
        noHandStreak = 0
    }

    fun processNoHand(
        timestampMs: Long,
        inferenceLatencyMs: Float,
        source: TrackingSource
    ): GestureFrameOutput {
        updateFps(timestampMs)
        noHandStreak += 1
        var didReset = false
        // Grace period for 1-2 dropped frames during fast motion; flush completely after >= 3 drops
        if (noHandStreak >= NO_HAND_RESET_FRAMES) {
            smoother.reset()
            motionHistory.clear()
            expansionHistory.clear()
            voteWindow.clear()
            pinchLatched = false
            stableGesture = GestureType.NONE
            lastRawIndexTip = null
            lastSmoothIndexTip = null
            retractionBlockedDirection = null
            retractionLockUntilMs = Long.MIN_VALUE / 4
            didReset = true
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
            filteredTipSpeed = 0f,
            engineState = if (!didReset && cooldownRem > 0L) EngineState.COOLDOWN else EngineState.IDLE,
            isInActiveZone = false,
            retractionLockRemainingMs = (retractionLockUntilMs - timestampMs).coerceAtLeast(0L),
            dropoutReset = didReset
        )
    }

    fun processFrame(
        rawLandmarks: List<Vec3>,
        handedness: String,
        timestampMs: Long,
        inferenceLatencyMs: Float,
        source: TrackingSource,
        aspectRatio: Float = 1.0f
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
        val metrics = HandGeometry.extract(smoothed, aspectRatio)
            ?: return processNoHand(timestampMs, inferenceLatencyMs, source)

        // Raw vs smoothed index tip speed for live filter oscilloscope
        val rawSpeed = lastRawIndexTip?.let { prev ->
            HandGeometry.distance2D(rawLandmarks[8], prev, aspectRatio) / dtSec
        } ?: 0f
        val smoothSpeed = lastSmoothIndexTip?.let { prev ->
            HandGeometry.distance2D(smoothed[8], prev, aspectRatio) / dtSec
        } ?: 0f
        lastRawIndexTip = rawLandmarks[8]
        lastSmoothIndexTip = smoothed[8]

        // Spatial Active Zone check (lower-center ergonomic desk/armrest box)
        val pc = metrics.palmCenter
        val inActiveZone = !config.activeZoneEnabled || (
            pc.x in config.activeZoneLeft..config.activeZoneRight &&
                pc.y in config.activeZoneTop..config.activeZoneBottom
            )

        // 1. Update dual-threshold hysteresis pinch state
        pinchLatched = if (!inActiveZone) {
            false
        } else if (pinchLatched) {
            metrics.pinchRatio < config.pinchReleaseThreshold
        } else {
            metrics.pinchRatio < config.pinchEngageThreshold
        }

        // 2. Track palm center trajectory for directional swipes (suppressed while pinch-dragging or out-of-zone)
        val swipeTelemetry = if (inActiveZone && !pinchLatched) {
            detectSwipe(metrics.palmCenter, metrics.palmWidth, timestampMs, aspectRatio)
        } else {
            motionHistory.clear()
            SwipeTelemetry(lastDetectedSwipe = lastDetectedSwipe)
        }

        // Clear retraction lockout once expired
        val retractionRem = (retractionLockUntilMs - timestampMs).coerceAtLeast(0L)
        if (retractionRem == 0L) {
            retractionBlockedDirection = null
        }

        // 3. Static geometric classification
        val (staticGesture, staticConfidence) = classifyStaticPose(metrics, pinchLatched)

        // 4. Swipe priority check with opposite-direction retraction lockout
        val candidateSwipe = swipeTelemetry.lastDetectedSwipe
        val isRetractionBlocked = candidateSwipe != GestureType.NONE &&
            candidateSwipe == retractionBlockedDirection &&
            retractionRem > 0L

        val isSwipeEvent = inActiveZone &&
            candidateSwipe != GestureType.NONE &&
            !isRetractionBlocked &&
            (timestampMs - lastSwipeTimeMs) >= SWIPE_COOLDOWN_MS &&
            swipeTelemetry.speedPalmPerSec >= config.swipeVelocityThreshold &&
            swipeTelemetry.linearity >= 0.78f

        var committedEvent: GestureType? = null
        val cooldownRem: Long

        if (isSwipeEvent) {
            lastSwipeTimeMs = timestampMs
            lastCommitTimeMs = timestampMs
            lastDetectedSwipe = candidateSwipe
            committedEvent = candidateSwipe
            // Suppress opposite-direction return wave for 850ms
            retractionBlockedDirection = oppositeSwipe(candidateSwipe)
            retractionLockUntilMs = timestampMs + RETRACTION_LOCKOUT_MS
            motionHistory.clear()
            voteWindow.clear()
            cooldownRem = config.cooldownMs
            return GestureFrameOutput(
                timestampMs = timestampMs,
                source = source,
                handedness = handedness,
                rawLandmarks = rawLandmarks,
                smoothedLandmarks = smoothed,
                metrics = metrics,
                rawGesture = candidateSwipe,
                stableGesture = candidateSwipe,
                committedEvent = committedEvent,
                confidence = (0.78f + (swipeTelemetry.linearity - 0.78f) * 0.85f).coerceIn(0.76f, 0.99f),
                isPinchLatched = pinchLatched,
                debounceProgress = 1f,
                cooldownRemainingMs = cooldownRem,
                swipe = swipeTelemetry,
                inferenceLatencyMs = inferenceLatencyMs,
                fps = lastFps,
                rawTipSpeed = rawSpeed,
                filteredTipSpeed = smoothSpeed,
                engineState = EngineState.ACTIVE,
                isInActiveZone = true,
                retractionLockRemainingMs = RETRACTION_LOCKOUT_MS,
                dropoutReset = false
            )
        }

        // 4.5 Dynamic hand EXPAND / EXTEND and CONTRACT / SHRINK detection (monotonic aperture, scale & thumb-index span)
        val cooldownElapsed = (timestampMs - lastCommitTimeMs) >= config.cooldownMs
        val dynamicScaleCmd = if (inActiveZone && !pinchLatched && cooldownElapsed) {
            detectExpansionCommand(smoothed, metrics, timestampMs, aspectRatio)
        } else {
            if (!inActiveZone || pinchLatched) expansionHistory.clear()
            null
        }
        if (dynamicScaleCmd != null) {
            lastExpandTimeMs = timestampMs
            lastCommitTimeMs = timestampMs
            expansionHistory.clear()
            voteWindow.clear()
            return GestureFrameOutput(
                timestampMs = timestampMs,
                source = source,
                handedness = handedness,
                rawLandmarks = rawLandmarks,
                smoothedLandmarks = smoothed,
                metrics = metrics,
                rawGesture = dynamicScaleCmd,
                stableGesture = dynamicScaleCmd,
                committedEvent = dynamicScaleCmd,
                confidence = 0.90f,
                isPinchLatched = false,
                debounceProgress = 1f,
                cooldownRemainingMs = config.cooldownMs,
                swipe = swipeTelemetry.copy(lastDetectedSwipe = lastDetectedSwipe),
                inferenceLatencyMs = inferenceLatencyMs,
                fps = lastFps,
                rawTipSpeed = rawSpeed,
                filteredTipSpeed = smoothSpeed,
                engineState = EngineState.ACTIVE,
                isInActiveZone = true,
                retractionLockRemainingMs = retractionRem,
                dropoutReset = false
            )
        }

        // Gate static debounce & commits when outside the ergonomic Active Zone
        if (!inActiveZone) {
            voteWindow.clear()
            expansionHistory.clear()
            stableGesture = GestureType.NONE
            return GestureFrameOutput(
                timestampMs = timestampMs,
                source = source,
                handedness = handedness,
                rawLandmarks = rawLandmarks,
                smoothedLandmarks = smoothed,
                metrics = metrics,
                rawGesture = staticGesture,
                stableGesture = GestureType.NONE,
                committedEvent = null,
                confidence = staticConfidence * 0.5f,
                isPinchLatched = false,
                debounceProgress = 0f,
                cooldownRemainingMs = (config.cooldownMs - (timestampMs - lastCommitTimeMs)).coerceAtLeast(0L),
                swipe = swipeTelemetry,
                inferenceLatencyMs = inferenceLatencyMs,
                fps = lastFps,
                rawTipSpeed = rawSpeed,
                filteredTipSpeed = smoothSpeed,
                engineState = EngineState.IDLE,
                isInActiveZone = false,
                retractionLockRemainingMs = retractionRem,
                dropoutReset = false
            )
        }

        // Suppress static pose commits while fingers are rapidly morphing (conversational talking / lag artifact)
        val safePalmScale = metrics.palmScale.coerceAtLeast(0.05f)
        val fingertipLag = (
            HandGeometry.distance2D(rawLandmarks[8], smoothed[8], aspectRatio) +
                HandGeometry.distance2D(rawLandmarks[12], smoothed[12], aspectRatio) +
                HandGeometry.distance2D(rawLandmarks[16], smoothed[16], aspectRatio) +
                HandGeometry.distance2D(rawLandmarks[20], smoothed[20], aspectRatio)
            ) / (4f * safePalmScale)
        val poseSettled = fingertipLag <= STATIC_SETTLE_MAX_LAG

        // 5. Multi-frame majority-vote debounce window
        val windowSize = config.debounceFrames.coerceIn(2, 10)
        if (poseSettled) {
            voteWindow.addLast(staticGesture)
            while (voteWindow.size > windowSize) {
                voteWindow.removeFirst()
            }
        } else {
            voteWindow.clear()
        }

        val matchingVotes = if (poseSettled) voteWindow.count { it == staticGesture } else 0
        val debounceProgress = (matchingVotes.toFloat() / windowSize.toFloat()).coerceIn(0f, 1f)
        val thresholdVotes = kotlin.math.ceil(windowSize * 0.75f).toInt().coerceAtLeast(2)

        cooldownRem = (config.cooldownMs - (timestampMs - lastCommitTimeMs)).coerceAtLeast(0L)

        if (poseSettled && matchingVotes >= thresholdVotes && staticGesture != stableGesture) {
            stableGesture = staticGesture
            if (staticGesture != GestureType.NONE && cooldownRem == 0L) {
                committedEvent = staticGesture
                lastCommitTimeMs = timestampMs
            }
        }

        val postCommitCooldown = (config.cooldownMs - (timestampMs - lastCommitTimeMs)).coerceAtLeast(0L)
        val stateNow = when {
            committedEvent != null || pinchLatched -> EngineState.ACTIVE
            postCommitCooldown > 0L -> EngineState.COOLDOWN
            staticGesture != GestureType.NONE && debounceProgress in 0.25f..0.99f && staticGesture != stableGesture -> EngineState.ARMED
            stableGesture != GestureType.NONE -> EngineState.ACTIVE
            else -> EngineState.IDLE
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
            cooldownRemainingMs = postCommitCooldown,
            swipe = swipeTelemetry.copy(lastDetectedSwipe = lastDetectedSwipe),
            inferenceLatencyMs = inferenceLatencyMs,
            fps = lastFps,
            rawTipSpeed = rawSpeed,
            filteredTipSpeed = smoothSpeed,
            engineState = stateNow,
            isInActiveZone = true,
            retractionLockRemainingMs = retractionRem,
            dropoutReset = false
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
        retractionBlockedDirection = oppositeSwipe(gesture)
        retractionLockUntilMs = timestampMs + RETRACTION_LOCKOUT_MS
        motionHistory.clear()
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
        val nonThumbStrictCurled = listOf(index, middle, ring, pinky).count { it.isCurled }
        // Loose fist tolerance: thumb tucked near a curled index with 3+ strictly curled fingers and 0 extended
        val isCompactFist = nonThumbExtended == 0 && index.isCurled && nonThumbStrictCurled >= 3

        // OK Sign: thumb & index pinched while middle & ring clearly extended and pinky not strictly curled
        if (isPinched && middle.isExtended && ring.isExtended && !pinky.isCurled) {
            val margin = ((config.pinchReleaseThreshold - m.pinchRatio) / config.pinchReleaseThreshold).coerceIn(0.2f, 1f)
            val extBonus = if (pinky.isExtended) 0.04f else 0f
            return GestureType.OK_SIGN to (0.78f + 0.17f * margin + extBonus).coerceIn(0.76f, 0.99f)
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
            return GestureType.PINCH to (0.80f + 0.19f * margin).coerceIn(0.78f, 0.99f)
        }

        // Vulcan Split: 4 fingers extended with a pronounced central V-gap between middle & ring fingertips
        if (nonThumbExtended == 4 &&
            m.middleRingSpread >= 0.58f &&
            m.middleRingSpread >= m.indexMiddleSpread * 1.38f &&
            m.middleRingSpread >= m.ringPinkySpread * 1.38f
        ) {
            val gapScore = ((m.middleRingSpread - 0.50f) / 0.45f).coerceIn(0.2f, 1f)
            return GestureType.VULCAN to (0.80f + 0.18f * gapScore).coerceIn(0.80f, 0.99f)
        }

        // Open Palm: all 4 fingers extended + thumb open or half-open
        if (nonThumbExtended == 4 && !thumb.isCurled) {
            val avgStraight = (index.mcpPipAngleDeg + middle.mcpPipAngleDeg + ring.mcpPipAngleDeg + pinky.mcpPipAngleDeg) / 720f
            return GestureType.OPEN_PALM to (0.75f + 0.23f * avgStraight).coerceIn(0.75f, 0.99f)
        }

        // Four Fingers: Index + Middle + Ring + Pinky extended, thumb tucked across palm
        if (nonThumbExtended == 4 && thumb.isCurled) {
            val avgStraight = (index.mcpPipAngleDeg + middle.mcpPipAngleDeg + ring.mcpPipAngleDeg + pinky.mcpPipAngleDeg) / 720f
            val thumbCurlBonus = thumb.curlNormalized * 0.10f
            return GestureType.FOUR_FINGERS to (0.77f + 0.12f * avgStraight + thumbCurlBonus).coerceIn(0.77f, 0.98f)
        }

        // Fist: all fingers curled (or non-extended with thumb tucked)
        if (nonThumbCurled == 4 && !thumb.isExtended) {
            val curlAvg = (index.curlNormalized + middle.curlNormalized + ring.curlNormalized + pinky.curlNormalized) / 4f
            return GestureType.FIST to (0.78f + 0.20f * curlAvg).coerceIn(0.78f, 0.99f)
        }

        // I Love You (Spider-Man): Thumb + Index + Pinky extended, Middle + Ring curled
        if (index.isExtended && pinky.isExtended && thumb.isExtended && !middle.isExtended && !ring.isExtended) {
            val straightAvg = (thumb.mcpPipAngleDeg + index.mcpPipAngleDeg + pinky.mcpPipAngleDeg) / 540f
            val curlAvg = (middle.curlNormalized + ring.curlNormalized) * 0.5f
            return GestureType.SPIDERMAN to (0.79f + 0.10f * straightAvg + 0.10f * curlAvg).coerceIn(0.79f, 0.99f)
        }

        // Rock On: Index + Pinky extended, Middle + Ring curled, thumb not extended
        if (index.isExtended && pinky.isExtended && !thumb.isExtended && !middle.isExtended && !ring.isExtended) {
            val straightAvg = (index.mcpPipAngleDeg + pinky.mcpPipAngleDeg) / 360f
            val curlAvg = (middle.curlNormalized + ring.curlNormalized) * 0.5f
            return GestureType.ROCK_ON to (0.78f + 0.10f * straightAvg + 0.10f * curlAvg).coerceIn(0.78f, 0.98f)
        }

        // Call Me / Shaka: Thumb + Pinky extended, Index + Middle + Ring curled
        if (pinky.isExtended && thumb.isExtended && !index.isExtended && !middle.isExtended && !ring.isExtended) {
            val straightAvg = (thumb.mcpPipAngleDeg + pinky.mcpPipAngleDeg) / 360f
            val curlAvg = (index.curlNormalized + middle.curlNormalized + ring.curlNormalized) / 3f
            return GestureType.CALL_ME to (0.79f + 0.10f * straightAvg + 0.10f * curlAvg).coerceIn(0.79f, 0.99f)
        }

        // Pinky Up: Pinky extended only, Index + Middle + Ring curled, thumb not extended
        if (pinky.isExtended && !thumb.isExtended && !index.isExtended && !middle.isExtended && !ring.isExtended) {
            val straight = (pinky.mcpPipAngleDeg / 180f).coerceIn(0.5f, 1f)
            val curlAvg = (index.curlNormalized + middle.curlNormalized + ring.curlNormalized) / 3f
            return GestureType.PINKY_UP to (0.78f + 0.10f * straight + 0.10f * curlAvg).coerceIn(0.78f, 0.98f)
        }

        // L-Sign / Finger Gun: Thumb + Index extended, Middle + Ring + Pinky curled
        if (index.isExtended && thumb.isExtended && !middle.isExtended && !ring.isExtended && !pinky.isExtended) {
            val straightAvg = (thumb.mcpPipAngleDeg + index.mcpPipAngleDeg) / 360f
            val curlAvg = (middle.curlNormalized + ring.curlNormalized + pinky.curlNormalized) / 3f
            return GestureType.FINGER_GUN to (0.79f + 0.10f * straightAvg + 0.10f * curlAvg).coerceIn(0.79f, 0.99f)
        }

        // Three Fingers: Index + Middle + Ring extended, Pinky curled
        if (index.isExtended && middle.isExtended && ring.isExtended && !pinky.isExtended) {
            val straightAvg = (index.mcpPipAngleDeg + middle.mcpPipAngleDeg + ring.mcpPipAngleDeg) / 540f
            val curlBonus = pinky.curlNormalized * 0.10f
            return GestureType.THREE_FINGERS to (0.78f + 0.10f * straightAvg + curlBonus).coerceIn(0.78f, 0.98f)
        }

        // Peace / Two: Index + Middle extended, Ring + Pinky curled
        if (index.isExtended && middle.isExtended && !ring.isExtended && !pinky.isExtended) {
            val straightAvg = (index.mcpPipAngleDeg + middle.mcpPipAngleDeg) / 360f
            val curlAvg = (ring.curlNormalized + pinky.curlNormalized) * 0.5f
            return GestureType.PEACE to (0.79f + 0.10f * straightAvg + 0.10f * curlAvg).coerceIn(0.79f, 0.99f)
        }

        // Point: Index extended only, Middle + Ring + Pinky curled, thumb not extended
        if (index.isExtended && !thumb.isExtended && !middle.isExtended && !ring.isExtended && !pinky.isExtended) {
            val straight = (index.mcpPipAngleDeg / 180f).coerceIn(0.5f, 1f)
            val curlAvg = (middle.curlNormalized + ring.curlNormalized + pinky.curlNormalized) / 3f
            return GestureType.POINT to (0.79f + 0.10f * straight + 0.10f * curlAvg).coerceIn(0.79f, 0.99f)
        }

        return GestureType.NONE to 0.35f
    }

    private fun detectSwipe(
        palmCenter: Vec3,
        palmWidth: Float,
        timestampMs: Long,
        aspectRatio: Float
    ): SwipeTelemetry {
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

        val dx = (newest.x - oldest.x) * aspectRatio
        val dy = newest.y - oldest.y
        val netDisp = hypot(dx, dy)

        var pathLen = 0f
        var prev: MotionSample? = null
        for (sample in motionHistory) {
            if (prev != null) {
                pathLen += hypot((sample.x - prev.x) * aspectRatio, sample.y - prev.y)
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

    private fun detectExpansionCommand(
        landmarks: List<Vec3>,
        metrics: HandGeometryMetrics,
        timestampMs: Long,
        aspectRatio: Float
    ): GestureType? {
        val safePalm = metrics.palmScale.coerceAtLeast(0.05f)
        val center = metrics.palmCenter
        val avgTipRadius = (
            HandGeometry.distance2D(landmarks[4], center, aspectRatio) +
                HandGeometry.distance2D(landmarks[8], center, aspectRatio) +
                HandGeometry.distance2D(landmarks[12], center, aspectRatio) +
                HandGeometry.distance2D(landmarks[16], center, aspectRatio) +
                HandGeometry.distance2D(landmarks[20], center, aspectRatio)
            ) / (5f * safePalm)

        expansionHistory.addLast(ExpansionSample(avgTipRadius, safePalm, metrics.pinchRatio, timestampMs))
        while (expansionHistory.isNotEmpty() && (timestampMs - expansionHistory.first().tMs) > EXPAND_WINDOW_MS) {
            expansionHistory.removeFirst()
        }

        if ((timestampMs - lastExpandTimeMs) < EXPAND_COOLDOWN_MS) return null
        if (expansionHistory.size < 4) return null

        val oldest = expansionHistory.first()
        val newest = expansionHistory.last()
        val spanMs = newest.tMs - oldest.tMs
        if (spanMs < 110L) return null

        val apertureDelta = newest.aperture - oldest.aperture
        val scaleRatio = newest.palmScale / oldest.palmScale.coerceAtLeast(0.05f)
        val pinchDelta = newest.pinchRatio - oldest.pinchRatio
        val compositeDelta = apertureDelta + (scaleRatio - 1f) * 1.15f

        // Monotonicity check rejects jitter and rapidly alternating conversational poses
        var aperturePath = 0f
        var scalePath = 0f
        var pinchPath = 0f
        var prev: ExpansionSample? = null
        for (sample in expansionHistory) {
            if (prev != null) {
                aperturePath += abs(sample.aperture - prev.aperture)
                scalePath += abs(sample.palmScale - prev.palmScale)
                pinchPath += abs(sample.pinchRatio - prev.pinchRatio)
            }
            prev = sample
        }
        val apertureLinearity = if (aperturePath > 0.04f) abs(apertureDelta) / aperturePath else 0f
        val scaleNet = abs(newest.palmScale - oldest.palmScale)
        val scaleLinearity = if (scalePath > 0.015f) scaleNet / scalePath else 0f
        val pinchLinearity = if (pinchPath > 0.06f) abs(pinchDelta) / pinchPath else 0f

        val expandingByAperture = apertureDelta >= EXPAND_APERTURE_DELTA && apertureLinearity >= EXPAND_MIN_LINEARITY
        val expandingByScale = scaleRatio >= EXPAND_SCALE_RATIO && scaleLinearity >= EXPAND_MIN_LINEARITY
        val expandingByPinch = pinchDelta >= EXPAND_PINCH_DELTA && pinchLinearity >= EXPAND_MIN_LINEARITY
        val expandingComposite = compositeDelta >= EXPAND_COMPOSITE_DELTA &&
            maxOf(apertureLinearity, scaleLinearity) >= EXPAND_MIN_LINEARITY

        val contractingByAperture = apertureDelta <= -EXPAND_APERTURE_DELTA && apertureLinearity >= EXPAND_MIN_LINEARITY
        val contractingByScale = scaleRatio <= CONTRACT_SCALE_RATIO && scaleLinearity >= EXPAND_MIN_LINEARITY
        val contractingByPinch = pinchDelta <= -EXPAND_PINCH_DELTA && pinchLinearity >= EXPAND_MIN_LINEARITY
        val contractingComposite = compositeDelta <= -EXPAND_COMPOSITE_DELTA &&
            maxOf(apertureLinearity, scaleLinearity) >= EXPAND_MIN_LINEARITY

        return when {
            expandingByAperture || expandingByScale || expandingByPinch || expandingComposite -> GestureType.HAND_EXPAND
            contractingByAperture || contractingByScale || contractingByPinch || contractingComposite -> GestureType.HAND_CONTRACT
            else -> null
        }
    }

    private fun updateFps(timestampMs: Long) {
        if (lastTimestampMs == 0L) {
            lastTimestampMs = timestampMs
            return
        }
        if (timestampMs <= lastTimestampMs) return
        val delta = timestampMs - lastTimestampMs
        val instFps = (1000f / delta).coerceIn(1f, 120f)
        lastFps = if (lastFps == 0f) instFps else lastFps * 0.85f + instFps * 0.15f
        lastTimestampMs = timestampMs
    }

    companion object {
        private const val NO_HAND_RESET_FRAMES = 3
        private const val SWIPE_COOLDOWN_MS = 380L
        private const val EXPAND_WINDOW_MS = 480L
        private const val EXPAND_COOLDOWN_MS = 650L
        private const val EXPAND_APERTURE_DELTA = 0.34f
        private const val EXPAND_SCALE_RATIO = 1.24f
        private const val CONTRACT_SCALE_RATIO = 0.80f
        private const val EXPAND_PINCH_DELTA = 0.38f
        private const val EXPAND_COMPOSITE_DELTA = 0.42f
        private const val EXPAND_MIN_LINEARITY = 0.72f
        const val RETRACTION_LOCKOUT_MS = 850L
        private const val STATIC_SETTLE_MAX_LAG = 0.38f

        fun oppositeSwipe(gesture: GestureType): GestureType? = when (gesture) {
            GestureType.SWIPE_RIGHT -> GestureType.SWIPE_LEFT
            GestureType.SWIPE_LEFT -> GestureType.SWIPE_RIGHT
            GestureType.SWIPE_UP -> GestureType.SWIPE_DOWN
            GestureType.SWIPE_DOWN -> GestureType.SWIPE_UP
            else -> null
        }
    }
}
