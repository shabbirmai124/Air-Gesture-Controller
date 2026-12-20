package com.airgesture.controller.gestures

import com.airgesture.controller.core.FeatureVector
import com.airgesture.controller.core.GestureConfig
import kotlin.math.abs

enum class WaveDirection {
    NONE,
    RIGHT,
    LEFT
}

private data class TrajectorySample(
    val timestampMs: Long,
    val palmX: Float,
    val palmY: Float,
    val palmSpan: Float
)

/**
 * Rolling 250-350 ms window detector for open-palm horizontal waves and two-finger upward flicks.
 * Enforces horizontal >= 2.0x vertical travel and opposite-direction retraction lockout.
 */
class DynamicWaveDetector {
    private val samples = ArrayDeque<TrajectorySample>()
    private var lastWaveTimestampMs: Long = Long.MIN_VALUE
    private var lockoutDirection: WaveDirection = WaveDirection.NONE
    private var lockoutUntilMs: Long = Long.MIN_VALUE
    private var lastBoostTimestampMs: Long = Long.MIN_VALUE

    fun detectWave(
        features: FeatureVector,
        config: GestureConfig,
        isLockedOut: Boolean
    ): WaveDirection {
        if (isLockedOut) {
            samples.clear()
            return WaveDirection.NONE
        }

        val now = features.timestampMs
        samples.addLast(
            TrajectorySample(
                timestampMs = now,
                palmX = (features.palmCenterX + features.wristX) * 0.5f,
                palmY = (features.palmCenterY + features.wristY) * 0.5f,
                palmSpan = features.palmSpan.coerceAtLeast(0.02f)
            )
        )

        val windowStart = now - config.waveWindowMs.coerceIn(250L, 350L)
        while (samples.isNotEmpty() && samples.first().timestampMs < windowStart) {
            samples.removeFirst()
        }

        if (samples.size < 3) return WaveDirection.NONE

        if (lastWaveTimestampMs != Long.MIN_VALUE && now - lastWaveTimestampMs < config.waveCooldownMs) {
            return WaveDirection.NONE
        }

        val oldest = samples.first()
        val newest = samples.last()
        val span = ((oldest.palmSpan + newest.palmSpan) * 0.5f).coerceAtLeast(0.02f)
        val dxPalm = (newest.palmX - oldest.palmX) / span
        val dyPalm = (newest.palmY - oldest.palmY) / span
        val absDx = abs(dxPalm)
        val absDy = abs(dyPalm).coerceAtLeast(0.001f)

        val isHorizontalDominant = absDx >= absDy * config.waveRatioHV
        val traveledEnough = absDx >= config.waveMinDistancePalm

        if (!isHorizontalDominant || !traveledEnough) {
            return WaveDirection.NONE
        }

        val candidate = if (dxPalm > 0f) WaveDirection.RIGHT else WaveDirection.LEFT

        // Retraction lockout blocks the opposite direction right after a valid wave
        if (now < lockoutUntilMs && candidate == lockoutDirection) {
            return WaveDirection.NONE
        }

        lastWaveTimestampMs = now
        lockoutDirection = if (candidate == WaveDirection.RIGHT) WaveDirection.LEFT else WaveDirection.RIGHT
        lockoutUntilMs = now + config.retractionLockoutMs
        samples.clear()
        return candidate
    }

    fun detectUpwardFlick(
        features: FeatureVector,
        config: GestureConfig,
        poseIsTwoFinger: Boolean
    ): Boolean {
        val now = features.timestampMs
        if (!poseIsTwoFinger) return false
        if (lastBoostTimestampMs != Long.MIN_VALUE && now - lastBoostTimestampMs < config.boostCooldownMs) {
            return false
        }
        // Negative Y velocity means upward motion in normalized viewport coordinates
        val upwardSpeed = -features.twoFingerVelocityY
        if (upwardSpeed >= config.boostVelocityThreshold) {
            lastBoostTimestampMs = now
            return true
        }
        return false
    }

    fun clearHistory() {
        samples.clear()
    }

    fun reset() {
        samples.clear()
        lastWaveTimestampMs = Long.MIN_VALUE
        lockoutDirection = WaveDirection.NONE
        lockoutUntilMs = Long.MIN_VALUE
        lastBoostTimestampMs = Long.MIN_VALUE
    }
}
