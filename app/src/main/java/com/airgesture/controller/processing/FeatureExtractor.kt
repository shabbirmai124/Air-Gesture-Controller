package com.airgesture.controller.processing

import com.airgesture.controller.core.FeatureVector
import com.airgesture.controller.core.GestureConfig
import com.airgesture.controller.core.HandObservation
import com.airgesture.controller.core.LandmarkPoint
import com.airgesture.controller.core.NormalizedHand
import kotlin.math.abs

/**
 * Extracts normalized, smoothed biomechanical features from a single hand observation.
 */
class FeatureExtractor(
    private val filterBank: OneEuroFilterBank = OneEuroFilterBank()
) {
    private var previousTimestampMs: Long = Long.MIN_VALUE
    private var previousPalmX: Float? = null
    private var previousPalmY: Float? = null
    private var previousTwoFingerY: Float? = null
    private var missedFrames: Int = 0

    fun extract(
        observation: HandObservation,
        config: GestureConfig
    ): FeatureVector? {
        val normalized = LandmarkNormalizer.normalize(observation) ?: return null
        filterBank.onFrameObserved()
        filterBank.updateParameters(
            defaultMinCutoff = config.defaultMinCutoff,
            pointerMinCutoff = config.pointerMinCutoff,
            beta = config.oneEuroBeta
        )

        val timestampMs = observation.frameMeta.timestampMs
        if (missedFrames > 4 || (previousTimestampMs != Long.MIN_VALUE && timestampMs - previousTimestampMs > 250L)) {
            resetVelocityHistory()
        }
        missedFrames = 0

        val corrected = normalized.correctedLandmarks
        val raw = normalized.rawLandmarks
        val span = normalized.palmSpan

        val thumbTip = corrected[4]
        val indexTip = corrected[8]
        val middleTip = corrected[12]

        val rawPinchRatio = LandmarkNormalizer.distance(thumbTip, indexTip) / span
        val smoothedPinchRatio = filterBank.pinchRatioFilter.filter(rawPinchRatio, timestampMs)

        val pinchMidRawX = (raw[4].x + raw[8].x) * 0.5f
        val pinchMidRawY = (raw[4].y + raw[8].y) * 0.5f
        val smoothedPinchMidY = filterBank.pinchMidYFilter.filter(pinchMidRawY, timestampMs)

        val palmRawX = raw[9].x
        val palmRawY = raw[9].y
        val smoothedPalmX = filterBank.palmXFilter.filter(palmRawX, timestampMs)
        val smoothedPalmY = filterBank.palmYFilter.filter(palmRawY, timestampMs)

        val pointerX = filterBank.pointerXFilter.filter(raw[8].x, timestampMs).coerceIn(0f, 1f)
        val pointerY = filterBank.pointerYFilter.filter(raw[8].y, timestampMs).coerceIn(0f, 1f)

        val twoFingerCorrectedY = (indexTip.y + middleTip.y) * 0.5f
        val dtSec = if (previousTimestampMs != Long.MIN_VALUE && timestampMs > previousTimestampMs) {
            (timestampMs - previousTimestampMs) / 1000f
        } else {
            0f
        }

        val palmVx = if (dtSec > 0f && previousPalmX != null) {
            ((smoothedPalmX - previousPalmX!!) * normalized.aspectRatio / span) / dtSec
        } else {
            0f
        }
        val palmVy = if (dtSec > 0f && previousPalmY != null) {
            ((smoothedPalmY - previousPalmY!!) / span) / dtSec
        } else {
            0f
        }
        val twoFingerVy = if (dtSec > 0f && previousTwoFingerY != null) {
            ((twoFingerCorrectedY - previousTwoFingerY!!) / span) / dtSec
        } else {
            0f
        }

        previousTimestampMs = timestampMs
        previousPalmX = smoothedPalmX
        previousPalmY = smoothedPalmY
        previousTwoFingerY = twoFingerCorrectedY

        val inZone = config.activeZone.contains(smoothedPalmX, smoothedPalmY)
        val rawSteer = config.activeZone.normalizeX(smoothedPalmX)
        val deadZoneAdjustedSteer = applyCenterDeadZone(rawSteer, config.gameSteerDeadZone)

        return FeatureVector(
            timestampMs = timestampMs,
            pinchRatio = smoothedPinchRatio.coerceIn(0f, 2f),
            pinchMidpointY = smoothedPinchMidY.coerceIn(0f, 1f),
            pinchMidpointX = pinchMidRawX.coerceIn(0f, 1f),
            palmCenterX = smoothedPalmX.coerceIn(0f, 1f),
            palmCenterY = smoothedPalmY.coerceIn(0f, 1f),
            wristX = raw[0].x.coerceIn(0f, 1f),
            wristY = raw[0].y.coerceIn(0f, 1f),
            palmSpan = span,
            palmVelocityX = palmVx,
            palmVelocityY = palmVy,
            twoFingerVelocityY = twoFingerVy,
            indexTipX = pointerX,
            indexTipY = pointerY,
            thumbExtended = isThumbExtended(corrected, span),
            indexExtended = isFingerExtended(corrected, tipIdx = 8, pipIdx = 6, mcpIdx = 5),
            middleExtended = isFingerExtended(corrected, tipIdx = 12, pipIdx = 10, mcpIdx = 9),
            ringExtended = isFingerExtended(corrected, tipIdx = 16, pipIdx = 14, mcpIdx = 13),
            pinkyExtended = isFingerExtended(corrected, tipIdx = 20, pipIdx = 18, mcpIdx = 17),
            inActiveZone = inZone,
            steerAxis = deadZoneAdjustedSteer,
            handedness = observation.handedness
        )
    }

    fun onTrackingMissed() {
        missedFrames += 1
        filterBank.onFrameMissed()
        if (missedFrames > 4) {
            resetVelocityHistory()
        }
    }

    fun reset() {
        filterBank.resetAll()
        resetVelocityHistory()
        missedFrames = 0
    }

    private fun resetVelocityHistory() {
        previousTimestampMs = Long.MIN_VALUE
        previousPalmX = null
        previousPalmY = null
        previousTwoFingerY = null
    }

    private fun isFingerExtended(
        corrected: List<LandmarkPoint>,
        tipIdx: Int,
        pipIdx: Int,
        mcpIdx: Int
    ): Boolean {
        val wrist = corrected[0]
        val tipDist = LandmarkNormalizer.distance(corrected[tipIdx], wrist)
        val pipDist = LandmarkNormalizer.distance(corrected[pipIdx], wrist)
        val mcpDist = LandmarkNormalizer.distance(corrected[mcpIdx], wrist)
        return tipDist > pipDist * 1.10f && tipDist > mcpDist * 1.25f
    }

    private fun isThumbExtended(corrected: List<LandmarkPoint>, span: Float): Boolean {
        val indexMcp = corrected[5]
        val pinkyMcp = corrected[17]
        val thumbTip = corrected[4]
        val thumbIp = corrected[3]
        val tipSpread = LandmarkNormalizer.distance(thumbTip, indexMcp) / span
        val ipSpread = LandmarkNormalizer.distance(thumbIp, indexMcp) / span
        val acrossPalm = LandmarkNormalizer.distance(thumbTip, pinkyMcp) / span
        return (tipSpread > 0.52f && tipSpread >= ipSpread * 0.96f) || acrossPalm > 1.25f
    }

    private fun applyCenterDeadZone(rawAxis: Float, deadZone: Float): Float {
        val safeDeadZone = deadZone.coerceIn(0f, 0.25f)
        val offset = rawAxis - 0.5f
        if (abs(offset) <= safeDeadZone) return 0.5f
        val sign = if (offset > 0f) 1f else -1f
        val scaled = (abs(offset) - safeDeadZone) / (0.5f - safeDeadZone)
        return (0.5f + sign * scaled * 0.5f).coerceIn(0f, 1f)
    }

    fun getFilterResetCount(): Int = filterBank.resetCount

    @Suppress("unused")
    fun inspectNormalized(observation: HandObservation): NormalizedHand? {
        return LandmarkNormalizer.normalize(observation)
    }
}
